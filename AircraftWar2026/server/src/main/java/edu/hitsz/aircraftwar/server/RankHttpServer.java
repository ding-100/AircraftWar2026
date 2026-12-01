package edu.hitsz.aircraftwar.server;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import edu.hitsz.aircraftwar.net.Json;
import edu.hitsz.aircraftwar.net.NetworkConfig;
import edu.hitsz.aircraftwar.net.ScoreSubmission;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

final class RankHttpServer implements AutoCloseable {
    private static final int MAX_BODY_BYTES = 4096;
    private final CloudRanks ranks;
    private final HttpServer server;
    private final ExecutorService workers = Executors.newFixedThreadPool(4);

    RankHttpServer(int port, CloudRanks ranks) throws IOException {
        this.ranks = ranks;
        server = HttpServer.create(new InetSocketAddress(port), 0);
        server.createContext(NetworkConfig.RANK_PATH, this::handle);
        server.setExecutor(workers);
    }

    void start() {
        server.start();
    }

    int port() {
        return server.getAddress().getPort();
    }

    private void handle(HttpExchange exchange) throws IOException {
        try (exchange) {
            if (!NetworkConfig.RANK_PATH.equals(exchange.getRequestURI().getPath())) {
                reply(exchange, 404, Map.of("error", "Unknown path"));
                return;
            }
            try {
                switch (exchange.getRequestMethod()) {
                    case "GET" -> reply(exchange, 200, ranks.list(readDifficulty(exchange)));
                    case "POST" -> acceptScore(exchange);
                    default -> {
                        exchange.getResponseHeaders().set("Allow", "GET, POST");
                        reply(exchange, 405, Map.of("error", "Unsupported method"));
                    }
                }
            } catch (IllegalArgumentException exception) {
                reply(exchange, 400, Map.of("error", "Invalid ranking request"));
            } catch (SQLException exception) {
                System.getLogger(getClass().getName()).log(System.Logger.Level.ERROR,
                        "Could not read or save ranking data", exception);
                reply(exchange, 500, Map.of("error", "Database unavailable"));
            }
        }
    }

    private void acceptScore(HttpExchange exchange) throws IOException, SQLException {
        byte[] body = exchange.getRequestBody().readNBytes(MAX_BODY_BYTES + 1);
        if (body.length > MAX_BODY_BYTES) {
            reply(exchange, 413, Map.of("error", "Request too large"));
            return;
        }
        ScoreSubmission score = Json.decode(new String(body, StandardCharsets.UTF_8), ScoreSubmission.class);
        boolean isNew = ranks.save(score);
        reply(exchange, isNew ? 201 : 200, Map.of("created", isNew));
    }

    private String readDifficulty(HttpExchange exchange) {
        String query = exchange.getRequestURI().getQuery();
        if (query == null || !query.startsWith("difficulty=")) {
            throw new IllegalArgumentException("Expected difficulty query");
        }
        return query.substring("difficulty=".length());
    }

    private void reply(HttpExchange exchange, int status, Object payload) throws IOException {
        byte[] body = Json.encode(payload).getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        exchange.sendResponseHeaders(status, body.length);
        exchange.getResponseBody().write(body);
    }

    @Override
    public void close() {
        server.stop(0);
        workers.shutdownNow();
    }
}

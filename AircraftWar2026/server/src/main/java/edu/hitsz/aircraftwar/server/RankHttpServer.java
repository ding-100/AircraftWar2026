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

/**
 * 接收云排行榜的 HTTP 请求，将查询和上传交给 {@link CloudRanks}，再把结果以 JSON 返回给手机。
 */
final class RankHttpServer implements AutoCloseable {
    private static final int MAX_BODY_BYTES = 4096;
    private final CloudRanks ranks;
    private final HttpServer server;
    private final ExecutorService workers = Executors.newFixedThreadPool(4);

    /**
     * 创建 HTTP 服务并登记云榜路径，由工作线程处理收到的请求。
     *
     * @param port 云榜监听端口，传入 {@code 0} 由系统分配可用端口
     * @param ranks 负责查榜和存分的数据库对象
     * @throws IOException 无法创建 HTTP 监听时抛出，例如端口已被占用
     */
    RankHttpServer(int port, CloudRanks ranks) throws IOException {
        this.ranks = ranks;
        // 默认 8080 端口创建 http 服务
        server = HttpServer.create(new InetSocketAddress(port), 0);
        server.createContext(NetworkConfig.RANK_PATH, this::handle);
        server.setExecutor(workers);
    }

    /** 启动已经配置好的 HTTP 服务，开始接收云榜请求。 */
    void start() {
        server.start();
    }

    /**
     * 读取服务端实际监听的端口。
     *
     * @return 云榜 HTTP 服务绑定的端口
     */
    int port() {
        return server.getAddress().getPort();
    }

    /**
     * 根据 HTTP 路径与请求方法分派查询、上传或错误响应。处理结束后关闭这次交换。
     *
     * @param exchange 本次请求及其对应的响应通道
     * @throws IOException 读取请求或发送响应时发生 I/O 错误
     */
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

    /**
     * 读取大小受限的 JSON 正文并尝试入库。新增记录回 201，已有同局记录回 200。
     *
     * @param exchange 携带待上传成绩的 POST 请求
     * @throws IOException 读取正文或返回响应失败
     * @throws SQLException 保存成绩时数据库操作失败
     * @throws IllegalArgumentException JSON 或成绩字段不符合上传要求
     */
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

    /**
     * 取出查询字符串中 {@code difficulty=} 后面的值，交给数据库层做难度验证。
     *
     * @param exchange 携带难度查询参数的 GET 请求
     * @return 查询参数中的难度字符串，例如 {@code NORMAL}
     * @throws IllegalArgumentException 缺少查询字符串，或查询字符串没有以 {@code difficulty=} 开头
     */
    private String readDifficulty(HttpExchange exchange) {
        String query = exchange.getRequestURI().getQuery();
        if (query == null || !query.startsWith("difficulty=")) {
            throw new IllegalArgumentException("Expected difficulty query");
        }
        return query.substring("difficulty=".length());
    }

    /**
     * 把响应内容编码为 UTF-8 JSON，并把状态码、正文长度和正文发回客户端。
     *
     * @param exchange 当前请求的响应通道
     * @param status 要返回的 HTTP 状态码
     * @param payload 响应正文对应的 Java 对象，例如榜单列表或错误信息
     * @throws IOException 发送响应时发生 I/O 错误
     */
    private void reply(HttpExchange exchange, int status, Object payload) throws IOException {
        byte[] body = Json.encode(payload).getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        exchange.sendResponseHeaders(status, body.length);
        exchange.getResponseBody().write(body);
    }

    /** 停止接收 HTTP 请求，并停止处理请求的工作线程池。 */
    @Override
    public void close() {
        server.stop(0);
        workers.shutdownNow();
    }
}

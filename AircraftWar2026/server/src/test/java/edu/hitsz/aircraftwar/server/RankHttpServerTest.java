package edu.hitsz.aircraftwar.server;

import edu.hitsz.aircraftwar.net.CloudScore;
import edu.hitsz.aircraftwar.net.Json;
import edu.hitsz.aircraftwar.net.ScoreSubmission;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.time.Duration;
import java.util.UUID;

import static org.junit.Assert.assertEquals;

public final class RankHttpServerTest {
    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    private final HttpClient client = HttpClient.newHttpClient();

    @Test
    public void ranksAreSortedFilteredDeduplicatedAndPersistedAcrossServerRestart() throws Exception {
        Path database = folder.getRoot().toPath().resolve("cloud.db");
        String sameRound = UUID.randomUUID().toString();
        try (RankHttpServer server = new RankHttpServer(0, new CloudRanks(database))) {
            server.start();
            assertEquals("[]", read(server, "NORMAL").body());
            assertEquals(201, submit(server, new ScoreSubmission(sameRound, "NORMAL", "小飞", 30)));
            assertEquals(200, submit(server, new ScoreSubmission(sameRound, "NORMAL", "重复", 99)));
            assertEquals(201, submit(server, entry("NORMAL", "Pilot", 80)));
            assertEquals(201, submit(server, entry("HARD", "Hard", 200)));
        }
        try (RankHttpServer server = new RankHttpServer(0, new CloudRanks(database))) {
            server.start();
            HttpResponse<String> response = read(server, "NORMAL");
            assertEquals(200, response.statusCode());
            CloudScore[] normal = Json.decode(response.body(), CloudScore[].class);
            assertEquals(2, normal.length);
            assertEquals("Pilot", normal[0].name());
            assertEquals(80, normal[0].score());
            assertEquals("小飞", normal[1].name());
            assertEquals(30, normal[1].score());
            assertEquals("[]", read(server, "EASY").body());
        }
    }

    @Test
    public void rejectsInvalidOrIncompleteSubmissions() throws Exception {
        try (RankHttpServer server = new RankHttpServer(0,
                new CloudRanks(folder.getRoot().toPath().resolve("cloud.db")))) {
            server.start();
            assertEquals(400, submit(server, entry("NORMAL", "Pilot", -1)));
            assertEquals(400, submit(server, entry("NORMAL", " ", 1)));
            assertEquals(400, submit(server, new ScoreSubmission(UUID.randomUUID().toString(),
                    "NORMAL", "Pilot", null)));
            assertEquals(400, read(server, "UNKNOWN").statusCode());
        }
    }

    private ScoreSubmission entry(String difficulty, String name, int score) {
        return new ScoreSubmission(UUID.randomUUID().toString(), difficulty, name, score);
    }

    private HttpResponse<String> read(RankHttpServer server, String difficulty)
            throws IOException, InterruptedException {
        return client.send(request(server, "?difficulty=" + difficulty).GET().build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private int submit(RankHttpServer server, ScoreSubmission entry) throws Exception {
        HttpRequest request = request(server, "")
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(Json.encode(entry)))
                .build();
        return client.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
    }

    private HttpRequest.Builder request(RankHttpServer server, String query) {
        return HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + server.port() + "/api/ranks" + query))
                .timeout(Duration.ofSeconds(3));
    }
}

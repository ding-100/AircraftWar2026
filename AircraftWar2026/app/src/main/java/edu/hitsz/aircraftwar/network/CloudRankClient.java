package edu.hitsz.aircraftwar.network;

import edu.hitsz.aircraftwar.net.CloudScore;
import edu.hitsz.aircraftwar.net.Json;
import edu.hitsz.aircraftwar.net.NetworkConfig;
import edu.hitsz.aircraftwar.net.ScoreSubmission;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

public final class CloudRankClient {
    private final String host;

    public CloudRankClient(String host) {
        this.host = host;
    }

    public List<CloudScore> list(String difficulty) throws IOException {
        HttpURLConnection connection = open("difficulty=" + difficulty);
        try {
            requireSuccess(connection);
            try (var input = new BufferedReader(new InputStreamReader(connection.getInputStream(),
                    StandardCharsets.UTF_8))) {
                String response = input.lines().collect(Collectors.joining("\n"));
                return Arrays.asList(Json.decode(response, CloudScore[].class));
            }
        } finally {
            connection.disconnect();
        }
    }

    public void upload(ScoreSubmission score) throws IOException {
        HttpURLConnection connection = open(null);
        try {
            byte[] body = Json.encode(score).getBytes(StandardCharsets.UTF_8);
            connection.setRequestMethod("POST");
            connection.setDoOutput(true);
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            connection.setFixedLengthStreamingMode(body.length);
            try (var output = connection.getOutputStream()) {
                output.write(body);
            }
            requireSuccess(connection);
        } finally {
            connection.disconnect();
        }
    }

    private HttpURLConnection open(String query) throws IOException {
        try {
            URI address = new URI("http", null, host, NetworkConfig.RANK_PORT,
                    NetworkConfig.RANK_PATH, query, null);
            HttpURLConnection connection = (HttpURLConnection) address.toURL().openConnection();
            connection.setConnectTimeout(5000);
            connection.setReadTimeout(5000);
            return connection;
        } catch (URISyntaxException exception) {
            throw new IOException("Invalid ranking server address", exception);
        }
    }

    private static void requireSuccess(HttpURLConnection connection) throws IOException {
        int status = connection.getResponseCode();
        if (status < 200 || status >= 300) {
            throw new IOException("Ranking server returned HTTP " + status);
        }
    }
}

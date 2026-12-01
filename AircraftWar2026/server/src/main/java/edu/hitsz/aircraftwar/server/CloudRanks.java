package edu.hitsz.aircraftwar.server;

import edu.hitsz.aircraftwar.net.CloudScore;
import edu.hitsz.aircraftwar.net.ScoreSubmission;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

final class CloudRanks {
    private static final Set<String> MODES = Set.of("EASY", "NORMAL", "HARD");
    private final String jdbcUrl;

    CloudRanks(Path database) throws SQLException {
        jdbcUrl = "jdbc:sqlite:" + database.toAbsolutePath();
        try (var connection = open(); var statement = connection.createStatement()) {
            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS cloud_scores (
                        round_id TEXT PRIMARY KEY,
                        difficulty TEXT NOT NULL,
                        name TEXT NOT NULL,
                        score INTEGER NOT NULL CHECK (score >= 0),
                        played_at INTEGER NOT NULL
                    )
                    """);
        }
    }

    boolean save(ScoreSubmission entry) throws SQLException {
        String difficulty = requireDifficulty(entry.difficulty());
        String id = entry.roundId();
        String name = entry.name() == null ? "" : entry.name().trim();
        if (id == null || !UUID.fromString(id).toString().equals(id) || name.isEmpty()
                || name.length() > 20 || entry.score() == null || entry.score() < 0) {
            throw new IllegalArgumentException("Invalid score submission");
        }
        try (var connection = open(); var insert = connection.prepareStatement("""
                INSERT INTO cloud_scores (round_id, difficulty, name, score, played_at)
                VALUES (?, ?, ?, ?, ?)
                ON CONFLICT (round_id) DO NOTHING
                """)) {
            insert.setString(1, id);
            insert.setString(2, difficulty);
            insert.setString(3, name);
            insert.setInt(4, entry.score());
            insert.setLong(5, System.currentTimeMillis());
            return insert.executeUpdate() == 1;
        }
    }

    List<CloudScore> list(String difficulty) throws SQLException {
        List<CloudScore> result = new ArrayList<>();
        try (var connection = open(); var query = connection.prepareStatement("""
                SELECT rowid, name, score, played_at FROM cloud_scores
                WHERE difficulty = ?
                ORDER BY score DESC, played_at ASC, rowid ASC
                LIMIT 20
                """)) {
            query.setString(1, requireDifficulty(difficulty));
            try (var cursor = query.executeQuery()) {
                while (cursor.next()) {
                    result.add(new CloudScore(cursor.getLong(1), cursor.getString(2),
                            cursor.getInt(3), cursor.getLong(4)));
                }
            }
        }
        return result;
    }

    private Connection open() throws SQLException {
        return DriverManager.getConnection(jdbcUrl);
    }

    private static String requireDifficulty(String difficulty) {
        if (difficulty == null || !MODES.contains(difficulty)) {
            throw new IllegalArgumentException("Invalid difficulty");
        }
        return difficulty;
    }
}

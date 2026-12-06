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

/**
 * 操作服务端的云榜 SQLite 文件。负责建表、校验并保存每局成绩，以及按难度查询前 20 名。
 */
final class CloudRanks {
    private static final Set<String> MODES = Set.of("EASY", "NORMAL", "HARD");
    private final String jdbcUrl;

    /**
     * 使用指定文件初始化云榜，第一次打开时创建成绩表。
     *
     * @param database 服务端 SQLite 数据库文件的路径
     * @throws SQLException 打开数据库或创建成绩表失败
     */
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

    /**
     * 校验上传的成绩并尝试入库。同一局再次提交时保留已有记录。
     *
     * @param entry 包含局编号、难度、姓名和得分的上传记录
     * @return 本次插入一条新记录时为 {@code true}，该局已经存在时为 {@code false}
     * @throws IllegalArgumentException 局编号、难度、姓名或分数不符合要求
     * @throws SQLException 写入成绩时数据库操作失败
     */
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

    /**
     * 查询指定难度的前 20 名，优先按分数从高到低排序，同分时按写入时间和行号排序。
     *
     * @param difficulty 要查询的难度，取值为 {@code EASY}、{@code NORMAL} 或 {@code HARD}
     * @return 按排行顺序排列的记录，没有成绩时返回空列表
     * @throws IllegalArgumentException 难度不在允许的取值中
     * @throws SQLException 查询成绩时数据库操作失败
     */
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

    /**
     * 打开一次到 SQLite 文件的连接，由调用处的资源管理块关闭。
     *
     * @return 本次数据库操作使用的连接
     * @throws SQLException 无法打开数据库连接
     */
    private Connection open() throws SQLException {
        return DriverManager.getConnection(jdbcUrl);
    }

    /**
     * 校验查询和上传共用的难度取值。
     *
     * @param difficulty 从查询参数或上传记录中读到的难度
     * @return 通过校验的原始难度字符串
     * @throws IllegalArgumentException 难度缺失或不在允许的取值中
     */
    private static String requireDifficulty(String difficulty) {
        if (difficulty == null || !MODES.contains(difficulty)) {
            throw new IllegalArgumentException("Invalid difficulty");
        }
        return difficulty;
    }
}

package edu.hitsz.aircraftwar.rank;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import edu.hitsz.aircraftwar.game.Difficulty;

import java.util.ArrayList;
import java.util.List;

/**
 * 基于 Android {@link SQLiteOpenHelper} 的本地排行榜存储实现。
 * 负责在应用私有目录创建和维护 {@code rank.db}，提供按难度排序查询、按局编号防重写入和按行 ID 删除。
 */
public final class SQLiteRankDao extends SQLiteOpenHelper implements RankDao {
    private static final String TABLE = "rank_entries";
    private static final int VERSION = 1;
    private static SQLiteRankDao instance;

    /**
     * 获取全应用共享的本地排行榜数据库实例，使用应用级 {@link Context} 避免持有页面引用。
     *
     * @param context 任意页面或应用上下文
     * @return 全局唯一的 {@link RankDao} 实现对象
     */
    public static synchronized RankDao getInstance(Context context) {
        if (instance == null) {
            instance = new SQLiteRankDao(context.getApplicationContext(), "rank.db");
        }
        return instance;
    }

    /**
     * 以指定数据库文件名创建帮助类实例，测试代码可传入独立文件名隔离数据。
     *
     * @param context 应用或测试上下文
     * @param databaseName SQLite 数据库文件名
     */
    SQLiteRankDao(Context context, String databaseName) {
        super(context, databaseName, null, VERSION);
    }

    /**
     * 由 Android 在首次打开数据库且文件尚不存在时调用，负责创建 {@code rank_entries} 表和排序索引。
     *
     * @param database 新创建的 SQLite 数据库连接
     */
    @Override
    public void onCreate(SQLiteDatabase database) {
        database.execSQL("""
                CREATE TABLE rank_entries (
                    _id INTEGER PRIMARY KEY AUTOINCREMENT,
                    difficulty TEXT NOT NULL,
                    round_id TEXT NOT NULL UNIQUE,
                    name TEXT NOT NULL,
                    score INTEGER NOT NULL CHECK (score >= 0),
                    played_at INTEGER NOT NULL
                )
                """);
        database.execSQL("""
                CREATE INDEX rank_order ON rank_entries (difficulty, score DESC, played_at, _id)
                """);
    }

    /**
     * 当数据库版本号升高时由 Android 调用；当前版本尚未定义迁移脚本，直接抛出异常提示。
     *
     * @param database 当前数据库连接
     * @param oldVersion 设备上原有的数据库版本号
     * @param newVersion 代码声明的新数据库版本号
     */
    @Override
    public void onUpgrade(SQLiteDatabase database, int oldVersion, int newVersion) {
        throw new IllegalStateException("Missing rank database migration from " + oldVersion
                + " to " + newVersion);
    }

    /**
     * 查询指定难度的所有记录，按分数从高到低、记录时间从早到晚、行编号从小到大稳定排序。
     *
     * @param difficulty 要筛选的游戏难度
     * @return 排序后的本地成绩列表
     */
    @Override
    public List<RankEntry> list(Difficulty difficulty) {
        List<RankEntry> entries = new ArrayList<>();
        String[] columns = {"_id", "name", "score", "played_at", "round_id"};
        String[] filter = {difficulty.name()};
        try (Cursor cursor = getReadableDatabase().query(TABLE, columns, "difficulty = ?", filter,
                null, null, "score DESC, played_at ASC, _id ASC")) {
            while (cursor.moveToNext()) {
                entries.add(new RankEntry(cursor.getLong(0), cursor.getString(1), cursor.getInt(2),
                        cursor.getLong(3), cursor.getString(4)));
            }
        }
        return entries;
    }

    /**
     * 写入一条本地成绩；若相同的 {@code round_id} 已存在则忽略本次写入，避免重建恢复时重复落盘。
     *
     * @param difficulty 成绩所属难度
     * @param roundId 标识该局游戏的唯一编号
     * @param name 玩家姓名
     * @param score 得分（需满足数据库 {@code score >= 0} 约束）
     * @param playedAt 保存时间戳（毫秒）
     */
    @Override
    public void save(Difficulty difficulty, String roundId, String name, int score, long playedAt) {
        // A restored result can retry the same round without creating a second record.
        getWritableDatabase().execSQL("""
                INSERT INTO rank_entries (difficulty, round_id, name, score, played_at)
                VALUES (?, ?, ?, ?, ?)
                ON CONFLICT (round_id) DO NOTHING
                """, new Object[]{difficulty.name(), roundId, name, score, playedAt});
    }

    /**
     * 按数据库主键 {@code _id} 精确删除单条成绩记录。
     *
     * @param id 要删除记录的主键编号
     */
    @Override
    public void delete(long id) {
        getWritableDatabase().delete(TABLE, "_id = ?", new String[]{Long.toString(id)});
    }
}

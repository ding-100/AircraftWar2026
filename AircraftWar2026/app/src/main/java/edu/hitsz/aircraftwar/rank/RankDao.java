package edu.hitsz.aircraftwar.rank;

import edu.hitsz.aircraftwar.game.Difficulty;

import java.util.List;

/**
 * 本地排行榜的数据访问接口，将页面逻辑与底层存储实现解耦。
 */
public interface RankDao {
    /**
     * 按分数降序、时间升序查询指定难度的全部本地成绩。
     *
     * @param difficulty 要查询的游戏难度
     * @return 按排名排列的成绩列表，没有记录时返回空列表
     */
    List<RankEntry> list(Difficulty difficulty);

    /**
     * 保存一条本地成绩记录；同一局编号再次写入时保持原记录不变。
     *
     * @param difficulty 成绩所属的游戏难度
     * @param roundId 本局唯一的 UUID 编号
     * @param name 玩家姓名
     * @param score 非负整数得分
     * @param playedAt 保存时的毫秒时间戳
     */
    void save(Difficulty difficulty, String roundId, String name, int score, long playedAt);

    /**
     * 按数据库行编号删除一条本地成绩记录。
     *
     * @param id 要删除记录的数据库主键 {@code _id}
     */
    void delete(long id);
}

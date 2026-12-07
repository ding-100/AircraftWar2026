package edu.hitsz.aircraftwar.rank;

/**
 * 排行榜中的一条成绩记录，供本地榜单和云榜列表适配器共用。
 *
 * @param id 数据库中的行编号，删除本地记录时用于唯一定位该行
 * @param name 玩家姓名
 * @param score 本局最终得分
 * @param playedAt 记录写入时的时间戳（毫秒）
 * @param roundId 标识单局游戏的 UUID，用于防止同一局重复入库或上传；云榜展示时可为 {@code null}
 */
public record RankEntry(long id, String name, int score, long playedAt, String roundId) {
}

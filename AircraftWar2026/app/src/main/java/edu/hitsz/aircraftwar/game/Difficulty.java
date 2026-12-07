package edu.hitsz.aircraftwar.game;

/**
 * 定义三档游戏难度及其对应的刷怪上限、刷新间隔、敌机射击间隔、敌机速度和 Boss 参数。
 */
public enum Difficulty {
    /** 简单难度：同屏最多 3 架普通敌机，不出现 Boss。 */
    EASY(3, 50, 30, 6, 0, 0),
    /** 普通难度：同屏最多 5 架普通敌机，支持 Boss 登场。 */
    NORMAL(5, 40, 20, 8, 5, 300),
    /** 困难难度：同屏最多 6 架普通敌机，Boss 血量更高并启用周期护盾。 */
    HARD(6, 30, 15, 10, 6, 400);

    final int enemyLimit;
    final int spawnInterval;
    final int enemyShootInterval;
    final int mobSpeed;
    final int bossSpeed;
    final int bossHp;

    /**
     * 为每一档难度枚举绑定固定的数值参数。
     *
     * @param enemyLimit 场上普通敌机的最大同时存在数量
     * @param spawnInterval 普通敌机的基础刷新步数间隔
     * @param enemyShootInterval 普通敌机的基础射击步数间隔
     * @param mobSpeed 普通敌机的基础下落速度
     * @param bossSpeed Boss 敌机的横向移动速度，简单难度为 {@code 0}
     * @param bossHp Boss 敌机的初始生命值，简单难度为 {@code 0}
     */
    Difficulty(int enemyLimit, int spawnInterval, int enemyShootInterval, int mobSpeed,
               int bossSpeed, int bossHp) {
        this.enemyLimit = enemyLimit;
        this.spawnInterval = spawnInterval;
        this.enemyShootInterval = enemyShootInterval;
        this.mobSpeed = mobSpeed;
        this.bossSpeed = bossSpeed;
        this.bossHp = bossHp;
    }

    /**
     * 根据枚举名称字符串还原对应的难度对象，名称缺失或无法识别时默认回退到 {@link #EASY}。
     *
     * @param name 从 {@code Intent} 或状态包中读取的难度名称，例如 {@code "NORMAL"}
     * @return 匹配的 {@link Difficulty} 枚举值
     */
    public static Difficulty fromName(String name) {
        for (Difficulty difficulty : values()) {
            if (difficulty.name().equals(name)) {
                return difficulty;
            }
        }
        return EASY;
    }
}

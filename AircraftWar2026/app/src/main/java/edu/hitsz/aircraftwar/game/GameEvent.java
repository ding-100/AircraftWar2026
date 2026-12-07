package edu.hitsz.aircraftwar.game;

/**
 * 单帧游戏逻辑推进后产生的离散事件类型。
 * 由 {@link GameSession#update()} 收集，再经 {@code BaseGame} 传回主线程以驱动音效、联机上报或结算。
 */
public enum GameEvent {
    /** 子弹击中英雄机或敌机，用于触发击中音效。 */
    BULLET_HIT,
    /** 英雄机拾取非炸弹类补给道具。 */
    SUPPLY_COLLECTED,
    /** 英雄机拾取全屏炸弹道具并引爆清场。 */
    BOMB_EXPLODED,
    /** 场上从无 Boss 变为出现 Boss，用于切换 Boss 背景音乐。 */
    BOSS_ENTERED,
    /** 场上的 Boss 被击毁离场，用于切回常规背景音乐。 */
    BOSS_LEFT,
    /** 英雄机生命值归零，本局对局结束。 */
    GAME_OVER
}

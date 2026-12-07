package edu.hitsz.aircraftwar.game;

import edu.hitsz.aircraftwar.game.aircraft.AbstractEnemy;
import edu.hitsz.aircraftwar.game.aircraft.BossEnemy;
import edu.hitsz.aircraftwar.game.aircraft.HeroAircraft;
import edu.hitsz.aircraftwar.game.bullet.BaseBullet;
import edu.hitsz.aircraftwar.game.bullet.EnemyBullet;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Random;

/**
 * 负责维护一整局游戏的纯 Java 逻辑状态，不依赖任何 Android 类。
 * 包括刷怪、射击、移动、碰撞结算、道具效果、护盾周期与得分统计，运行期只由游戏线程单线程修改。
 */
public final class GameSession {
    private static final int BOSS_SCORE_INTERVAL = 300;
    private static final int DIFFICULTY_TICKS = 600;

    private final Difficulty difficulty;
    private final Random random;
    private final RandomEnemySpawner enemySpawner;
    private final ShieldSkill shield;
    private final HeroAircraft hero = new HeroAircraft();
    private final List<AbstractEnemy> enemies = new ArrayList<>();
    private final List<BaseBullet> heroBullets = new ArrayList<>();
    private final List<BaseBullet> enemyBullets = new ArrayList<>();
    private final List<Supply> supplies = new ArrayList<>();
    private final List<CombatEffect> frameEffects = new ArrayList<>();

    private int ticks;
    private int spawnCounter;
    private int heroShotCounter;
    private int enemyShotCounter;
    private int bossShotCounter;
    private int backgroundOffset;
    private int score;
    private int nextBossScore = BOSS_SCORE_INTERVAL;
    private BossEnemy boss;

    /**
     * 使用默认随机数源创建一局指定难度的游戏。
     *
     * @param difficulty 本局使用的游戏难度
     */
    public GameSession(Difficulty difficulty) {
        this(difficulty, new Random());
    }

    /**
     * 使用指定随机数源创建一局游戏，便于单元测试构造可复现的刷怪与掉落序列。
     *
     * @param difficulty 本局使用的游戏难度
     * @param random 控制敌机生成位置、种类和道具掉落的随机数源
     */
    GameSession(Difficulty difficulty, Random random) {
        this.difficulty = difficulty;
        this.random = random;
        enemySpawner = new RandomEnemySpawner(random, difficulty);
        shield = difficulty == Difficulty.HARD ? new ShieldSkill() : null;
    }

    /**
     * 将英雄机移动到指定的游戏逻辑坐标，超出场地边界时会自动裁切到合法范围内。
     *
     * @param x 目标中心点逻辑横坐标
     * @param y 目标中心点逻辑纵坐标
     */
    public void moveHero(int x, int y) {
        hero.moveTo(x, y);
    }

    /**
     * 推进一帧游戏逻辑：依次执行刷怪、射击、移动、碰撞判定、道具拾取和失效对象清理。
     *
     * @return 本帧产生的所有 {@link GameEvent}，若对局已结束则返回空集合
     */
    public EnumSet<GameEvent> update() {
        frameEffects.clear();
        EnumSet<GameEvent> events = EnumSet.noneOf(GameEvent.class);
        if (isGameOver()) {
            return events;
        }
        boolean wasBossActive = boss != null;
        ticks++;
        int level = difficulty == Difficulty.EASY ? 0 : ticks / DIFFICULTY_TICKS;
        backgroundOffset = (backgroundOffset + 1) % AbstractFlyingObject.FIELD_HEIGHT;
        if (shield != null) {
            shield.update();
        }
        spawnEnemies(level);
        shoot(level);
        hero.forward();
        enemies.forEach(AbstractFlyingObject::forward);
        heroBullets.forEach(AbstractFlyingObject::forward);
        enemyBullets.forEach(AbstractFlyingObject::forward);
        supplies.forEach(AbstractFlyingObject::forward);
        resolveEnemyBullets(events);
        resolveHeroBullets(events);
        resolveEnemyCollisions();
        if (isGameOver()) {
            events.add(GameEvent.GAME_OVER);
        } else {
            collectSupplies(events);
        }
        removeInactiveObjects();
        if (wasBossActive != (boss != null)) {
            events.add(boss == null ? GameEvent.BOSS_LEFT : GameEvent.BOSS_ENTERED);
        }
        return events;
    }

    /**
     * 按当前难度等级控制普通敌机的刷新节奏，并在分数达到阈值时生成 Boss 敌机。
     *
     * @param level 随游戏时长递增的难度等级（简单模式下固定为 {@code 0}）
     */
    private void spawnEnemies(int level) {
        int spawnInterval = Math.max(20, difficulty.spawnInterval - level * 2);
        if (++spawnCounter >= spawnInterval) {
            spawnCounter = 0;
            int regularCount = enemies.size() - (boss == null ? 0 : 1);
            if (regularCount < difficulty.enemyLimit) {
                enemies.add(enemySpawner.createRegularEnemy(level));
            }
        }
        if (difficulty != Difficulty.EASY && boss == null && score >= nextBossScore) {
            boss = enemySpawner.createBoss();
            enemies.add(boss);
            nextBossScore += BOSS_SCORE_INTERVAL;
            bossShotCounter = 0;
        }
    }

    /**
     * 按各自的冷却间隔触发英雄机、普通敌机和 Boss 发射子弹。
     *
     * @param level 随游戏时长递增的难度等级，困难模式下会缩短射击间隔
     */
    private void shoot(int level) {
        int heroInterval = difficulty == Difficulty.HARD ? Math.max(5, 20 - level * 2) : 20;
        if (++heroShotCounter >= heroInterval) {
            heroBullets.addAll(hero.shoot());
            heroShotCounter = 0;
        }
        int enemyInterval = difficulty == Difficulty.HARD
                ? Math.max(10, difficulty.enemyShootInterval - level * 2) : difficulty.enemyShootInterval;
        if (++enemyShotCounter >= enemyInterval) {
            for (AbstractEnemy enemy : enemies) {
                if (enemy != boss && enemy.getShootCount() > 0) {
                    enemyBullets.addAll(enemy.shoot());
                }
            }
            enemyShotCounter = 0;
        }
        if (boss != null && ++bossShotCounter >= enemyInterval * 2) {
            enemyBullets.addAll(boss.shoot());
            bossShotCounter = 0;
        }
    }

    /**
     * 检测敌机子弹与英雄机的碰撞，未开启护盾时扣减英雄机生命值并记录击中事件。
     *
     * @param events 本帧事件集合，命中时会写入 {@link GameEvent#BULLET_HIT}
     */
    private void resolveEnemyBullets(EnumSet<GameEvent> events) {
        for (BaseBullet bullet : enemyBullets) {
            if (!bullet.notValid() && hero.crash(bullet)) {
                bullet.vanish();
                if (!isShieldActive()) {
                    hero.decreaseHp(bullet.getPower());
                    events.add(GameEvent.BULLET_HIT);
                }
            }
        }
    }

    /**
     * 检测英雄机子弹与敌机的碰撞，扣除敌机血量、累加击毁得分、触发掉落并生成命中或爆炸特效。
     *
     * @param events 本帧事件集合，命中时会写入 {@link GameEvent#BULLET_HIT}
     */
    private void resolveHeroBullets(EnumSet<GameEvent> events) {
        for (BaseBullet bullet : heroBullets) {
            if (bullet.notValid()) {
                continue;
            }
            for (AbstractEnemy enemy : enemies) {
                if (!enemy.notValid() && enemy.crash(bullet)) {
                    bullet.vanish();
                    enemy.decreaseHp(bullet.getPower());
                    events.add(GameEvent.BULLET_HIT);
                    if (enemy.notValid()) {
                        emitEffect(CombatEffect.Kind.EXPLOSION, enemy);
                        score += enemy.getPoints();
                        dropSupplies(enemy);
                    } else {
                        emitEffect(CombatEffect.Kind.HIT, bullet);
                    }
                    break;
                }
            }
        }
    }

    /** 检测敌机机体与英雄机直接相撞：敌机立即销毁，无护盾保护时英雄机生命值直接归零。 */
    private void resolveEnemyCollisions() {
        for (AbstractEnemy enemy : enemies) {
            if (!enemy.notValid() && hero.crash(enemy)) {
                enemy.vanish();
                emitEffect(CombatEffect.Kind.EXPLOSION, enemy);
                if (!isShieldActive()) {
                    hero.decreaseHp(hero.getHp());
                }
            }
        }
    }

    /**
     * 在被击毁敌机的位置按其掉落数量横向散开生成随机补给道具。
     *
     * @param enemy 刚刚被击毁的敌机对象
     */
    private void dropSupplies(AbstractEnemy enemy) {
        int dropCount = enemy.getDropCount();
        for (int i = 0; i < dropCount; i++) {
            int x = enemy.getLocationX() + (i - dropCount / 2) * 30;
            int speed = Math.max(3, enemy.getSpeedY());
            supplies.add(new Supply(x, enemy.getLocationY(), speed, random.nextInt(5)));
        }
    }

    /**
     * 检测英雄机拾取补给道具并执行对应效果（回血、强化火力、引爆炸弹或冰冻敌机与敌弹）。
     *
     * @param events 本帧事件集合，用于写入炸弹爆炸或道具拾取事件
     */
    private void collectSupplies(EnumSet<GameEvent> events) {
        for (Supply supply : supplies) {
            if (supply.notValid() || !hero.crash(supply)) {
                continue;
            }
            switch (supply.getSprite()) {
                case HEALTH -> hero.restoreHp(30);
                case FIRE -> hero.boostFire(false);
                case SUPER_FIRE -> hero.boostFire(true);
                case BOMB -> applyBomb(supply);
                case FREEZE -> {
                    enemies.forEach(AbstractEnemy::onFreeze);
                    for (BaseBullet bullet : enemyBullets) {
                        if (bullet instanceof EnemyBullet enemyBullet) {
                            enemyBullet.onFreeze();
                        }
                    }
                }
                default -> throw new IllegalStateException("Unexpected supply: " + supply.getSprite());
            }
            events.add(supply.getSprite() == Sprite.BOMB
                    ? GameEvent.BOMB_EXPLODED : GameEvent.SUPPLY_COLLECTED);
            supply.vanish();
        }
    }

    /**
     * 引爆全屏炸弹道具：发射冲击波特效、对存活敌机执行炸弹响应并清空场上所有敌机子弹。
     *
     * @param bomb 被英雄机拾取的炸弹道具，用作冲击波扩散中心
     */
    private void applyBomb(Supply bomb) {
        emitEffect(CombatEffect.Kind.BOMB_WAVE, bomb);
        for (AbstractEnemy enemy : enemies) {
            if (enemy.notValid()) {
                continue;
            }
            int previousHp = enemy.getHp();
            enemy.onBomb();
            if (enemy.notValid()) {
                emitEffect(CombatEffect.Kind.EXPLOSION, enemy);
            } else if (enemy.getHp() < previousHp) {
                emitEffect(CombatEffect.Kind.HIT, enemy);
            }
        }
        enemyBullets.forEach(AbstractFlyingObject::vanish);
    }

    /**
     * 以指定飞行物的中心位置和逻辑宽度登记一条单帧视觉特效通知。
     *
     * @param kind 特效类型（击中火花、爆炸或炸弹冲击波）
     * @param source 产生特效的来源对象
     */
    private void emitEffect(CombatEffect.Kind kind, AbstractFlyingObject source) {
        frameEffects.add(new CombatEffect(kind, source.getLocationX(), source.getLocationY(),
                source.getSprite().width));
    }

    /** 从各对象列表中移除已经失效或飞出场地的飞行物，并在 Boss 失效时清空 Boss 引用。 */
    private void removeInactiveObjects() {
        enemies.removeIf(AbstractFlyingObject::notValid);
        heroBullets.removeIf(AbstractFlyingObject::notValid);
        enemyBullets.removeIf(AbstractFlyingObject::notValid);
        supplies.removeIf(AbstractFlyingObject::notValid);
        if (boss != null && boss.notValid()) {
            boss = null;
        }
    }

    /**
     * 返回本局的英雄机对象。
     *
     * @return 当前对局的 {@link HeroAircraft}
     */
    public HeroAircraft getHero() {
        return hero;
    }

    /**
     * 返回当前场地内所有存活的敌机列表，供渲染器读取绘制。
     *
     * @return 敌机列表视图
     */
    public List<? extends AbstractFlyingObject> getEnemies() {
        return enemies;
    }

    /**
     * 返回当前场地内所有存活的英雄机子弹列表。
     *
     * @return 英雄机子弹列表视图
     */
    public List<? extends AbstractFlyingObject> getHeroBullets() {
        return heroBullets;
    }

    /**
     * 返回当前场地内所有存活的敌机子弹列表。
     *
     * @return 敌机子弹列表视图
     */
    public List<? extends AbstractFlyingObject> getEnemyBullets() {
        return enemyBullets;
    }

    /**
     * 返回当前场地内所有尚未被拾取或飞出边界的补给道具列表。
     *
     * @return 补给道具列表视图
     */
    public List<? extends AbstractFlyingObject> getSupplies() {
        return supplies;
    }

    /**
     * 返回最新一帧 {@link #update()} 产生的战斗特效快照列表，下一帧更新时会被清空。
     *
     * @return 本帧新增的 {@link CombatEffect} 不可变副本
     */
    public List<CombatEffect> getFrameEffects() {
        return List.copyOf(frameEffects);
    }

    /**
     * 返回背景图当前的垂直滚动偏移量，取值范围在 {@code [0, FIELD_HEIGHT)} 之间。
     *
     * @return 背景滚动逻辑像素偏移
     */
    public int getBackgroundOffset() {
        return backgroundOffset;
    }

    /**
     * 返回本局当前的累计得分。
     *
     * @return 当前总分
     */
    public int getScore() {
        return score;
    }

    /**
     * 判断英雄机当前是否处于困难模式护盾保护期间。
     *
     * @return 护盾激活时返回 {@code true}，否则返回 {@code false}
     */
    public boolean isShieldActive() {
        return shield != null && shield.isActive();
    }

    /**
     * 判断本局游戏是否已经结束。
     *
     * @return 英雄机生命值归零时返回 {@code true}，仍在进行中时返回 {@code false}
     */
    public boolean isGameOver() {
        return hero.getHp() == 0;
    }
}

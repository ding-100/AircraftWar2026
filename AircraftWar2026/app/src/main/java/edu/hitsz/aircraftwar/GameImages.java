package edu.hitsz.aircraftwar;

import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import edu.hitsz.aircraftwar.game.AbstractFlyingObject;
import edu.hitsz.aircraftwar.game.Difficulty;
import edu.hitsz.aircraftwar.game.Sprite;

import java.util.EnumMap;

/**
 * 集中解码并缓存一局游戏所需的全部位图资源，包括难度背景、爆炸贴图、常规精灵和敌机冰冻/减速贴图。
 * 在开局创建 {@link GameRenderer} 时一次性加载，避免游戏循环每帧重复解码图片。
 */
final class GameImages {
    /** 当前难度对应的滚动背景位图。 */
    final Bitmap background;
    /** 敌机被击毁时使用的爆炸特效位图。 */
    final Bitmap explosion;
    private final EnumMap<Sprite, Bitmap> sprites = new EnumMap<>(Sprite.class);
    private final EnumMap<Sprite, Bitmap> frozenEnemies = new EnumMap<>(Sprite.class);
    private final EnumMap<Sprite, Bitmap> slowedEnemies = new EnumMap<>(Sprite.class);

    /**
     * 按指定难度解码背景、爆炸贴图、全部 {@link Sprite} 位图以及各类敌机的冰冻和减速变体贴图。
     *
     * @param resources Android 资源对象，用于读取 {@code drawable} 中的图片
     * @param difficulty 本局游戏难度，决定加载哪一张背景图
     */
    GameImages(Resources resources, Difficulty difficulty) {
        int backgroundId = switch (difficulty) {
            case EASY -> R.drawable.background_easy;
            case NORMAL -> R.drawable.background_normal;
            case HARD -> R.drawable.background_hard;
        };
        background = BitmapFactory.decodeResource(resources, backgroundId);
        explosion = BitmapFactory.decodeResource(resources, R.drawable.fx_explosion);
        for (Sprite sprite : Sprite.values()) {
            sprites.put(sprite, BitmapFactory.decodeResource(resources, drawableId(sprite)));
        }
        // 敌机冰冻和减速贴图
        loadColdPair(resources, Sprite.MOB, R.drawable.mob_frozen, R.drawable.mob_slowed);
        loadColdPair(resources, Sprite.ELITE, R.drawable.elite_frozen, R.drawable.elite_slowed);
        loadColdPair(resources, Sprite.ELITE_PRO, R.drawable.elite_pro_frozen,
                R.drawable.elite_pro_slowed);
        loadColdPair(resources, Sprite.ELITE_PLUS, R.drawable.elite_plus_frozen,
                R.drawable.elite_plus_slowed);
        loadColdPair(resources, Sprite.BOSS, R.drawable.boss_frozen, R.drawable.boss_slowed);
    }

    /**
     * 获取指定精灵对应的常规位图。
     *
     * @param sprite 精灵类型枚举
     * @return 与该精灵对应的缓存 {@link Bitmap}
     */
    Bitmap get(Sprite sprite) {
        return sprites.get(sprite);
    }

    /**
     * 根据敌机当前的冰冻或减速状态返回对应的显示位图，未受寒霜影响时返回常规贴图。
     *
     * @param enemy 待绘制的敌机对象
     * @return 常规、减速或冰冻状态的敌机 {@link Bitmap}
     */
    Bitmap getEnemy(AbstractFlyingObject enemy) {
        Sprite sprite = enemy.getSprite();
        if (!enemy.hasColdEffect()) {
            return get(sprite);
        }
        return enemy.isFrozen() ? frozenEnemies.get(sprite) : slowedEnemies.get(sprite);
    }

    /**
     * 加载某类敌机的冰冻和减速两张状态贴图并分别存入缓存表。
     *
     * @param resources Android 资源对象
     * @param sprite 敌机对应的精灵枚举
     * @param frozenId 冰冻状态图片资源 ID
     * @param slowedId 减速状态图片资源 ID
     */
    private void loadColdPair(Resources resources, Sprite sprite, int frozenId, int slowedId) {
        frozenEnemies.put(sprite, BitmapFactory.decodeResource(resources, frozenId));
        slowedEnemies.put(sprite, BitmapFactory.decodeResource(resources, slowedId));
    }

    /**
     * 将逻辑层的 {@link Sprite} 枚举映射为 Android 的图片资源 ID。
     *
     * @param sprite 精灵类型枚举
     * @return 对应的 {@code R.drawable.*} 资源 ID
     */
    private static int drawableId(Sprite sprite) {
        return switch (sprite) {
            case HERO -> R.drawable.hero;
            case MOB -> R.drawable.mob;
            case ELITE -> R.drawable.elite;
            case ELITE_PRO -> R.drawable.elite_pro;
            case ELITE_PLUS -> R.drawable.elite_plus;
            case BOSS -> R.drawable.boss;
            case HERO_BULLET -> R.drawable.bullet_hero;
            case ENEMY_BULLET -> R.drawable.bullet_enemy;
            case HEALTH -> R.drawable.prop_blood;
            case FIRE -> R.drawable.prop_bullet;
            case SUPER_FIRE -> R.drawable.prop_bullet_plus;
            case FREEZE -> R.drawable.prop_freeze;
            case BOMB -> R.drawable.prop_bomb;
            case SHIELD -> R.drawable.shield;
        };
    }
}

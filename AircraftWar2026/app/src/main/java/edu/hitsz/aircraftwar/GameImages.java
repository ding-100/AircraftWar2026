package edu.hitsz.aircraftwar;

import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import edu.hitsz.aircraftwar.game.AbstractFlyingObject;
import edu.hitsz.aircraftwar.game.Difficulty;
import edu.hitsz.aircraftwar.game.Sprite;

import java.util.EnumMap;

final class GameImages {
    final Bitmap background;
    final Bitmap explosion;
    private final EnumMap<Sprite, Bitmap> sprites = new EnumMap<>(Sprite.class);
    private final EnumMap<Sprite, Bitmap> frozenEnemies = new EnumMap<>(Sprite.class);
    private final EnumMap<Sprite, Bitmap> slowedEnemies = new EnumMap<>(Sprite.class);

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
        loadColdPair(resources, Sprite.MOB, R.drawable.mob_frozen, R.drawable.mob_slowed);
        loadColdPair(resources, Sprite.ELITE, R.drawable.elite_frozen, R.drawable.elite_slowed);
        loadColdPair(resources, Sprite.ELITE_PRO, R.drawable.elite_pro_frozen,
                R.drawable.elite_pro_slowed);
        loadColdPair(resources, Sprite.ELITE_PLUS, R.drawable.elite_plus_frozen,
                R.drawable.elite_plus_slowed);
        loadColdPair(resources, Sprite.BOSS, R.drawable.boss_frozen, R.drawable.boss_slowed);
    }

    Bitmap get(Sprite sprite) {
        return sprites.get(sprite);
    }

    Bitmap getEnemy(AbstractFlyingObject enemy) {
        Sprite sprite = enemy.getSprite();
        if (!enemy.hasColdEffect()) {
            return get(sprite);
        }
        return enemy.isFrozen() ? frozenEnemies.get(sprite) : slowedEnemies.get(sprite);
    }

    private void loadColdPair(Resources resources, Sprite sprite, int frozenId, int slowedId) {
        frozenEnemies.put(sprite, BitmapFactory.decodeResource(resources, frozenId));
        slowedEnemies.put(sprite, BitmapFactory.decodeResource(resources, slowedId));
    }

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

package edu.hitsz.aircraftwar;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;

import edu.hitsz.aircraftwar.game.AbstractFlyingObject;
import edu.hitsz.aircraftwar.game.Difficulty;
import edu.hitsz.aircraftwar.game.GameSession;
import edu.hitsz.aircraftwar.game.Sprite;

import java.util.List;

import static edu.hitsz.aircraftwar.game.AbstractFlyingObject.FIELD_HEIGHT;
import static edu.hitsz.aircraftwar.game.AbstractFlyingObject.FIELD_WIDTH;

/**
 * 游戏画面渲染器，负责把 {@link GameSession} 中的逻辑状态绘制到已缩放到逻辑坐标系的 {@link Canvas} 上。
 * 包含滚动背景、道具、敌机、旋转子弹、英雄机与护盾、战斗特效以及顶部得分和生命栏。
 */
final class GameRenderer {
    private static final float SUPPLY_SCALE = 1.25f;
    private static final float PROJECTILE_SCALE = 1.24f;

    private final GameImages images;
    private final CombatEffectsRenderer effects;
    private final RectF spriteBounds = new RectF();
    private final Paint bitmapPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint uiPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int textColor;
    private final int panelColor;
    private final String scoreLabel;
    private final String lifeLabel;

    /**
     * 加载当前难度对应的图片资源、特效渲染器和顶部文字样式。
     *
     * @param context 用于访问资源、颜色和字符串的上下文
     * @param difficulty 本局游戏难度，决定背景图样式
     */
    GameRenderer(Context context, Difficulty difficulty) {
        images = new GameImages(context.getResources(), difficulty);
        effects = new CombatEffectsRenderer(images.explosion);
        textColor = context.getColor(R.color.game_text);
        panelColor = context.getColor(R.color.game_panel);
        scoreLabel = context.getString(R.string.game_score);
        lifeLabel = context.getString(R.string.game_life);
        uiPaint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
    }

    /**
     * 按从底到顶的图层顺序绘制一整帧游戏画面，仅由游戏线程在 {@link BaseGame} 中调用。
     *
     * @param canvas 已应用等比缩放和裁切的游戏画布
     * @param session 提供本帧所有飞行物、背景偏移和特效事件的单局状态
     */
    void draw(Canvas canvas, GameSession session) {
        int offset = session.getBackgroundOffset();
        canvas.drawBitmap(images.background, 0, offset, bitmapPaint);
        canvas.drawBitmap(images.background, 0, offset - FIELD_HEIGHT, bitmapPaint);

        for (AbstractFlyingObject supply : session.getSupplies()) {
            drawSprite(canvas, supply.getSprite(), supply.getLocationX(), supply.getLocationY(),
                    SUPPLY_SCALE);
        }
        drawEnemies(canvas, session.getEnemies());
        drawProjectiles(canvas, session.getHeroBullets());
        drawProjectiles(canvas, session.getEnemyBullets());
        AbstractFlyingObject hero = session.getHero();
        drawSprite(canvas, Sprite.HERO, hero.getLocationX(), hero.getLocationY(), 1f);
        if (session.isShieldActive()) {
            drawSprite(canvas, Sprite.SHIELD, hero.getLocationX(), hero.getLocationY() + 20, 1f);
        }
        effects.draw(canvas, session.getFrameEffects());
        drawHud(canvas, session);
    }

    /**
     * 查询是否仍有尚未播放完的命中、爆炸或炸弹波动画。
     * 游戏结束时 {@link BaseGame} 会借此决定是否继续多画几帧直到特效播完。
     *
     * @return 仍有特效动画在播放时返回 {@code true}，全部结束时返回 {@code false}
     */
    boolean hasActiveEffects() {
        return effects.hasActiveEffects();
    }

    /**
     * 绘制所有存活敌机，并根据敌机是否处于冰冻或减速状态选择对应贴图。
     *
     * @param canvas 游戏画布
     * @param enemies 当前场地内的敌机列表
     */
    private void drawEnemies(Canvas canvas, List<? extends AbstractFlyingObject> enemies) {
        for (AbstractFlyingObject enemy : enemies) {
            drawBitmap(canvas, images.getEnemy(enemy), enemy.getSprite(), enemy.getLocationX(),
                    enemy.getLocationY(), 1f);
        }
    }

    /**
     * 绘制英雄机或敌机子弹，并根据飞行速度方向旋转贴图，使斜向和环形弹道朝向飞行方向。
     *
     * @param canvas 游戏画布
     * @param projectiles 当前场地内的子弹列表
     */
    private void drawProjectiles(Canvas canvas, List<? extends AbstractFlyingObject> projectiles) {
        for (AbstractFlyingObject projectile : projectiles) {
            int x = projectile.getLocationX();
            int y = projectile.getLocationY();
            int speedX = projectile.getSpeedX();
            int speedY = projectile.getSpeedY();
            Sprite sprite = projectile.getSprite();
            if (speedX == 0 && speedY == 0) {
                drawSprite(canvas, sprite, x, y, PROJECTILE_SCALE);
                continue;
            }
            // The hero artwork points up and the enemy artwork points down by default.
            int initialAngle = sprite == Sprite.HERO_BULLET ? 0 : 180;
            float angle = (float) Math.toDegrees(Math.atan2(speedX, -speedY)) - initialAngle;
            int saved = canvas.save();
            canvas.rotate(angle, x, y);
            drawSprite(canvas, sprite, x, y, PROJECTILE_SCALE);
            canvas.restoreToCount(saved);
        }
    }

    /**
     * 按指定缩放倍率，以中心坐标绘制某个精灵的常规贴图。
     *
     * @param canvas 游戏画布
     * @param sprite 精灵枚举，同时决定贴图资源与逻辑宽高
     * @param x 精灵中心点的逻辑横坐标
     * @param y 精灵中心点的逻辑纵坐标
     * @param scale 相对逻辑尺寸的额外绘制缩放比例
     */
    private void drawSprite(Canvas canvas, Sprite sprite, int x, int y, float scale) {
        drawBitmap(canvas, images.get(sprite), sprite, x, y, scale);
    }

    /**
     * 将指定的位图按中心点和缩放比例映射到目标矩形后绘制到画布上。
     *
     * @param canvas 游戏画布
     * @param bitmap 实际要绘制的位图对象
     * @param sprite 提供基础逻辑宽高的精灵定义
     * @param x 目标中心点的逻辑横坐标
     * @param y 目标中心点的逻辑纵坐标
     * @param scale 相对逻辑尺寸的绘制缩放比例
     */
    private void drawBitmap(Canvas canvas, Bitmap bitmap, Sprite sprite, int x, int y, float scale) {
        float halfWidth = sprite.width * scale / 2f;
        float halfHeight = sprite.height * scale / 2f;
        spriteBounds.set(x - halfWidth, y - halfHeight, x + halfWidth, y + halfHeight);
        canvas.drawBitmap(bitmap, null, spriteBounds, bitmapPaint);
    }

    /**
     * 绘制场地顶部的半透明信息条，左侧显示累计得分，右侧显示英雄机当前生命值。
     *
     * @param canvas 游戏画布
     * @param session 提供实时得分与英雄机生命值的单局状态
     */
    private void drawHud(Canvas canvas, GameSession session) {
        uiPaint.setColor(panelColor);
        canvas.drawRoundRect(12, 12, FIELD_WIDTH - 12, 64, 12, 12, uiPaint);
        uiPaint.setColor(textColor);
        uiPaint.setTextSize(23);
        uiPaint.setTextAlign(Paint.Align.LEFT);
        canvas.drawText(scoreLabel + session.getScore(), 26, 46, uiPaint);
        uiPaint.setTextAlign(Paint.Align.RIGHT);
        canvas.drawText(lifeLabel + session.getHero().getHp(), FIELD_WIDTH - 26, 46, uiPaint);
    }
}

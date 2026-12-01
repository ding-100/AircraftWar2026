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

    GameRenderer(Context context, Difficulty difficulty) {
        images = new GameImages(context.getResources(), difficulty);
        effects = new CombatEffectsRenderer(images.explosion);
        textColor = context.getColor(R.color.game_text);
        panelColor = context.getColor(R.color.game_panel);
        scoreLabel = context.getString(R.string.game_score);
        lifeLabel = context.getString(R.string.game_life);
        uiPaint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
    }

    void draw(Canvas canvas, GameSession session) {
        int offset = session.getBackgroundOffset();
        canvas.drawBitmap(images.background, 0, offset, bitmapPaint);
        canvas.drawBitmap(images.background, 0, offset - FIELD_HEIGHT, bitmapPaint);

        for (AbstractFlyingObject supply : session.getSupplies()) {
            drawSprite(canvas, supply.getSprite(), supply.getLocationX(), supply.getLocationY(),
                    SUPPLY_SCALE);
        }
        drawEnemies(canvas, session.getEnemies(), offset);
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

    boolean hasActiveEffects() {
        return effects.hasActiveEffects();
    }

    private void drawEnemies(Canvas canvas, List<? extends AbstractFlyingObject> enemies, int frame) {
        for (AbstractFlyingObject enemy : enemies) {
            drawBitmap(canvas, images.getEnemy(enemy), enemy.getSprite(), enemy.getLocationX(),
                    enemy.getLocationY(), 1f);
            if (enemy.hasColdEffect()) {
                effects.drawFrost(canvas, enemy, frame);
            }
        }
    }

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

    private void drawSprite(Canvas canvas, Sprite sprite, int x, int y, float scale) {
        drawBitmap(canvas, images.get(sprite), sprite, x, y, scale);
    }

    private void drawBitmap(Canvas canvas, Bitmap bitmap, Sprite sprite, int x, int y, float scale) {
        float halfWidth = sprite.width * scale / 2f;
        float halfHeight = sprite.height * scale / 2f;
        spriteBounds.set(x - halfWidth, y - halfHeight, x + halfWidth, y + halfHeight);
        canvas.drawBitmap(bitmap, null, spriteBounds, bitmapPaint);
    }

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

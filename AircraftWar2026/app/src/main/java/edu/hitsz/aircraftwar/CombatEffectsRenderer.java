package edu.hitsz.aircraftwar;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

import edu.hitsz.aircraftwar.game.AbstractFlyingObject;
import edu.hitsz.aircraftwar.game.CombatEffect;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import static edu.hitsz.aircraftwar.game.AbstractFlyingObject.FIELD_HEIGHT;
import static edu.hitsz.aircraftwar.game.AbstractFlyingObject.FIELD_WIDTH;

final class CombatEffectsRenderer {
    private static final int GOLD = Color.rgb(255, 183, 70);
    private static final int IVORY = Color.rgb(255, 239, 192);
    private static final int AMBER = Color.rgb(255, 120, 38);
    private static final int ICE_BLUE = Color.rgb(45, 166, 230);
    private static final int ICE_WHITE = Color.rgb(212, 250, 255);
    private static final int HIT_FRAMES = 5;
    private static final int EXPLOSION_FRAMES = 12;
    private static final int WAVE_FRAMES = 14;

    private final List<Animation> animations = new ArrayList<>();
    private final Bitmap explosion;
    private final Paint light = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint spritePaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final RectF explosionBounds = new RectF();
    private final Path iceCrystal = new Path();

    CombatEffectsRenderer(Bitmap explosion) {
        this.explosion = explosion;
        light.setStrokeCap(Paint.Cap.ROUND);
    }

    void draw(Canvas canvas, List<CombatEffect> newEffects) {
        for (CombatEffect effect : newEffects) {
            animations.add(new Animation(effect));
        }

        Iterator<Animation> iterator = animations.iterator();
        while (iterator.hasNext()) {
            Animation animation = iterator.next();
            int duration = duration(animation.effect.kind());
            float progress = (float) animation.age / duration;
            switch (animation.effect.kind()) {
                case HIT -> drawHit(canvas, animation.effect, progress);
                case EXPLOSION -> drawExplosion(canvas, animation.effect, progress);
                case BOMB_WAVE -> drawBombWave(canvas, animation.effect, progress);
            }
            if (++animation.age >= duration) {
                iterator.remove();
            }
        }
    }

    boolean hasActiveEffects() {
        return !animations.isEmpty();
    }

    void drawFrost(Canvas canvas, AbstractFlyingObject enemy, int frame) {
        float x = enemy.getLocationX();
        float y = enemy.getLocationY();
        float halfWidth = enemy.getSprite().width * 0.55f;
        float halfHeight = enemy.getSprite().height * 0.53f;
        float strength = enemy.isFrozen() ? 1f : 0.55f;
        float shimmer = (float) (0.5 + 0.5 * Math.cos(frame * Math.PI / 32));

        light.setStyle(Paint.Style.FILL);
        light.setColor(ICE_BLUE);
        light.setAlpha(Math.round(62f * strength));
        canvas.drawOval(x - halfWidth, y - halfHeight, x + halfWidth, y + halfHeight, light);
        light.setStyle(Paint.Style.STROKE);
        light.setStrokeWidth(2.5f);
        light.setColor(ICE_WHITE);
        light.setAlpha(Math.round((118f + 47f * shimmer) * strength));
        canvas.drawOval(x - halfWidth, y - halfHeight, x + halfWidth, y + halfHeight, light);

        light.setStyle(Paint.Style.FILL);
        drawIceCrystal(canvas, x - halfWidth * 0.84f, y - halfHeight * 0.56f, 10f, strength);
        drawIceCrystal(canvas, x + halfWidth * 0.85f, y - halfHeight * 0.52f, 8f, strength);
        drawIceCrystal(canvas, x + halfWidth * 0.61f, y + halfHeight * 0.82f, 7f, strength);
    }

    private void drawIceCrystal(Canvas canvas, float x, float y, float size, float strength) {
        iceCrystal.rewind();
        iceCrystal.moveTo(x, y - size);
        iceCrystal.lineTo(x + size * 0.55f, y - size * 0.15f);
        iceCrystal.lineTo(x, y + size);
        iceCrystal.lineTo(x - size * 0.55f, y);
        iceCrystal.close();
        light.setColor(ICE_WHITE);
        light.setAlpha(Math.round(235f * strength));
        canvas.drawPath(iceCrystal, light);
        light.setColor(ICE_BLUE);
        light.setAlpha(Math.round(220f * strength));
        light.setStrokeWidth(1.2f);
        canvas.drawLine(x, y - size * 0.68f, x, y + size * 0.7f, light);
    }

    private void drawHit(Canvas canvas, CombatEffect effect, float progress) {
        float radius = 7f + 20f * progress;
        drawRing(canvas, effect, radius, 2f, GOLD, 0.65f * (1f - progress));
        drawSparks(canvas, effect, radius, progress, 4);
        light.setStyle(Paint.Style.FILL);
        light.setColor(IVORY);
        light.setAlpha(Math.round(255f * (1f - progress)));
        canvas.drawCircle(effect.x(), effect.y(), 4f * (1f - progress), light);
    }

    private void drawExplosion(Canvas canvas, CombatEffect effect, float progress) {
        float diameter = Math.max(62f, Math.min(164f, effect.sourceWidth() * 0.95f));
        float growth = easeOut(progress);
        float fade = 1f - progress;
        float size = diameter * (0.52f + 0.82f * growth);
        drawRing(canvas, effect, diameter * (0.2f + 0.68f * growth),
                3f * fade + 1f, AMBER, fade * 0.72f);
        drawSparks(canvas, effect, diameter * (0.35f + 0.7f * progress), progress, 8);
        explosionBounds.set(effect.x() - size / 2f, effect.y() - size / 2f,
                effect.x() + size / 2f, effect.y() + size / 2f);
        spritePaint.setAlpha(Math.round(255f * fade));
        canvas.drawBitmap(explosion, null, explosionBounds, spritePaint);
    }

    private void drawBombWave(Canvas canvas, CombatEffect effect, float progress) {
        float x = Math.max(effect.x(), FIELD_WIDTH - effect.x());
        float y = Math.max(effect.y(), FIELD_HEIGHT - effect.y());
        float reach = (float) Math.hypot(x, y);
        float radius = 24f + reach * easeOut(progress);
        float fade = 1f - progress;
        drawRing(canvas, effect, radius, 9f * fade + 2f, AMBER, 0.75f * fade);
        drawRing(canvas, effect, radius - 7f, 3f, IVORY, 0.95f * fade);
        drawRing(canvas, effect, radius * 0.84f, 2f, GOLD, 0.50f * fade);
        if (progress < 0.2f) {
            canvas.drawColor(Color.argb(Math.round(46f * (1f - progress / 0.2f)), 255, 152, 44));
        }
    }

    private void drawRing(Canvas canvas, CombatEffect effect, float radius, float stroke,
                          int color, float opacity) {
        light.setStyle(Paint.Style.STROKE);
        light.setStrokeWidth(stroke);
        light.setColor(color);
        light.setAlpha(Math.round(255f * opacity));
        canvas.drawCircle(effect.x(), effect.y(), radius, light);
    }

    private void drawSparks(Canvas canvas, CombatEffect effect, float radius, float progress,
                            int count) {
        light.setStyle(Paint.Style.STROKE);
        light.setStrokeWidth(2.5f - progress);
        float length = 12f * (1f - progress);
        for (int index = 0; index < count; index++) {
            double angle = index * 2.0 * Math.PI / count + 0.32;
            float x = (float) Math.cos(angle);
            float y = (float) Math.sin(angle);
            light.setColor(index % 2 == 0 ? IVORY : GOLD);
            light.setAlpha(Math.round(255f * (1f - progress)));
            canvas.drawLine(effect.x() + x * (radius - length), effect.y() + y * (radius - length),
                    effect.x() + x * radius, effect.y() + y * radius, light);
        }
    }

    private static float easeOut(float progress) {
        float remaining = 1f - progress;
        return 1f - remaining * remaining;
    }

    private static int duration(CombatEffect.Kind kind) {
        return switch (kind) {
            case HIT -> HIT_FRAMES;
            case EXPLOSION -> EXPLOSION_FRAMES;
            case BOMB_WAVE -> WAVE_FRAMES;
        };
    }

    private static final class Animation {
        private final CombatEffect effect;
        private int age;

        Animation(CombatEffect effect) {
            this.effect = effect;
        }
    }
}

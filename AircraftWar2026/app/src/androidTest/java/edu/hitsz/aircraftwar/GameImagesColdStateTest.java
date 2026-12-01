package edu.hitsz.aircraftwar;

import android.content.res.Resources;
import android.graphics.BitmapFactory;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import edu.hitsz.aircraftwar.game.AbstractFlyingObject;
import edu.hitsz.aircraftwar.game.Difficulty;
import edu.hitsz.aircraftwar.game.Sprite;

import org.junit.Test;
import org.junit.runner.RunWith;

import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

@RunWith(AndroidJUnit4.class)
public final class GameImagesColdStateTest {
    @Test
    public void eachEnemyUsesItsOwnFrozenAndSlowedImagesAndSwitchesBack() {
        Resources resources = InstrumentationRegistry.getInstrumentation()
                .getTargetContext().getResources();
        GameImages images = new GameImages(resources, Difficulty.EASY);

        assertColdPair(resources, images, Sprite.MOB, R.drawable.mob_frozen, R.drawable.mob_slowed);
        assertColdPair(resources, images, Sprite.ELITE, R.drawable.elite_frozen,
                R.drawable.elite_slowed);
        assertColdPair(resources, images, Sprite.ELITE_PRO, R.drawable.elite_pro_frozen,
                R.drawable.elite_pro_slowed);
        assertColdPair(resources, images, Sprite.ELITE_PLUS, R.drawable.elite_plus_frozen,
                R.drawable.elite_plus_slowed);
        assertColdPair(resources, images, Sprite.BOSS, R.drawable.boss_frozen, R.drawable.boss_slowed);
    }

    private void assertColdPair(Resources resources, GameImages images, Sprite sprite,
                                int frozenId, int slowedId) {
        TestEnemy enemy = new TestEnemy(sprite);
        assertSame(images.get(sprite), images.getEnemy(enemy));

        enemy.freezeForOneStep();
        assertTrue(images.getEnemy(enemy).sameAs(BitmapFactory.decodeResource(resources, frozenId)));
        enemy.forward();
        assertSame(images.get(sprite), images.getEnemy(enemy));

        enemy.slowForOneStep();
        assertTrue(images.getEnemy(enemy).sameAs(BitmapFactory.decodeResource(resources, slowedId)));
        enemy.forward();
        assertSame(images.get(sprite), images.getEnemy(enemy));
    }

    private static final class TestEnemy extends AbstractFlyingObject {
        TestEnemy(Sprite sprite) {
            super(256, 100, 2, 8, sprite);
        }

        void freezeForOneStep() {
            freeze(STEP_MILLIS);
        }

        void slowForOneStep() {
            slow(2, STEP_MILLIS);
        }
    }
}

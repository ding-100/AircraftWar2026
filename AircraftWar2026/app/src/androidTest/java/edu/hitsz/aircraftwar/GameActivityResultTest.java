package edu.hitsz.aircraftwar;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Instrumentation;
import android.content.Intent;
import android.os.Handler;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import edu.hitsz.aircraftwar.game.Difficulty;
import edu.hitsz.aircraftwar.game.GameEvent;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.lang.reflect.Field;
import java.util.EnumSet;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

@RunWith(AndroidJUnit4.class)
public final class GameActivityResultTest {
    private final Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
    private GameActivity activity;
    private Activity ranking;

    @Before
    public void openGame() {
        Intent intent = GameActivity.createIntent(instrumentation.getTargetContext(), Difficulty.EASY, false);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        activity = (GameActivity) instrumentation.startActivitySync(intent);
        instrumentation.runOnMainSync(() -> game().setScreenActive(false));
    }

    @After
    public void closeScreens() {
        instrumentation.runOnMainSync(() -> {
            if (ranking != null) {
                ranking.finish();
            }
            if (activity != null) {
                activity.finish();
            }
        });
        instrumentation.waitForIdleSync();
    }

    @Test
    public void repeatedResultKeepsOneDialogAndReplayCreatesANewRound() {
        BaseGame firstRound = game();
        finishRound(70);
        AlertDialog firstResult = result();
        assertNotNull(firstResult);
        assertEquals(activity.getString(R.string.final_score, 70),
                ((TextView) firstResult.findViewById(android.R.id.message)).getText().toString());

        finishRound(70);
        assertSame(firstResult, result());
        click(firstResult, AlertDialog.BUTTON_NEUTRAL);
        assertNull(result());
        assertNotSame(firstRound, game());

        finishRound(0);
        assertNotSame(firstResult, result());
        click(result(), AlertDialog.BUTTON_NEGATIVE);
        assertTrue(activity.isFinishing());
    }

    @Test
    public void backgroundResultIsDeferredUntilResume() {
        instrumentation.runOnMainSync(activity::onPause);
        finishRound(70);
        assertNull(result());

        instrumentation.runOnMainSync(activity::onResume);
        assertNotNull(result());
        assertEquals(activity.getString(R.string.final_score, 70),
                ((TextView) result().findViewById(android.R.id.message)).getText().toString());
    }

    @Test
    public void savingResultPassesTheOriginalScoreAndRoundToRanking() {
        Instrumentation.ActivityMonitor monitor = instrumentation.addMonitor(
                RankActivity.class.getName(), null, false);
        try {
            finishRound(70);
            String roundId = field("roundId", String.class);
            click(result(), AlertDialog.BUTTON_POSITIVE);
            ranking = instrumentation.waitForMonitorWithTimeout(monitor, 3000);
            assertNotNull(ranking);
            assertEquals("EASY", ranking.getIntent().getStringExtra("difficulty"));
            assertEquals(70, ranking.getIntent().getIntExtra("score", -1));
            assertEquals(roundId, ranking.getIntent().getStringExtra("round_id"));
            assertTrue(activity.isFinishing());
        } finally {
            instrumentation.removeMonitor(monitor);
        }
    }

    private void finishRound(int score) {
        // 从游戏线程到页面的消息边界注入结果，避免测试依赖随机刷怪和碰撞时机。
        Handler handler = field("gameHandler", Handler.class);
        handler.obtainMessage(BaseGame.FRAME_EVENTS,
                new BaseGame.FrameEvents(EnumSet.of(GameEvent.GAME_OVER), score)).sendToTarget();
        instrumentation.waitForIdleSync();
    }

    private void click(AlertDialog dialog, int button) {
        instrumentation.runOnMainSync(() -> dialog.getButton(button).performClick());
        instrumentation.waitForIdleSync();
    }

    private BaseGame game() {
        FrameLayout container = activity.findViewById(R.id.game_container);
        return (BaseGame) container.getChildAt(0);
    }

    private AlertDialog result() {
        return field("resultDialog", AlertDialog.class);
    }

    private <T> T field(String name, Class<T> type) {
        // 只在测试里读取内部状态，避免为测试增加生产接口。
        try {
            Field field = GameActivity.class.getDeclaredField(name);
            field.setAccessible(true);
            return type.cast(field.get(activity));
        } catch (ReflectiveOperationException exception) {
            throw new AssertionError(exception);
        }
    }
}

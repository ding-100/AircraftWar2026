package edu.hitsz.aircraftwar.music;

import android.app.Instrumentation;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.os.SystemClock;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.lang.reflect.Field;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

@RunWith(AndroidJUnit4.class)
public final class MyMediaPlayerTest {
    private final Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
    private MyMediaPlayer music;

    @Before
    public void prepareTracks() {
        instrumentation.runOnMainSync(() -> music = new MyMediaPlayer(
                instrumentation.getTargetContext(), new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME).build()));
        long deadline = SystemClock.uptimeMillis() + 5000;
        boolean[] prepared = {false};
        while (!prepared[0] && SystemClock.uptimeMillis() < deadline) {
            instrumentation.runOnMainSync(() -> prepared[0] =
                    isPrepared("regular") && isPrepared("boss"));
            if (!prepared[0]) {
                SystemClock.sleep(20);
            }
        }
        assertTrue("Both bundled music tracks should prepare", prepared[0]);
    }

    @After
    public void releaseTracks() {
        if (music != null) {
            instrumentation.runOnMainSync(music::release);
        }
    }

    @Test
    public void bossEntryAndExitKeepOnlyTheSelectedTrackPlaying() {
        assertPlayback(true, false);
        assertPlayback(true, true);
        assertPlayback(true, false);
    }

    @Test
    public void pausedTracksStaySilentWhenTheBossStateChanges() {
        assertPlayback(true, false);
        assertPlayback(false, false);
        assertPlayback(false, true);
        assertPlayback(true, true);
    }

    private void assertPlayback(boolean canPlay, boolean bossActive) {
        instrumentation.runOnMainSync(() -> {
            music.update(canPlay, bossActive);
            assertEquals(canPlay && !bossActive, player("regular").isPlaying());
            assertEquals(canPlay && bossActive, player("boss").isPlaying());
        });
    }

    private boolean isPrepared(String name) {
        return (boolean) field(track(name), "isPrepared");
    }

    private MediaPlayer player(String name) {
        return (MediaPlayer) field(track(name), "player");
    }

    private Object track(String name) {
        return field(music, name);
    }

    private Object field(Object owner, String name) {
        // 检查真实播放器的播放状态，不为测试暴露新的生产接口。
        try {
            Field field = owner.getClass().getDeclaredField(name);
            field.setAccessible(true);
            return field.get(owner);
        } catch (ReflectiveOperationException exception) {
            throw new AssertionError(exception);
        }
    }
}

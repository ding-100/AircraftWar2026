package edu.hitsz.aircraftwar.music;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;

import edu.hitsz.aircraftwar.game.GameEvent;

import java.util.Set;

/**
 * 统一管理对局期间的背景音乐、短音效和系统音频焦点。
 * 所有方法都在主线程由 {@code GameActivity} 调用，按页面前后台状态和 Boss 进出场状态协调播放。
 */
public final class GameAudio {
    private final AudioManager audioManager;
    private final AudioFocusRequest focusRequest;
    private final MyMediaPlayer music;
    private final MySoundPool effects;
    private boolean isForeground;
    private boolean hasAudioFocus;
    private boolean isBossActive;
    private boolean isFinished;
    private boolean isReleased;

    /**
     * 初始化背景音乐播放器、音效池以及向 Android 申请音频焦点的请求对象。
     *
     * @param context 应用级上下文，用于加载音频资源和获取 {@link AudioManager}
     */
    public GameAudio(Context context) {
        AudioAttributes attributes = new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build();
        music = new MyMediaPlayer(context, attributes);
        effects = new MySoundPool(context, attributes);
        audioManager = context.getSystemService(AudioManager.class);
        focusRequest = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(attributes)
                .setWillPauseWhenDucked(true)
                .setOnAudioFocusChangeListener(this::onFocusChanged)
                .build();
    }

    /** 重置对局结束和 Boss 标记，将背景音乐倒回开头并按当前焦点状态同步播放。 */
    public void startRound() {
        isFinished = false;
        isBossActive = false;
        music.reset();
        syncPlayback();
    }

    /**
     * 随页面进入前台或退到后台同步申请或释放系统音频焦点，并暂停或恢复全部音频。
     *
     * @param isForeground 页面处于前台且允许出声时为 {@code true}，暂停或离开时为 {@code false}
     */
    public void setForeground(boolean isForeground) {
        this.isForeground = isForeground;
        if (isForeground) {
            hasAudioFocus = audioManager.requestAudioFocus(focusRequest)
                    == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
        } else {
            hasAudioFocus = false;
            audioManager.abandonAudioFocusRequest(focusRequest);
        }
        syncPlayback();
    }

    /**
     * 消费一帧内的游戏事件，按需切换普通/Boss 背景音乐、在游戏结束时停播 BGM，并播放对应短音效。
     *
     * @param events 游戏线程发回的本帧事件集合
     */
    public void playEvents(Set<GameEvent> events) {
        if (events.contains(GameEvent.BOSS_ENTERED)) {
            isBossActive = true;
        } else if (events.contains(GameEvent.BOSS_LEFT)) {
            isBossActive = false;
        }
        if (events.contains(GameEvent.GAME_OVER)) {
            isFinished = true;
        }
        syncPlayback();
        if (canPlay()) {
            for (GameEvent event : events) {
                effects.play(event);
            }
        }
    }

    /** 在页面销毁时放弃音频焦点并彻底释放底层播放器与音效池占用的系统资源。 */
    public void release() {
        setForeground(false);
        isReleased = true;
        music.release();
        effects.release();
    }

    /**
     * 由 Android {@link AudioManager} 在系统音频焦点被其他应用抢占或归还时回调。
     *
     * @param change 系统传入的焦点变化常量，例如 {@link AudioManager#AUDIOFOCUS_GAIN}
     */
    private void onFocusChanged(int change) {
        if (isReleased) {
            return;
        }
        hasAudioFocus = change == AudioManager.AUDIOFOCUS_GAIN;
        syncPlayback();
    }

    /** 根据前台状态、音频焦点、Boss 状态和对局是否结束，统一更新背景音乐与音效池状态。 */
    private void syncPlayback() {
        boolean canPlay = canPlay();
        music.update(canPlay && !isFinished, isBossActive);
        effects.setPaused(!canPlay);
    }

    /**
     * 判断当前是否同时满足页面位于前台且持有系统音频焦点。
     *
     * @return 允许播放声音时返回 {@code true}，否则返回 {@code false}
     */
    private boolean canPlay() {
        return isForeground && hasAudioFocus;
    }
}

package edu.hitsz.aircraftwar.music;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.util.Log;

import edu.hitsz.aircraftwar.R;

import java.io.IOException;

/**
 * 管理普通背景音乐与 Boss 背景音乐两条循环音轨。
 * 两条音轨各自持有独立的 {@link MediaPlayer}，暂停时保留播放进度，直到新一局重置时才回到开头。
 */
final class MyMediaPlayer {
    private static final String TAG = "AircraftWarAudio";

    private final Track regular;
    private final Track boss;
    private boolean isBossActive;
    private boolean canPlay;

    /**
     * 分别异步准备普通背景乐与 Boss 背景乐两条音轨。
     *
     * @param context 用于打开 {@code res/raw} 音频文件的上下文
     * @param attributes 统一的音频用途与内容类型属性
     */
    MyMediaPlayer(Context context, AudioAttributes attributes) {
        regular = new Track(context, R.raw.bgm, attributes);
        boss = new Track(context, R.raw.bgm_boss, attributes);
    }

    /**
     * 更新当前播放许可与 Boss 状态，并立刻同步两条音轨的播放或暂停状态。
     *
     * @param canPlay 页面在前台、持有焦点且对局尚未结束时为 {@code true}
     * @param isBossActive 当前场上存在 Boss 时为 {@code true}
     */
    void update(boolean canPlay, boolean isBossActive) {
        this.canPlay = canPlay;
        this.isBossActive = isBossActive;
        sync();
    }

    /** 将普通与 Boss 两条音轨都倒回开头，供新开一局时使用。 */
    void reset() {
        regular.rewind();
        boss.rewind();
    }

    /** 释放两条音轨各自持有的 {@link MediaPlayer} 资源。 */
    void release() {
        regular.release();
        boss.release();
    }

    /** 按当前 {@code isBossActive} 和 {@code canPlay} 状态决定哪条音轨播放、哪条暂停。 */
    private void sync() {
        if (isBossActive) {
            regular.setPlaying(false);
            boss.setPlaying(canPlay);
        } else {
            boss.setPlaying(false);
            regular.setPlaying(canPlay);
        }
    }

    /** 封装单条循环音轨的 {@link MediaPlayer} 实例及其异步准备与播放状态。 */
    private final class Track {
        private final MediaPlayer player = new MediaPlayer();
        private boolean isPrepared;
        private boolean isPlaying;

        /**
         * 配置音频属性、监听器和数据源，并调用 {@link MediaPlayer#prepareAsync()} 在后台解码准备。
         *
         * @param context 用于读取原始音频资源的上下文
         * @param resourceId {@code R.raw.*} 音频资源 ID
         * @param attributes 音频用途属性
         */
        Track(Context context, int resourceId, AudioAttributes attributes) {
            player.setAudioAttributes(attributes);
            player.setOnPreparedListener(prepared -> {
                isPrepared = true;
                prepared.setLooping(true);
                sync();
            });
            player.setOnErrorListener((failed, what, extra) -> {
                isPrepared = false;
                isPlaying = false;
                Log.w(TAG, "Music playback failed: " + what + "/" + extra);
                return true;
            });
            try (AssetFileDescriptor audio = context.getResources().openRawResourceFd(resourceId)) {
                player.setDataSource(audio.getFileDescriptor(), audio.getStartOffset(), audio.getLength());
                player.prepareAsync();
            } catch (IOException | IllegalArgumentException exception) {
                Log.w(TAG, "Could not prepare music resource " + resourceId, exception);
            }
        }

        /**
         * 按目标状态启动或暂停当前音轨；尚未准备完成或状态未变化时直接跳过。
         *
         * @param shouldPlay 期望播放时为 {@code true}，期望暂停时为 {@code false}
         */
        void setPlaying(boolean shouldPlay) {
            if (!isPrepared || shouldPlay == isPlaying) {
                return;
            }
            if (shouldPlay) {
                player.start();
            } else {
                player.pause();
            }
            isPlaying = shouldPlay;
        }

        /** 在音轨已准备完成时将播放位置移回 0 毫秒处。 */
        void rewind() {
            if (isPrepared) {
                player.seekTo(0);
            }
        }

        /** 标记音轨失效并释放底层 {@link MediaPlayer}。 */
        void release() {
            isPrepared = false;
            player.release();
        }
    }
}

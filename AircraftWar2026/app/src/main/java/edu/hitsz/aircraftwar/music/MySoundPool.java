package edu.hitsz.aircraftwar.music;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.SoundPool;

import edu.hitsz.aircraftwar.R;
import edu.hitsz.aircraftwar.game.GameEvent;

import java.util.EnumMap;
import java.util.HashSet;
import java.util.Set;

/**
 * 使用 {@link SoundPool} 预加载并播放命中、拾取补给、炸弹爆炸和游戏结束四种短音效。
 * 只有异步加载完成后才允许触发对应音效，避免加载未就绪时播放失败。
 */
final class MySoundPool {
    private final SoundPool soundPool;
    private final EnumMap<GameEvent, Integer> sounds = new EnumMap<>(GameEvent.class);
    private final Set<Integer> loaded = new HashSet<>();
    private boolean isReleased;

    /**
     * 创建最多支持 4 路并发的音效池，注册加载完成回调并预加载 4 个短音效文件。
     *
     * @param context 用于读取 {@code res/raw} 音效资源的上下文
     * @param attributes 统一的音频用途与内容类型属性
     */
    MySoundPool(Context context, AudioAttributes attributes) {
        soundPool = new SoundPool.Builder().setMaxStreams(4).setAudioAttributes(attributes).build();
        soundPool.setOnLoadCompleteListener((pool, id, status) -> {
            if (!isReleased && status == 0) {
                loaded.add(id);
            }
        });
        load(context, GameEvent.BULLET_HIT, R.raw.bullet_hit);
        load(context, GameEvent.SUPPLY_COLLECTED, R.raw.get_supply);
        load(context, GameEvent.BOMB_EXPLODED, R.raw.bomb_explosion);
        load(context, GameEvent.GAME_OVER, R.raw.game_over);
    }

    /**
     * 加载单个原始音效文件，并建立游戏事件与音效编号之间的映射。
     *
     * @param context 应用上下文
     * @param event 触发该音效的 {@link GameEvent}
     * @param resourceId {@code R.raw.*} 音效资源 ID
     */
    private void load(Context context, GameEvent event, int resourceId) {
        sounds.put(event, soundPool.load(context, resourceId, 1));
    }

    /**
     * 若指定事件绑定了音效且该音效已加载完成，则立即播放一次。
     *
     * @param event 本帧发生的游戏事件
     */
    void play(GameEvent event) {
        Integer id = sounds.get(event);
        if (loaded.contains(id)) {
            int priority = event == GameEvent.GAME_OVER ? 2 : 1;
            soundPool.play(id, 0.8f, 0.8f, priority, 0, 1f);
        }
    }

    /**
     * 随页面暂停或恢复统一静音挂起或恢复正在播放的所有短音效流。
     *
     * @param isPaused 需要暂停时为 {@code true}，恢复时为 {@code false}
     */
    void setPaused(boolean isPaused) {
        if (isPaused) {
            soundPool.autoPause();
        } else {
            soundPool.autoResume();
        }
    }

    /** 标记已释放并回收底层 {@link SoundPool} 占用的系统音频资源。 */
    void release() {
        isReleased = true;
        soundPool.release();
    }
}

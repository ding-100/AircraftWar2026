package edu.hitsz.aircraftwar;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * 使用 {@link SharedPreferences} 持久化保存主菜单中的音乐与音效总开关状态。
 */
final class MusicSettings {
    private static final String AUDIO_ENABLED = "audio_enabled";

    /** 仅通过静态方法读写设置，构造方法仅供类内部使用。 */
    private MusicSettings() {
    }

    /**
     * 读取上次保存的音频开关状态，首次安装尚未写入时默认返回 {@code true}。
     *
     * @param context 用于访问应用私有设置的上下文
     * @return 开启声音时返回 {@code true}，静音时返回 {@code false}
     */
    static boolean isEnabled(Context context) {
        return preferences(context).getBoolean(AUDIO_ENABLED, true);
    }

    /**
     * 将用户新切换的音频开关状态异步写入磁盘。
     *
     * @param context 用于访问应用私有设置的上下文
     * @param isEnabled 开关的新状态
     */
    static void setEnabled(Context context, boolean isEnabled) {
        preferences(context).edit().putBoolean(AUDIO_ENABLED, isEnabled).apply();
    }

    /**
     * 打开本应用私有的 {@code settings} 键值配置文件。
     *
     * @param context 用于获取配置对象的上下文
     * @return 名为 {@code settings} 的 {@link SharedPreferences} 实例
     */
    private static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences("settings", Context.MODE_PRIVATE);
    }
}

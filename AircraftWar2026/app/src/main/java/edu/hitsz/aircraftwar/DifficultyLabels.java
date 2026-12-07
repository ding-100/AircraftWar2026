package edu.hitsz.aircraftwar;

import edu.hitsz.aircraftwar.game.Difficulty;

/**
 * 将逻辑层的 {@link Difficulty} 枚举映射为界面展示用的中文字符串资源 ID。
 */
final class DifficultyLabels {
    /** 仅通过静态方法调用，构造方法仅供类内部使用。 */
    private DifficultyLabels() {
    }

    /**
     * 获取指定难度对应的中文名称资源 ID。
     *
     * @param difficulty 游戏难度枚举
     * @return {@code R.string.difficulty_*} 字符串资源 ID
     */
    static int nameOf(Difficulty difficulty) {
        return switch (difficulty) {
            case EASY -> R.string.difficulty_easy;
            case NORMAL -> R.string.difficulty_normal;
            case HARD -> R.string.difficulty_hard;
        };
    }
}

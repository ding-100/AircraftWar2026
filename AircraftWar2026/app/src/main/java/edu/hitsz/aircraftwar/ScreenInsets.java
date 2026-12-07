package edu.hitsz.aircraftwar;

import android.graphics.Insets;
import android.view.View;
import android.view.WindowInsets;

/**
 * 适配系统状态栏、导航栏和刘海屏（display cutout）的辅助工具。
 * 在根视图原有内边距的基础上叠加系统安全区边距，防止标题和按钮被遮挡。
 */
final class ScreenInsets {
    /** 仅通过静态方法使用，构造方法仅供类内部使用。 */
    private ScreenInsets() {
    }

    /**
     * 为页面根视图注册窗口边距监听，在系统分配边距时自动累加安全区 padding。
     *
     * @param root 需要避开系统栏与挖孔区域的根视图
     */
    static void applyTo(View root) {
        int left = root.getPaddingLeft();
        int top = root.getPaddingTop();
        int right = root.getPaddingRight();
        int bottom = root.getPaddingBottom();
        root.setOnApplyWindowInsetsListener((view, windowInsets) -> {
            Insets bars = windowInsets.getInsets(WindowInsets.Type.systemBars()
                    | WindowInsets.Type.displayCutout());
            view.setPadding(left + bars.left, top + bars.top, right + bars.right, bottom + bars.bottom);
            return windowInsets;
        });
    }
}

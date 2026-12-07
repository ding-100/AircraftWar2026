package edu.hitsz.aircraftwar;

import android.content.Context;
import android.graphics.Canvas;
import android.os.Handler;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.SurfaceHolder;
import android.view.SurfaceView;

import edu.hitsz.aircraftwar.game.Difficulty;
import edu.hitsz.aircraftwar.game.GameEvent;
import edu.hitsz.aircraftwar.game.GameSession;

import java.util.EnumSet;

import static edu.hitsz.aircraftwar.game.AbstractFlyingObject.FIELD_HEIGHT;
import static edu.hitsz.aircraftwar.game.AbstractFlyingObject.FIELD_WIDTH;
import static edu.hitsz.aircraftwar.game.AbstractFlyingObject.STEP_MILLIS;

/**
 * 游戏主画布控件，继承自 {@link SurfaceView} 并在独立游戏线程中按固定步长推进和绘制对局。
 * 主线程负责写入触摸目标与页面前后台状态，游戏线程负责更新 {@link GameSession}、绘制画面并向主线程汇报帧事件。
 */
final class BaseGame extends SurfaceView implements SurfaceHolder.Callback, Runnable {
    /** 发往主线程 {@link Handler} 的单帧事件消息编号。 */
    static final int FRAME_EVENTS = 1;

    private final Handler screenHandler;
    private final GameSession session;
    private final GameRenderer renderer;
    private final int borderColor;
    private final Object screenStateLock = new Object();

    // 保存游戏场地画多大、从哪里开始画。绘图和触摸坐标换算共用这组数据。
    private volatile Viewport viewport = new Viewport(1f, 0f, 0f);
    private volatile boolean isRunning;
    private boolean isSurfaceReady;
    private boolean isScreenActive;
    private Thread gameThread;
    // 主线程一次写入一对触摸坐标，游戏线程读取这一对坐标后才移动飞机。
    private volatile TouchPosition target;

    /**
     * 初始化单局逻辑、渲染器与画布边框色，并向 {@link SurfaceHolder} 注册生命周期回调。
     *
     * @param context 宿主页面上下文，用于加载图片、颜色和无障碍说明
     * @param difficulty 本局使用的游戏难度
     * @param screenHandler 主线程消息处理器，用于把帧事件传回 {@link GameActivity}
     */
    BaseGame(Context context, Difficulty difficulty, Handler screenHandler) {
        super(context);
        this.screenHandler = screenHandler;
        session = new GameSession(difficulty);
        renderer = new GameRenderer(context, difficulty);
        setContentDescription(context.getString(R.string.game_controls));
        borderColor = getResources().getColor(R.color.window_background, context.getTheme());
        // 登记后，Android 会在绘图区创建、大小变化或销毁时通知当前控件。
        getHolder().addCallback(this);
    }

    /**
     * 由 {@link GameActivity} 在前后台切换时调用，控制游戏线程暂停等待或恢复运行。
     *
     * @param isActive 页面处于前台且对局进行中时为 {@code true}，暂停或结束时为 {@code false}
     */
    void setScreenActive(boolean isActive) {
        synchronized (screenStateLock) {
            isScreenActive = isActive;
            if (isActive) {
                screenStateLock.notifyAll();
            }
        }
        if (isActive) {
            startLoopIfReady();
        }
    }

    /**
     * 由 Android 在底层绘图表面创建完成后调用，标记画布就绪并尝试启动游戏循环。
     *
     * @param holder 当前 {@link SurfaceView} 对应的表面控制器
     */
    @Override
    public void surfaceCreated(SurfaceHolder holder) {
        isSurfaceReady = true;
        startLoopIfReady();
    }

    /**
     * 由 Android 在绘图区首次确定尺寸或大小改变时调用，计算逻辑场地到屏幕的等比缩放与居中偏移。
     *
     * @param holder 当前表面控制器
     * @param format 表面像素格式
     * @param width 视图当前的屏幕像素宽度
     * @param height 视图当前的屏幕像素高度
     */
    @Override
    public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) {
        // 等比放大
        float scale = Math.min(
                (float) width / FIELD_WIDTH, (float) height / FIELD_HEIGHT);
        // 取宽、高中较小的比例让场地完整放下，再把剩余空间平分，让场地居中。
        viewport = new Viewport(scale,
                (width - FIELD_WIDTH * scale) / 2f,
                (height - FIELD_HEIGHT * scale) / 2f);
    }

    /**
     * 由 Android 在绘图表面即将销毁前调用，阻塞等待游戏线程退出，确保不再向失效画布绘制。
     *
     * @param holder 即将被销毁的表面控制器
     */
    @Override
    public void surfaceDestroyed(SurfaceHolder holder) {
        isSurfaceReady = false;
        // Wait until the drawing thread releases the Canvas before Android destroys the surface.
        stopLoop();
    }

    /** 当页面位于前台且绘图表面已就绪时，创建并启动唯一的游戏线程。 */
    private void startLoopIfReady() {
        // 页面进入前台和绘图区创建都可能调用这里，等两边都准备好后只启动一次。
        if (!isScreenActive || !isSurfaceReady || gameThread != null) {
            return;
        }
        isRunning = true;
        gameThread = new Thread(this, "AircraftWar-Game");
        gameThread.start();
    }

    /** 通知游戏线程停止并等待其彻底结束，避免表面销毁后仍持有 {@link Canvas}。 */
    private void stopLoop() {
        if (gameThread == null) {
            return;
        }
        isRunning = false;
        gameThread.interrupt();
        boolean wasInterrupted = false;
        while (gameThread.isAlive()) {
            try {
                gameThread.join();
            } catch (InterruptedException exception) {
                wasInterrupted = true;
            }
        }
        gameThread = null;
        if (wasInterrupted) {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * 在页面退到后台时阻塞挂起游戏线程，直到页面重新激活或循环停止。
     *
     * @return 游戏循环应继续执行下一帧时返回 {@code true}，被停止或中断时返回 {@code false}
     */
    private boolean awaitActiveScreen() {
        synchronized (screenStateLock) {
            while (isRunning && !isScreenActive) {
                try {
                    // wait() 会放开这把锁，主线程才能更新页面状态并唤醒游戏线程。
                    screenStateLock.wait();
                } catch (InterruptedException exception) {
                    return false;
                }
            }
            return isRunning;
        }
    }

    /** 游戏线程主循环：按 {@code STEP_MILLIS} 节奏读取触摸位置、推进逻辑、绘制一帧并向主线程投递事件。 */
    @Override
    public void run() {
        while (awaitActiveScreen()) {
            long startedAt = SystemClock.uptimeMillis();
            TouchPosition currentTarget = target;
            if (currentTarget != null && !session.isGameOver()) {
                session.moveHero(currentTarget.x(), currentTarget.y());
            }
            EnumSet<GameEvent> events = session.update();
            drawFrame();
            if (!events.isEmpty()) {
                FrameEvents frame = new FrameEvents(events, session.getScore());
                screenHandler.obtainMessage(FRAME_EVENTS, frame).sendToTarget();
            }
            if (session.isGameOver() && !renderer.hasActiveEffects()) {
                return;
            }
            // 本轮更新和绘图用掉的时间从目标间隔里扣除，线程只休息剩下的时间。
            long delay = STEP_MILLIS - (SystemClock.uptimeMillis() - startedAt);
            if (delay > 0) {
                try {
                    Thread.sleep(delay);
                } catch (InterruptedException exception) {
                    return;
                }
            }
        }
    }

    /** 锁定画布表面，应用等比缩放和裁切后委托 {@link GameRenderer} 绘制当前帧，最后解锁提交显示。 */
    private void drawFrame() {
        SurfaceHolder holder = getHolder();
        Canvas canvas = holder.lockCanvas();
        if (canvas == null) {
            return;
        }
        try {
            Viewport current = viewport;
            canvas.drawColor(borderColor);
            canvas.translate(current.left(), current.top());
            canvas.scale(current.scale(), current.scale());
            canvas.clipRect(0, 0, FIELD_WIDTH, FIELD_HEIGHT);
            renderer.draw(canvas, session);
        } finally {
            holder.unlockCanvasAndPost(canvas);
        }
    }

    /**
     * 由 Android 在用户触摸画布时在主线程调用，将屏幕触摸点换算为游戏逻辑坐标供游戏线程读取。
     *
     * @param event 系统传入的触摸事件对象
     * @return 始终返回 {@code true}，表示当前控件消费本次触摸序列
     */
    @Override
    public boolean onTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_MOVE
                || action == MotionEvent.ACTION_UP) {
            // 手指坐标先减去场地的左上角偏移，再除以缩放比例，得到游戏里的位置。
            Viewport current = viewport;
            if (current.scale() > 0) {
                target = new TouchPosition(
                        Math.round((event.getX() - current.left()) / current.scale()),
                        Math.round((event.getY() - current.top()) / current.scale()));
            }
        }
        if (action == MotionEvent.ACTION_UP) {
            performClick();
        }
        return true;
    }

    /**
     * 配合 {@link #onTouchEvent(MotionEvent)} 满足 Android 无障碍点击规范。
     *
     * @return 始终返回 {@code true}
     */
    @Override
    public boolean performClick() {
        super.performClick();
        return true;
    }

    /**
     * 游戏线程在单帧结束后发往主线程的事件快照。
     *
     * @param events 本帧产生的游戏事件集合，用于播放音效或触发结算
     * @param score 本帧结束时的累计得分
     */
    record FrameEvents(EnumSet<GameEvent> events, int score) {
    }

    /**
     * 换算到游戏逻辑坐标系中的最新触摸位置，由主线程写入、游戏线程读取。
     *
     * @param x 逻辑场地横坐标
     * @param y 逻辑场地纵坐标
     */
    private record TouchPosition(int x, int y) {
    }

    /**
     * 逻辑场地在屏幕中的显示参数，绘制画面和触摸换算共用同一份快照。
     *
     * @param scale 逻辑坐标到屏幕像素的等比缩放倍数
     * @param left 逻辑场地左边缘在视图中的像素偏移
     * @param top 逻辑场地顶部在视图中的像素偏移
     */
    private record Viewport(float scale, float left, float top) {
    }
}

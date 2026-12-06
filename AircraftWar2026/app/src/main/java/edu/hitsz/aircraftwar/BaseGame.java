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

final class BaseGame extends SurfaceView implements SurfaceHolder.Callback, Runnable {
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

    @Override
    public void surfaceCreated(SurfaceHolder holder) {
        isSurfaceReady = true;
        startLoopIfReady();
    }

    @Override
    public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) {
        float scale = Math.min(
                (float) width / FIELD_WIDTH, (float) height / FIELD_HEIGHT);
        // 取宽、高中较小的比例让场地完整放下，再把剩余空间平分，让场地居中。
        viewport = new Viewport(scale,
                (width - FIELD_WIDTH * scale) / 2f,
                (height - FIELD_HEIGHT * scale) / 2f);
    }

    @Override
    public void surfaceDestroyed(SurfaceHolder holder) {
        isSurfaceReady = false;
        // Wait until the drawing thread releases the Canvas before Android destroys the surface.
        stopLoop();
    }

    private void startLoopIfReady() {
        // 页面进入前台和绘图区创建都可能调用这里，等两边都准备好后只启动一次。
        if (!isScreenActive || !isSurfaceReady || gameThread != null) {
            return;
        }
        isRunning = true;
        gameThread = new Thread(this, "AircraftWar-Game");
        gameThread.start();
    }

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

    @Override
    public boolean performClick() {
        super.performClick();
        return true;
    }

    record FrameEvents(EnumSet<GameEvent> events, int score) {
    }

    private record TouchPosition(int x, int y) {
    }

    private record Viewport(float scale, float left, float top) {
    }
}

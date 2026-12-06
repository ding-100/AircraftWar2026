# 实验二 · 从桌面迁移到 Android

## 任务概述

把桌面版飞机大战的素材和游戏规则迁移到 Java 编写的 Android 项目 `AircraftWar2026`。实验二结束时，应用能在 Android 11（API 30）及以上设备运行，玩家可以拖动英雄机，画面会滚动，命中敌机会计分。

课程要求按四步迁移。表格记录的是各步提交当时可看到的效果。打开当前 `main` 会先看到实验三加入的主菜单，选「简单」即可进入同一套游戏循环。

| 阶段 | 当时的效果 | 提交 |
| --- | --- | --- |
| 创建工程 | 启动后显示应用名 | `632c6ed` |
| 迁移资源 | 显示背景和英雄机的静态预览 | `0086769` |
| 接入绘制循环 | 背景开始滚动 | `5cc5861` |
| 接入输入和规则 | 能拖动、射击、碰撞和计分 | `56d557d` |

## 验收开场

> 我先把桌面版代码按职责分开。飞机移动、碰撞、射击策略和计分仍然用 Java 实现。Android 端用 Activity 启动界面，用 `SurfaceView` 提供画布，用触摸事件获取目标位置。游戏线程每步读取目标，更新这一局的数据，再把最新状态画出来。迁移分四次提交，所以每一步都能独立运行和定位问题。

### 为什么按这四步开发

| 先解决的问题 | 这样分步的原因 | 当时怎么判断成功 |
| --- | --- | --- |
| 应用能否启动 | 先确定 Gradle、SDK、清单和布局能正常工作 | 可以编译、安装并从桌面打开应用 |
| 图片能否装进 APK | 用静态预览单独检查资源命名、解码和位置 | 无需游戏循环就能看到背景和英雄机 |
| 画面能否持续更新 | 用滚动背景检查线程、画布提交和循环节奏 | 连续几帧的背景位置发生变化 |
| 玩家能否完成一局基本操作 | 在已稳定的输入和绘图入口接入 Java 规则 | 拖动、生成敌机、射击、边界和计分都能单独演示 |

| 桌面端做法 | Android 端落点 | 迁移时保留的逻辑 |
| --- | --- | --- |
| `JFrame`、`JPanel` 和 `paint(Graphics)` | `MainActivity`、`GameActivity` 和 `BaseGame`，逐帧绘制委托给 `GameRenderer` | 游戏对象及其绘制顺序 |
| `ImageIO.read()` 按路径读图 | `GameImages` 用 `R.drawable` 和 `BitmapFactory` 读应用资源 | 图像与机型的对应关系 |
| `HeroController` 接收鼠标拖动 | `BaseGame.onTouchEvent()` 接收触摸，先换算坐标 | 英雄机由目标点控制，移动时受边界约束 |
| 桌面游戏循环推进规则 | `GameSession.update()` 按步更新 | 生成、移动、判定、计分和清理的先后顺序 |

## 关键概念

- **Activity 和生命周期**。Activity 是 Android 管理的一个界面。系统创建界面时调用 `onCreate()`，进入可交互状态时调用 `onResume()`，失去该状态时调用 `onPause()`。这些由系统在合适时机调用的方法叫回调。
- **资源 ID**。布局、图片、文字放在 `res/` 下。构建时生成 `R` 类，Java 通过 `R.drawable.hero` 等整数编号找到资源。图片置于 `drawable-nodpi`，Android 会保留素材像素尺寸，由游戏统一控制缩放。
- **SurfaceView 和 Canvas**。SurfaceView 提供独立的绘制区域，Canvas 是绘制一帧时拿到的画布。游戏子线程可以在这块画布上持续绘制，主线程负责处理触摸和页面操作。
- **逻辑坐标**。游戏规则使用固定的 512 × 768 场地。敌机速度、子弹位置和碰撞区域都基于这套坐标。绘制时再换算到设备的实际像素。

## 实现概览

手指拖动时，Android 把触摸事件交给 `BaseGame`。它把触摸点换算成逻辑坐标并保存。游戏子线程在下一步读取坐标，调用 `GameSession` 移动英雄机、生成敌机和处理碰撞，再交给 `GameRenderer` 画出当前状态。

| 老师让我定位…… | 打开这个文件 |
| --- | --- |
| 页面怎样放进游戏控件、退出怎样暂停 | [GameActivity.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/GameActivity.java) 的 `startRound()`、`onResume()`、`onPause()` |
| 线程在哪里启动、一帧在哪提交 | [BaseGame.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/BaseGame.java) 的 `startLoopIfReady()`、`run()`、`drawFrame()` |
| 游戏状态在哪里变化 | [GameSession.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/game/GameSession.java) 的 `update()` |
| 图从哪来、在哪画分数 | [GameImages.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/GameImages.java) 的 `drawableId()` 和 [GameRenderer.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/GameRenderer.java) 的 `drawHud()` |
| 命中边缘怎样算、扣多少血 | [AbstractFlyingObject.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/game/AbstractFlyingObject.java) 的 `crash()` 和 [AbstractAircraft.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/game/aircraft/AbstractAircraft.java) 的 `decreaseHp()` |

先读下面对应的片段，再打开链接查看完整文件。代码块节选自当前源码，用到的字段和其他方法可在同一个链接中找到。

## 关键代码

### 1. 页面如何显示布局

点击桌面图标后，Android 根据清单里的 `MAIN` 和 `LAUNCHER` 找到 `MainActivity` 并创建它。`android:exported="true"` 允许外部的系统启动器打开它。当前版本从菜单内部进入的 `GameActivity` 声明为 `exported="false"`。游戏页在 `startRound()` 中创建 `BaseGame` 并把它加入 `gameContainer`，每次开始新局都会创建一份新的 `GameSession`。 [AndroidManifest.xml](../../AircraftWar2026/app/src/main/AndroidManifest.xml) · [GameActivity.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/GameActivity.java)

`MainActivity` 的 `onCreate()` 中有下面三行。当前布局会在实验三接入难度按钮，页面创建方式从实验二第一步沿用至今。 [MainActivity.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/MainActivity.java)

```java
super.onCreate(savedInstanceState);
setContentView(R.layout.activity_main);
ScreenInsets.applyTo(findViewById(R.id.menu_root));
```

1. `MainActivity extends Activity` 表示它继承了 Activity 的行为。它可以重写 `onCreate()`，也可以通过 `super.onCreate(...)` 先运行父类的初始化。方法上的 `@Override` 会让编译器检查它是否真的在重写一个父类方法。
2. `setContentView()` 接收布局资源 ID，Android 根据 XML 创建控件。这里的 `R.layout.activity_main` 对应 `res/layout/activity_main.xml`。
3. `findViewById()` 在刚创建的界面里找已存在的控件。`ScreenInsets` 给页面留出状态栏和导航栏需要的空间。因此这行需要放在加载布局之后。

验收时可以用三个文件回答工程结构问题。`settings.gradle.kts` 决定工程名和包含哪些模块。`app/build.gradle.kts` 配置应用的构建参数，`compileSdk = 36` 指编译时可用的 Android API，`minSdk = 30` 指最低可安装版本，`targetSdk = 36` 表示应用面向的系统行为版本。Java 17 在 `compileOptions` 中设置。清单负责声明 Android 组件及其入口。 [settings.gradle.kts](../../AircraftWar2026/settings.gradle.kts) · [app/build.gradle.kts](../../AircraftWar2026/app/build.gradle.kts) · [AndroidManifest.xml](../../AircraftWar2026/app/src/main/AndroidManifest.xml)

### 2. 图片如何从资源变成能绘制的对象

打开一局游戏时，`GameRenderer` 会创建 `GameImages`。下面是 `GameImages` 的构造方法，负责准备本局使用的图像。 [GameImages.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/GameImages.java)

```java
GameImages(Resources resources, Difficulty difficulty) {
    int backgroundId = switch (difficulty) {
        case EASY -> R.drawable.background_easy;
        case NORMAL -> R.drawable.background_normal;
        case HARD -> R.drawable.background_hard;
    };
    background = BitmapFactory.decodeResource(resources, backgroundId);
    explosion = BitmapFactory.decodeResource(resources, R.drawable.fx_explosion);
    for (Sprite sprite : Sprite.values()) {
        sprites.put(sprite, BitmapFactory.decodeResource(resources, drawableId(sprite)));
    }
    // …省略实验六的敌机冰冻和减速贴图加载。
}
```

- 构造方法与类同名，调用 `new GameImages(...)` 时执行。`resources` 让代码访问应用资源，`difficulty` 用来选择背景。
- 这里的 `switch` 是表达式。比如难度为 `NORMAL`，这一组分支最后产生 `R.drawable.background_normal` 这个值，赋给 `backgroundId`。
- `R.drawable.hero` 是构建生成的整数资源 ID。`BitmapFactory.decodeResource()` 用这个 ID 从应用资源中读取图片，解码成内存中的 `Bitmap`。`drawable-nodpi` 避免资源系统按屏幕密度自动缩放，场景统一用自己的比例画图。资源命名用小写字母、数字和下划线，例如 `bullet_hero.png`。
- `Sprite` 是枚举，每个常量表示一种模型或图像类型。增强 `for` 循环逐个访问 `Sprite.values()`。`sprites` 的类型是 `EnumMap<Sprite, Bitmap>`，表示用枚举常量当键、用图片对象当值。这里在创建 `GameImages` 时解码一次，之后每帧直接查图。 [Sprite.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/game/Sprite.java)

### 3. `BaseGame` 里的方法分别是谁调用的

**先想一个动作。你用手指把飞机往右拖。** Android 收到手指移动的消息，就调用 `onTouchEvent()`。这个方法把目标位置记在 `target` 里，然后返回。游戏线程下一轮读到这个位置，再把飞机挪过去、画出来。这两步分别发生在两个线程里。 [BaseGame.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/BaseGame.java)

下面是 `run()` 中处理这一轮游戏的代码。

```java
TouchPosition currentTarget = target;
if (currentTarget != null && !session.isGameOver()) {
    session.moveHero(currentTarget.x(), currentTarget.y());
}
EnumSet<GameEvent> events = session.update();
drawFrame();
```

第一行拿到手指留下的位置。有可用位置而且游戏还没结束，就移动飞机。接着更新敌机、子弹和分数，最后画出这一帧。你会在 `run()` 里看到的是**读 `target`**，而写入它的 `onTouchEvent()` 是 Android 在你碰屏幕时调用的。Android 遇到这些事件就来调用我们写好的方法，这类方法叫**回调**。

| 发生了什么 | 谁调用了哪个方法 | 它做什么 |
| --- | --- | --- |
| 打开一局游戏 | `GameActivity` 执行 `new BaseGame(...)` | 准备这一局的游戏数据和画图对象，并通过 `getHolder().addCallback(this)` 请 Android 通知绘图区的变化。 |
| 游戏页面进入或离开前台 | `GameActivity` 调用 `setScreenActive()` | 告诉游戏线程现在可以继续，或先暂停。 |
| 绘图区准备好了 | Android 调用 `surfaceCreated()` | 记下绘图区已就绪，再尝试启动游戏线程。 |
| 绘图区大小变化 | Android 调用 `surfaceChanged()` | 重新计算场地画多大、放在什么位置。 |
| 玩家按下、移动或松开手指 | Android 调用 `onTouchEvent()` | 记录目标位置。抬起时，这个方法还会调用 `performClick()` 处理控件的点击。 |
| 游戏线程启动 | `gameThread.start()` 启动线程，Java 安排它执行 `run()` | 每一轮先用 `awaitActiveScreen()` 检查是否可以继续，再更新并用 `drawFrame()` 画图。 |
| 绘图区要被销毁 | Android 调用 `surfaceDestroyed()`，它再调用 `stopLoop()` | 通知游戏线程退出，等它归还画布。 |

这张表可以用来找调用入口。老师指着 `surfaceChanged()` 问它在哪里被调用时，可以答「我是通过 `addCallback(this)` 注册的，绘图区大小改变时 Android 会调用它」。指着 `onTouchEvent()` 问它怎么影响画面时，可以沿「写入 `target` → `run()` 读出位置 → 移动 → 重画」走一遍。 [BaseGame.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/BaseGame.java) · [GameActivity.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/GameActivity.java)

#### 什么时候可以启动游戏线程

`BaseGame extends SurfaceView implements SurfaceHolder.Callback, Runnable` 中，`extends` 表示继承绘图控件，`implements` 表示遵守接口的方法约定。Android 会在绘制区域就绪时调用 `surfaceCreated()`，而 Java 会在线程启动后调用 `Runnable` 约定的 `run()`。两个入口会在不同的时机发生，所以启动线程前要先检查状态。 [BaseGame.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/BaseGame.java)

```java
private void startLoopIfReady() {
    if (!isScreenActive || !isSurfaceReady || gameThread != null) {
        return;
    }
    isRunning = true;
    gameThread = new Thread(this, "AircraftWar-Game");
    gameThread.start();
}
```

- `!` 表示取反，`||` 表示「任一条件满足」。页面还不可交互、画布还没准备好、已经有线程这三个条件中，只要有一个成立，`return` 就提前结束方法。
- `this` 是当前 `BaseGame` 对象。由于它实现了 `Runnable`，可以把它传给 `Thread`。调用 `start()` 后，新线程才会执行它的 `run()`。
- `surfaceCreated()` 和 `setScreenActive(true)` 都会尝试启动。假如页面先进入前台，第一次检查会发现 Surface 还没就绪，随后由 `surfaceCreated()` 完成启动。若 Surface 先就绪，则等 `setScreenActive(true)`。`gameThread != null` 拦住重复启动。

Activity 是否在前台和 Surface 是否可绘制属于两套生命周期。`onPause()` 通过 `setScreenActive(false)` 更新页面状态，下一轮循环进入下面的等待判断。 [GameActivity.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/GameActivity.java) · [BaseGame.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/BaseGame.java)

```java
private boolean awaitActiveScreen() {
    synchronized (screenStateLock) {
        while (isRunning && !isScreenActive) {
            try {
                screenStateLock.wait();
            } catch (InterruptedException exception) {
                return false;
            }
        }
        return isRunning;
    }
}
```

- `synchronized` 让两个线程在同一把锁下读写 `isScreenActive`。`wait()` 会暂停游戏线程并释放这把锁，所以主线程可以进来恢复页面状态，调用 `notifyAll()`。被唤醒后先重新检查条件，因此用 `while` 包住等待。
- 如果系统同时销毁了 Surface，`surfaceDestroyed()` 会调用 `stopLoop()`。它先把 `isRunning` 设为 `false` 并 `interrupt()`，让睡眠或等待中的线程能醒来退出，再用 `join()` 等它完成收尾。旧线程退出后才清空 `gameThread`，为下一次 Surface 创建留出启动机会。
- 按 Home 后回到同一个 Activity 实例，已有 `GameSession` 可以继续用。系统销毁页面后重新创建时，进行中的整局状态没有被保存。验收可以用「再玩一局」说明新局为什么会重新得到 100 点生命。

### 4. 一帧是怎样画到屏幕上的

下面是 `BaseGame.drawFrame()`。画布的占用时间只覆盖这一帧的绘制。 [BaseGame.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/BaseGame.java)

```java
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
```

1. `getHolder()` 取得管理绘制区域的对象。`lockCanvas()` 临时借到画布。如果当前拿不到画布，`canvas == null` 就跳过这帧。
2. `translate()` 把画布原点移到场地左上角，`scale()` 把逻辑尺寸转换成屏幕尺寸，`clipRect()` 只保留游戏区域内的绘制。随后 `renderer.draw()` 读取本局状态，依次绘制背景、飞行物和 HUD（屏幕上的生命、分数等信息）。
3. `finally` 是 Java 的收尾代码块。即使画图途中抛出异常，也会尝试归还画布。可以从缓冲区解释这个过程。游戏线程在本帧的绘制缓冲区中把背景和飞机画完，再通过 `unlockCanvasAndPost()` 把完整画面提交给系统。缓冲区由 Android 管理。 [GameRenderer.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/GameRenderer.java)

`GameSession.update()` 每步将 `backgroundOffset` 加一，并用 `% FIELD_HEIGHT` 把偏移限制在 `0` 到 `767`。`%` 返回余数，因此 `768 % 768` 等于 `0`。`GameRenderer.draw()` 把同一张高 768 的背景画在两个位置。 [GameSession.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/game/GameSession.java) · [GameRenderer.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/GameRenderer.java)

```java
int offset = session.getBackgroundOffset();
canvas.drawBitmap(images.background, 0, offset, bitmapPaint);
canvas.drawBitmap(images.background, 0, offset - FIELD_HEIGHT, bitmapPaint);
```

假如 `offset = 30`，第一张图从 `y = 30` 开始，第二张图从 `y = -738` 画到 `y = 30`，正好补齐上方空出的一段。场地裁剪会遮住边界以外的部分。当偏移从 `767` 回到 `0`，两份相同的背景完成一个循环。绘画也有叠放顺序，分数和生命最后绘制，所以显示在游戏画面上方。

飞机的 `(x, y)` 是它的**中心点**。以英雄机为例，逻辑尺寸为 `100 × 83`，`GameRenderer.drawBitmap()` 会从中心向四周各取半宽、半高，得到目标矩形。这个矩形决定图片怎么画，`Sprite` 的逻辑尺寸也供碰撞计算使用。 [GameRenderer.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/GameRenderer.java) · [Sprite.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/game/Sprite.java)

### 5. 手指位置为什么要换算

`BaseGame.surfaceChanged()` 收到的是 Surface 的宽高。它用 `Math.min()` 取两轴缩放比例中的较小值，保证整块场地都能放进 Surface。随后用剩余的宽高各除以二算出偏移，让场地居中。比例和两个偏移打包成同一个 `Viewport`。 [BaseGame.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/BaseGame.java)

`MotionEvent` 保存 Android 发来的触摸信息，例如按下、移动或抬起。这里的 `event.getX()` 和 `event.getY()` 返回相对 `BaseGame` 左上角的像素坐标。`onTouchEvent()` 再逆向应用绘制用的平移和缩放。 [BaseGame.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/BaseGame.java)

```java
Viewport current = viewport;
if (current.scale() > 0) {
    target = new TouchPosition(
            Math.round((event.getX() - current.left()) / current.scale()),
            Math.round((event.getY() - current.top()) / current.scale()));
}
```

- 假设绘制区域为 1080 × 1920 像素。512 × 768 的场地等比放大后为 1080 × 1620，上下各留约 150 像素。触摸点 `(540, 960)` 先减去场地偏移 `(0, 150)`，再除以约 2.109 的缩放比例，就得到逻辑坐标 `(256, 384)`。`Math.round()` 把结果四舍五入成整数。反过来，绘制 `(256, 384)` 时先乘比例再加偏移，回到原来的像素位置。
- `onTouchEvent()` 返回 `true`，表示这个控件接收这组触摸事件。手指抬起时调用 `performClick()`，让控件保留 Android 的标准点击语义。抬起后目标坐标仍保存，下一步继续使用最后的位置。
- `TouchPosition` 是 Java 的 `record`，用一份不可变的值同时保存横纵坐标，Java 会生成 `x()` 和 `y()` 读取方法。`target` 上的 `volatile` 保证游戏线程之后能读到主线程发布的新对象。`run()` 每步只读一次，把它放进局部变量 `currentTarget`，这样横纵坐标来自同一次触摸。主线程发布目标，飞机位置由游戏线程修改。
- `HeroAircraft.moveTo()` 用半个机身的宽、高限制中心的位置。英雄机宽 `100`，左边界要求中心至少为 `x = 50`。如果触摸换算得到 `x = 20`，`Math.min()` 先把目标限制在右边界内，`Math.max()` 再把它抬到 `50`。贴着边移动时，仍会保留半个机身的绘制空间。 [HeroAircraft.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/game/aircraft/HeroAircraft.java)

### 6. 一步游戏怎样推进，子弹何时发射

`BaseGame.run()` 每步先读取触摸目标，然后 `session.update()`，再 `drawFrame()`。这一轮处理和绘制耗时如果是 12 毫秒，目标步长 40 毫秒减去 12 后，线程会再休息约 28 毫秒。若一轮花了 55 毫秒，算出的 `delay` 小于 0，直接进入下一轮。理想情况下约每秒 25 步，忙时实际频率会降低。位置按每一步的速度值推进，代码没有按实际经过的毫秒数补跑。 [BaseGame.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/BaseGame.java)

更新顺序决定了肉眼所见的结果。下面截取 `GameSession.update()` 中连续的一段。 [GameSession.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/game/GameSession.java)

```java
spawnEnemies(level);
shoot(level);
hero.forward();
enemies.forEach(AbstractFlyingObject::forward);
heroBullets.forEach(AbstractFlyingObject::forward);
enemyBullets.forEach(AbstractFlyingObject::forward);
supplies.forEach(AbstractFlyingObject::forward);
resolveEnemyBullets(events);
resolveHeroBullets(events);
resolveEnemyCollisions();
```

1. `spawnEnemies()` 到达步数间隔后尝试生成敌机，`RandomEnemySpawner` 决定具体类型和位置。简单难度的间隔为 50 步，约 2 秒试生成一次，场上非首领敌机的数量上限是 3。这里的计数包含精英机型。 [Difficulty.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/game/Difficulty.java) · [RandomEnemySpawner.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/game/RandomEnemySpawner.java)
2. `shoot()` 每步检查射击计数。简单难度下，`++heroShotCounter` 先加 1，再与 20 比较，约每 `20 × 40` 毫秒自动发射一次。`hero.shoot()` 委托给飞机当前的射击策略。起步用 `DirectShoot`，拾取火力道具后可以换策略。 [AbstractAircraft.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/game/aircraft/AbstractAircraft.java) · [DirectShoot.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/game/shoot/DirectShoot.java)
3. `enemies.forEach(AbstractFlyingObject::forward)` 的 `::` 是方法引用。可以读成「对列表里的每架敌机调用它自己的 `forward()`」。飞机与子弹都继承了飞行物的位置和速度，敌机和子弹可以通过 `@Override` 加上各自的边界规则。
4. 子弹会先移动再参与碰撞，新发射的子弹也会在当步移动。随后按顺序检查敌弹、英雄弹和机身。游戏结束时跳过道具拾取，最后统一清理失效对象。画面读取的是这些处理完成后的状态。

沿用上节结束的坐标 `(256, 384)`，如果这一帧恰好轮到发射，英雄机的方向固定为 `-1`，因为画布越往下 `y` 越大。`DirectShoot` 在这个例子里只创建一颗弹，初始点是 `(256, 382)`，纵向速度为 `-5`。紧接着对子弹调用 `forward()`，所以这一帧画出来时它已经在 `(256, 377)`。发射和绘制分别由规则与渲染负责。 [HeroAircraft.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/game/aircraft/HeroAircraft.java) · [DirectShoot.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/game/shoot/DirectShoot.java)

### 7. 怎样判定命中，扣血和计分有什么顺序

`AbstractFlyingObject.crash()` 用两个矩形在横纵两轴上的重叠判断碰撞。这个方法接收另一个飞行物对象 `other`，返回 `true` 或 `false`。 [AbstractFlyingObject.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/game/AbstractFlyingObject.java)

```java
public boolean crash(AbstractFlyingObject other) {
    // Aircraft use the inner half of their sprite height, as on desktop.
    int ownHeight = this instanceof AbstractAircraft ? sprite.height / 2 : sprite.height;
    int otherHeight = other instanceof AbstractAircraft
            ? other.sprite.height / 2 : other.sprite.height;
    return Math.abs(other.locationX - locationX) < (other.sprite.width + sprite.width) / 2
            && Math.abs(other.locationY - locationY) < (otherHeight + ownHeight) / 2;
}
```

- `instanceof AbstractAircraft` 判断对象是否属于飞机这一类。`条件 ? A : B` 为真时取 `A`，否则取 `B`。飞机沿用桌面版较宽松的碰撞区域，计算竖直方向时只取机身贴图中央一半的高度，子弹使用完整高度。
- `Math.abs()` 得到两个中心的距离。横向距离必须小于两者半宽之和，纵向距离也必须小于两者碰撞半高之和。两项同时成立才返回 `true`，恰好贴着边时由于使用 `<` 不会命中。
- 例如普通敌机中心是 `(100, 100)`，机身高 50，碰撞用高 25。一颗英雄弹高 25，纵向阈值就是 `(25 + 25) / 2 = 25`。当子弹在 `(100, 124)` 时纵向相差 24，命中。当它在 `(100, 125)` 时相差 25，刚好不命中。该边界在 `collisionUsesTheAircraftInnerHeight()` 中有测试。 [GameSessionTest.java](../../AircraftWar2026/app/src/test/java/edu/hitsz/aircraftwar/game/GameSessionTest.java)

以下是 `GameSession` 处理英雄机子弹命中敌机的完整方法。 [GameSession.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/game/GameSession.java)

```java
private void resolveHeroBullets(EnumSet<GameEvent> events) {
    for (BaseBullet bullet : heroBullets) {
        if (bullet.notValid()) {
            continue;
        }
        for (AbstractEnemy enemy : enemies) {
            if (!enemy.notValid() && enemy.crash(bullet)) {
                bullet.vanish();
                enemy.decreaseHp(bullet.getPower());
                events.add(GameEvent.BULLET_HIT);
                if (enemy.notValid()) {
                    emitEffect(CombatEffect.Kind.EXPLOSION, enemy);
                    score += enemy.getPoints();
                    dropSupplies(enemy);
                } else {
                    emitEffect(CombatEffect.Kind.HIT, bullet);
                }
                break;
            }
        }
    }
}
```

1. 外层循环逐颗检查英雄机子弹。`continue` 表示跳到下一颗。如果子弹还有效，内层循环才检查它与每架敌机是否碰撞。`&&` 两侧条件都成立，才算一次有效命中。
2. 命中时先标记这颗子弹失效，再给敌机扣血。简单难度的普通敌机初始生命是 30，英雄机普通子弹的伤害是 50。扣到 0 后敌机会失效，此时 `score += enemy.getPoints()` 会加上普通敌机的 10 分。其他敌机的击落分是 20 分，道具掉落由敌机类型决定。当前版本的 `emitEffect()` 同时为实验六的渲染器记录命中或爆炸位置。
3. `break` 只退出内层循环，所以同一颗子弹到此为止，外层还会检查其他子弹。循环内先做标记，等碰撞检查结束后再移除失效对象，避免在遍历同一列表时改变它的内容。机身碰撞另有检查，所以屏幕上没有英雄机子弹时，相撞仍会结算。`events` 记录「命中」等事件，实验三会用它播放音效。

老师可能会拿这个方法追问两个 Java 细节。`vanish()` 只把对象的 `isValid` 设为 `false`，所以同一帧后面的碰撞检查还能通过 `notValid()` 跳过该对象。`getPoints()` 则根据实际对象的类型执行，虽然变量 `enemy` 声明为 `AbstractEnemy`，遇到 `MobEnemy` 时仍会调用它重写的方法并返回 10，这叫多态。若两颗弹同一帧经过一架 30 血的普通敌机，第一颗扣血后它马上失效，第二颗会跳过它，这架敌机只计一次分。下一次绘制时 `drawHud()` 读取更新后的 `session.getScore()`，因此例如原来 40 分会变成 50 分。 [AbstractFlyingObject.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/game/AbstractFlyingObject.java) · [MobEnemy.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/game/aircraft/MobEnemy.java) · [GameRenderer.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/GameRenderer.java)

子弹的中心到达任一场地边界时会设为失效。敌机中心到达底边时也会设为失效，横向触边的敌机则会调整位置并反向。`removeInactiveObjects()` 随后通过 `removeIf(AbstractFlyingObject::notValid)` 从列表移除失效对象。敌机自然离场只走清理，分数在击毁分支才增加。 [BaseBullet.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/game/bullet/BaseBullet.java) · [AbstractEnemy.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/game/aircraft/AbstractEnemy.java)

## 老师可能怎么追问

先试着口述，再打开方法指给老师看。遇到「为什么」时，按「目前做法 → 原因 → 改了会怎样」回答。

| 追问 | 回答时抓住的细节 |
| --- | --- |
| 为什么不用普通 `View.onDraw()` 直接把游戏画完？ | 普通 View 的 `onDraw()` 在主线程调用。这里用 `SurfaceView` 向游戏子线程提供可提交的画布，持续推进和绘制时，主线程仍可处理触摸和页面操作。用 `lockCanvas()` 与 `unlockCanvasAndPost()` 指出一帧从哪里开始和结束。 |
| 直接调用 `run()` 能否启动游戏线程？ | `run()` 是普通方法调用，会在调用者所在线程执行。这里必须调用 `gameThread.start()`，由 Java 在新线程执行 `run()`。若在页面回调里直接调用 `run()`，循环会占用主线程。 |
| 如果画得出来但拖动位置错了，先看哪里？ | 看 `surfaceChanged()` 和 `onTouchEvent()` 是否使用同一组比例和偏移。忘记减去 `top` 会出现与留边大小相关的固定纵向偏差，误用小数换算前的整数除法则会得到错误的缩放比例。可以记住 `(540, 960)` 的算例，当场代入检查。 |
| `volatile` 能保护敌机列表吗？ | 它在本实验中用于发布目标对象和视口，保证其他线程能读到新的引用。列表的安全来自分工，游戏线程负责增删并在同一线程绘制。为了验证这一点，沿 `onTouchEvent()` 和 `run()` 找到各自的写入位置。 |
| 如果资源换成高清图，飞机的命中区域会跟着变大吗？ | 只换 PNG 时，实际绘制尺寸和碰撞尺寸仍来自 `Sprite` 的逻辑宽高。举例说明英雄弹的 PNG 可以更清晰，而碰撞计算仍用 `10 × 25`。 |
| 为什么游戏结束只通知一次？ | `GameSession.update()` 开头在生命为 0 时提前返回。`GAME_OVER` 是在生命从大于 0 变为 0 的那一步产生的。当前版本允许渲染器继续画完短特效，后续游戏步依然会在开头退出。 |
| 这些游戏规则怎么在电脑上验证？ | `GameSession` 的规则类直接依赖 Java 的列表和随机数。测试构造时能传入一个可预测的 `Random`，让敌机在固定位置生成。这样能在电脑上重复验证命中、出界和加分，不必依赖手指恰好拖到某一处。 |

## 运行与验证

1. 在纯英文路径下用 Android Studio 打开 `AircraftWar2026`，安装 API 36 SDK，选择 API 30 或以上的模拟器或真机，运行 `app`。Java 语言级别为 17，`minSdk = 30` 决定最低安装版本。 [app/build.gradle.kts](../../AircraftWar2026/app/build.gradle.kts)
2. 进入简单关卡。左右拖到场地边缘，观察机身是否完整留在画面内。对准一架普通敌机，观察命中后消失、分数加 10。按 Home 再回到同一局，观察动画和进度是否恢复。
3. 在项目目录运行 `./gradlew :app:assembleDebug :app:testDebugUnitTest`。JUnit 依赖用于电脑上的规则测试。用 `git log --oneline --grep='task-02'` 可以回看各阶段历史。

### 现场可以打开哪些测试

下面的方法都在 `GameSessionTest` 中。按名称找到它们后，先看准备了什么状态，再看 `assertEquals()` 或 `assertTrue()` 要求什么结果。 [GameSessionTest.java](../../AircraftWar2026/app/src/test/java/edu/hitsz/aircraftwar/game/GameSessionTest.java)

| 测试方法 | 能说明的问题 |
| --- | --- |
| `heroStaysWithinThePlayfield()` | 给英雄机越界坐标，最终位置仍受半宽和半高限制。 |
| `oneBulletDestroysOneMobAndAddsTenPoints()` | 在固定生成条件下推进游戏，确认命中加 10 分，英雄机生命仍为 100。 |
| `collisionUsesTheAircraftInnerHeight()` | 比较相差 24 和 25 的两次判定，解释严格小于阈值。 |
| `enemyAndBulletOutsideOfThePlayfieldAreRemoved()` | 分别让敌机与子弹走出场地，测试断言它们被标记为失效。实际从列表移除发生在 `GameSession.removeInactiveObjects()`。 |
| `bodyCollisionEndsTheRoundWithoutAProjectile()` | 让英雄机直接与敌机相撞，确认生命归零、不因碰撞加分，并且结束事件只出现一次。 |

## 实现中遇到的问题

机身碰撞单测最初让英雄机一直待在敌机生成点附近，自动发射的子弹先击落了敌机。用例改为先在初始位置等敌机生成，再把英雄机移到同一条航线上，才真正验证到机身相撞。

线程暂停也有一笔值得讲的改动。早期 `setScreenActive(false)` 会直接调用 `stopLoop()`，进入后台时主线程也要 `join()` 等待游戏线程。提交 `5920fc4` 把普通的前后台切换改成 `wait()` 和 `notifyAll()`，只有 Surface 销毁时才等待线程退出，避免旧线程继续访问即将销毁的画布。 [BaseGame.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/BaseGame.java)

## AI 使用日志

| 环节 | 原本的思路 | AI 协助和实际采纳 |
| --- | --- | --- |
| 工程空壳 | 从 Empty Views Activity 起步 | 对照课程示例确认清单、启动 Activity 和布局的关系，保留 Java 与最低 API 30，采用系统自带的 View 控件。 |
| 图片加载 | 沿用桌面版的原始图片 | 将按文件路径读取改为按 Android 资源 ID 解码，用独立预览验证装包。 |
| 游戏线程 | 沿用桌面版定时刷新思路 | 通过 Surface 生命周期控制子线程，加入空画布判断和 `finally` 解锁，等待旧线程结束后再允许创建新线程。 |
| 交互与逻辑 | 继续使用桌面版坐标、射击策略和计分 | 统一换算逻辑坐标，用游戏步数计时，并补测边界、命中和机身碰撞。 |

## 小结

沿着「触摸输入 → 逻辑坐标 → 更新状态 → 绘制一帧」回看实验，就能分清哪些是桌面游戏可复用的规则，哪些要借助 Android 的画布和触摸 API 实现。

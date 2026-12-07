# 实验二 · 飞机大战怎么在手机上跑起来

## 先玩一遍，再读代码

在 Android Studio 运行 `app`。看到主菜单后选「简单」。先看背景往下滚，再拖动英雄机，最后让子弹打中一架普通敌机。你会看到敌机消失，分数增加 10。

这就是实验二要跑通的过程。我们把桌面版飞机大战搬到 Android 上，沿用了移动、射击、碰撞和计分的规则。手机上的页面、图片加载、绘图和触摸由 Android 提供。当前版本的难度菜单和结算窗口是实验三加的，击毁动画是实验六加的。

第一次读到一个方法，先找三个答案。**谁会调用它？它拿到了什么？运行完以后，画面上会发生什么？** 下面按你玩出第一笔 10 分的顺序走一遍。

## 1. 点「简单」后，谁把游戏打开？

### 1.1 点应用图标，Android 怎么找到主菜单？

在这个项目里，一个 `Activity` 管理一个页面。`MainActivity` 管主菜单，`GameActivity` 管游戏页面。清单 `AndroidManifest.xml` 登记了应用有哪些页面和从哪个页面启动。Android 找到标记了 `MAIN` 和 `LAUNCHER` 的 `MainActivity`，点应用图标时就创建这个页面，并调用它的 `onCreate()`。 [AndroidManifest.xml](../../AircraftWar2026/app/src/main/AndroidManifest.xml) · [MainActivity.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/MainActivity.java)

下面是 `MainActivity.onCreate()` 中准备界面的三行。 [MainActivity.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/MainActivity.java)

```java
super.onCreate(savedInstanceState);
setContentView(R.layout.activity_main);
ScreenInsets.applyTo(findViewById(R.id.menu_root));
```

1. `super.onCreate(...)` 先执行父类 `Activity` 的创建逻辑。`savedInstanceState` 是系统在重建页面时可能交还的旧状态，第一次打开时它通常是 `null`。
2. `R.layout.activity_main` 指向 `activity_main.xml` 这份布局。`setContentView()` 根据布局里的描述创建菜单上的文字、图片和按钮，把它们放到页面上。 [activity_main.xml](../../AircraftWar2026/app/src/main/res/layout/activity_main.xml)
3. `R.id.menu_root` 是这份布局里最外层控件的编号。`findViewById()` 按编号找到这个已创建的控件，`ScreenInsets.applyTo()` 再给系统状态栏和导航栏留出空间。把这句放在 `setContentView()` 后面，才能找到刚创建的控件。 [ScreenInsets.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/ScreenInsets.java)

### 1.2 点「简单」那一刻，哪行代码开始执行？

菜单创建时，`onCreate()` 会执行下面这行。它先找到 ID 为 `play_easy` 的按钮，再登记点击时要做的事。`play_easy` 这个名字来自布局 XML 中的按钮定义。 [MainActivity.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/MainActivity.java) · [activity_main.xml](../../AircraftWar2026/app/src/main/res/layout/activity_main.xml)

```java
findViewById(R.id.play_easy).setOnClickListener(view -> launch(Difficulty.EASY));
```

箭头 `->` 前面的 `view` 由 Android 在你点击时传入，指的就是被点到的控件。箭头后面的 `launch(Difficulty.EASY)` 到那时才执行。`Difficulty.EASY` 是提前定义好的「简单」难度。点「普通」和「困难」也会调用同一个 `launch()`，各自给它不同的难度。 [Difficulty.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/game/Difficulty.java)

### 1.3 游戏页怎么知道你选的是「简单」？

先假设你把音乐开关关了，再点「简单」。`MainActivity.launch()` 此时读到的难度是 `Difficulty.EASY`，声音设置是 `false`。它把这两个值交给 `GameActivity.createIntent()`，再用 `startActivity()` 请 Android 打开游戏页。 [MainActivity.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/MainActivity.java)

```java
startActivity(GameActivity.createIntent(this, difficulty, MusicSettings.isEnabled(this)));
```

`Intent` 是用来向 Android 发出页面跳转请求的对象，也可以带参数。下面是游戏页准备这份请求的几行。 [GameActivity.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/GameActivity.java)

```java
return new Intent(context, GameActivity.class)
        .putExtra(EXTRA_DIFFICULTY, difficulty.name())
        .putExtra(EXTRA_SOUND_ENABLED, isSoundEnabled);
```

`GameActivity.class` 指定要打开的页面。每个 `putExtra()` 都用一个名字保存一个值，方便下一页按同一个名字取回来。这个例子保存了字符串 `"EASY"` 和开关值 `false`。Android 创建 `GameActivity` 后，它在自己的 `onCreate()` 里通过 `getIntent()` 拿到请求，把 `"EASY"` 转回 `Difficulty.EASY`，也根据 `false` 跳过声音初始化。现在游戏页知道自己要运行哪种难度。 [GameActivity.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/GameActivity.java)

音乐开关会先恢复上次保存的值，再监听你之后的切换。本地榜点开直接显示，联机和云榜会先让你确认服务器地址。这些入口可以在熟悉简单难度的打开过程后再看。 [实验三的音乐开关讲解](task-03-interface-and-audio.md#4-musicsettingsjava) · [实验五的联机流程](task-05-network-battle.md#实现概览)

### 1.4 游戏页怎么把飞机大战放到屏幕上？

现在已经离开主菜单。Android 创建 `GameActivity` 后，会调用这个新页面自己的 `onCreate()`。下面几行先加载游戏页布局，找到放游戏的区域，再读取主菜单传来的难度。 [GameActivity.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/GameActivity.java)

```java
setContentView(R.layout.activity_game);
ScreenInsets.applyTo(findViewById(R.id.game_root));
gameContainer = findViewById(R.id.game_container);
difficulty = Difficulty.fromName(getIntent().getStringExtra(EXTRA_DIFFICULTY));
```

- `activity_game.xml` 定义了顶部的难度文字、返回按钮和下方预留给游戏的区域。`findViewById(R.id.game_container)` 找到这块区域，把它存入 `gameContainer`。 [activity_game.xml](../../AircraftWar2026/app/src/main/res/layout/activity_game.xml)
- 沿用刚才点「简单」的例子，`getIntent()` 拿到主菜单发来的请求，`getStringExtra(EXTRA_DIFFICULTY)` 取出字符串 `"EASY"`，`Difficulty.fromName()` 再把它转成代码里能用的 `Difficulty.EASY`。后面设置顶部标题、创建游戏控件时都用这一份 `difficulty`。 [Difficulty.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/game/Difficulty.java)
- 游戏页把返回按钮连到 `finish()`。按下后，Android 结束当前游戏页面，回到之前的主菜单。

`onCreate()` 做完准备后，会根据请求里的服务器地址选择开局方式。上面点的是单人「简单」，请求里没有服务器地址，新开的游戏也还没有最终分数，所以走 `startRound()`。联机入口会先走配对流程，详见[实验五](task-05-network-battle.md#实现概览)。 [GameActivity.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/GameActivity.java)

`startRound()` 会先把 `finalScore` 设为 `IN_PROGRESS`，意思是「这局还没有最终分数」。代码用 `-1` 表示这个状态，因此结算时的 `0` 分也能正确区分。每局还会创建一个新的 `roundId`，它像这局成绩的编号，保存成绩时会一起传给本地排行榜。接着，这三行把游戏控件放进页面。 [GameActivity.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/GameActivity.java)

```java
gameContainer.removeAllViews();
game = new BaseGame(this, difficulty, gameHandler);
gameContainer.addView(game);
```

- `gameContainer` 是页面上预留给游戏画面的一块区域。开始一局时先把区域里的旧内容清掉。
- `new BaseGame(...)` 创建一个游戏控件。这里的 `this` 指当前游戏页面，`difficulty` 是选中的难度，`gameHandler` 用来把游戏消息交回页面。
- `addView(game)` 把新控件放进页面。`BaseGame` 创建时还会准备 `GameSession` 和 `GameRenderer`。前者记住这一局的飞机、子弹、血量和分数，后者把这些数据画出来。 [BaseGame.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/BaseGame.java)

`BaseGame` 是 Android 的一种绘图控件，源码写作 `extends SurfaceView`。`SurfaceView` 能提供一块独立的绘图区，游戏线程就可以在这块区域画图。

### 1.5 画面已经放进去了，谁告诉游戏现在可以开始？

`startRound()` 最后会执行 `game.setScreenActive(isResumed)`。`isResumed` 记录游戏页现在能不能和玩家交互。同一次开局里，`GameActivity` 还没进入可交互状态时，可以先把 `BaseGame` 放进页面。等 Android 调用 `onResume()`，单人局还在进行时，页面再调用 `game.setScreenActive(true)`。绘图区也准备好后，`BaseGame` 才启动游戏线程。 [GameActivity.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/GameActivity.java) · [BaseGame.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/BaseGame.java)

按 Home 时，Android 调用 `GameActivity.onPause()`。它把 `isResumed` 改成 `false`，再叫 `BaseGame` 暂停。回到同一个游戏页，Android 会再调用 `onResume()`，继续同一局。可以把这两份工作分开记。**游戏页负责告诉 `BaseGame`「现在可以继续」或「先停一下」，`BaseGame` 负责让游戏线程执行或等待。** [GameActivity.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/GameActivity.java)

## 2. 屏幕上的飞机图片从哪儿来？

英雄机的图片文件叫 `hero.png`，放在 `res/drawable-nodpi`。构建应用时，Android 给它生成一个资源编号，Java 里写作 `R.drawable.hero`。游戏用这个编号找到图片，把它读成内存里的 `Bitmap`，之后就能反复用它画图。 [图片目录](../../AircraftWar2026/app/src/main/res/drawable-nodpi)

代码先把要用的图像种类列出来。这种提前列好选项的类型叫**枚举**。下面是 `Sprite` 开头的两行。 [Sprite.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/game/Sprite.java)

```java
HERO(100, 83),
MOB(75, 50),
```

`HERO(100, 83)` 表示英雄机在游戏里的宽是 `100`、高是 `83`。括号里的两个数字传给 `Sprite` 的构造方法，分别存进 `width`、`height`。例如 `Sprite.HERO.width` 取到的就是 `100`。

`GameImages` 创建时会执行下面的循环。 [GameImages.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/GameImages.java)

```java
for (Sprite sprite : Sprite.values()) {
    sprites.put(sprite, BitmapFactory.decodeResource(resources, drawableId(sprite)));
}
```

这里几个名字长得很像，可以拆开看：

| 写法 | 是什么 |
| --- | --- |
| `Sprite` | 枚举类型，规定了有哪些图像种类。 |
| `Sprite.values()` | Java 自动给枚举提供的方法，按声明顺序取出所有枚举值，返回一个 `Sprite[]` 数组。 |
| `sprite` | 这行 `for` 声明的临时变量。第一轮拿到 `Sprite.HERO`，第二轮拿到 `Sprite.MOB`。 |
| `sprites` | 按机型查图片的表。可以用 `Sprite.HERO` 找到英雄机图片。 |

第一轮，`drawableId(sprite)` 找到 `R.drawable.hero`，`decodeResource()` 读出图片，`put()` 把「英雄机 → 英雄机图片」放进表里。先准备好这张表，之后画图时直接拿现成的图片。

## 3. 为什么画两次背景，还有负坐标？

`Canvas` 就是画一帧游戏画面时用的画布。游戏场地宽 `512`、高 `768`。左上角是 `(0, 0)`，向右走 `x` 变大，向下走 `y` 变大。说「把图放在 `(0, 30)`」，就是把**图片的左上角**对准场地左边、离顶端 30 的地方，然后往右下方画出整张图。

`GameRenderer.draw()` 开头先画背景，之后才画飞机、子弹和分数。 [GameRenderer.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/GameRenderer.java)

```java
int offset = session.getBackgroundOffset();
canvas.drawBitmap(images.background, 0, offset, bitmapPaint);
canvas.drawBitmap(images.background, 0, offset - FIELD_HEIGHT, bitmapPaint);
```

`drawBitmap()` 的四个参数依次是要画的图片、图片左上角的横坐标、纵坐标和绘图设置。`offset` 是这次往下挪了多少。假如它是 `30`，第一张图从 `y = 30` 开始，顶部就空出 30。第二条用同一张图，从 `30 - 768 = -738` 开始画。它的开头在画面上方，底部 30 个单位正好露出来，补上第一张图留的空白。

先把真实的 768 简化成六行。假设图片从上到下是 `A B C D E F`，第一张向下挪两行，第二张就从 `y = -4` 开始：

```text
画面外   -4 到 -1    第二张图的 A B C D
画面内    0 到  1    第二张图的 E F
画面内    2 到  5    第一张图的 A B C D
画面外    6 到  7    第一张图的 E F
```

`GameSession.update()` 每轮把 `offset` 加 1。两张图同时往下挪一点，连起来看就是背景滚动。代码用 `% FIELD_HEIGHT` 取余数，所以加到 `768` 时，偏移回到 `0`，开始下一轮。 [GameSession.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/game/GameSession.java)

## 4. 手指按在这里，飞机为什么跟得上？

Android 会在你碰屏幕时调用 `BaseGame.onTouchEvent()`。`event` 里装着这一次的动作和位置。`getActionMasked()` 取出动作类型。按下是 `ACTION_DOWN`，滑动会收到多次 `ACTION_MOVE`，松手是 `ACTION_UP`。这三个动作都可以更新目标位置。方法最后返回 `true`，表示控件接收了这次触摸。 [BaseGame.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/BaseGame.java)

下面是算目标位置的几行。`event.getX()` 和 `event.getY()` 读到的是手指在控件里的像素坐标。游戏规则使用的是 `512 × 768` 的场地坐标，因此要先换算。

```java
Viewport current = viewport;
if (current.scale() > 0) {
    target = new TouchPosition(
            Math.round((event.getX() - current.left()) / current.scale()),
            Math.round((event.getY() - current.top()) / current.scale()));
}
```

`Viewport` 保存游戏场地缩放了多少，以及场地离控件左边、上边有多远。`surfaceChanged()` 分别算宽度和高度能放大几倍，取较小的比例，保证整块场地都放得下。例如，绘图区是 `1080 × 1920`，`512 × 768` 的场地等比放大到 `1080 × 1620`，上下各留 `150`。缩放比例约为 `2.109`。

手指点在控件里的 `(540, 960)`，就按下面的顺序算：

1. 减去场地左上角的偏移 `(0, 150)`，得到 `(540, 810)`。
2. 两个数都除以缩放比例，得到游戏里的 `(256, 384)`。`Math.round()` 把结果取到最近的整数。
3. `new TouchPosition(...)` 把这对坐标放进 `target`。下一轮游戏会读取它，再移动飞机。

飞机用**中心点**来记录位置。把手指贴到最左边时，`HeroAircraft.moveTo()` 会把英雄机的中心限制在 `x = 50` 或更靠右的位置。英雄机宽 100，中心左边需要留出半个机身。 [HeroAircraft.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/game/aircraft/HeroAircraft.java)

## 5. 为什么 BaseGame 的方法没全写在 run 里？

**Android 在你碰屏幕时调用 `onTouchEvent()`，它把目标位置写进 `target`。`run()` 每轮读这个位置，再移动飞机和画图。** 两边靠这份坐标接起来。

程序可以有两条同时工作的执行路线，叫**线程**。主线程处理页面和触摸，游戏线程持续更新和画图。想知道某个方法在哪条路线执行，沿着调用它的地方往回找。

| 什么时候 | 谁调用哪个方法 |
| --- | --- |
| 绘图区准备好、大小改变或被销毁 | Android 分别调用 `surfaceCreated()`、`surfaceChanged()`、`surfaceDestroyed()`。`BaseGame` 创建时通过 `getHolder().addCallback(this)` 登记了这几项通知。 |
| 游戏页面出现或离开 | `GameActivity` 调用 `setScreenActive()`，告诉游戏线程页面是否可以继续显示。 |
| 手指按下、滑动或抬起 | Android 调用 `onTouchEvent()`，让游戏控件记下手指位置。 |
| 游戏更新一轮 | `run()` 读取位置、更新游戏，再调用 `drawFrame()` 画出这一帧。 |

Android 在某件事发生时来调用我们写好的方法，这种方法叫**回调**。这就是为什么在 `run()` 里找不到调用 `onTouchEvent()` 的那一行。 [GameActivity.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/GameActivity.java) · [BaseGame.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/BaseGame.java)

### 游戏线程什么时候开始？

页面可用、绘图区就绪、也还没有线程时，`startLoopIfReady()` 才会执行下面两行。 [BaseGame.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/BaseGame.java)

```java
gameThread = new Thread(this, "AircraftWar-Game");
gameThread.start();
```

第一行创建线程对象。`this` 指当前的 `BaseGame`，它实现了 `Runnable`，也就是向 Java 提供一个可执行的 `run()`。后面的字符串是线程名。第二行才启动子线程，由 Java 安排它去执行 `run()`。

### 一轮游戏具体做了什么？

下面是 `run()` 中读手指位置、更新游戏和画图的连续几行。 [BaseGame.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/BaseGame.java)

```java
TouchPosition currentTarget = target;
if (currentTarget != null && !session.isGameOver()) {
    session.moveHero(currentTarget.x(), currentTarget.y());
}
EnumSet<GameEvent> events = session.update();
drawFrame();
```

还没有收到触摸时，`target` 是 `null`，表示还没有目标位置。`&&` 表示两边的条件都要成立，`!` 把条件反过来。这里的意思是，读到位置、游戏也没结束，才移动英雄机。`session.update()` 接着处理敌机、射击和碰撞，`drawFrame()` 把处理完成后的状态画出来。

`drawFrame()` 先用 `lockCanvas()` 拿画布。这次没拿到画布就跳过。拿到了，`finally` 里的 `unlockCanvasAndPost()` 会归还画布并提交这一帧，画图途中抛出异常时也会执行。一轮目标约 `40` 毫秒，画完如果还有剩余时间，线程会休息到接近这个间隔。

`target` 前面的 `volatile` 保证主线程写入的新位置能被游戏线程读到。`run()` 先把读到的对象存入 `currentTarget`，接下来从同一对坐标中取 `x` 和 `y`。如果老师追问 `count++`，它有「读、加一、写回」三步。两个线程可以都在对方写回前读到同一个旧值，所以每次读写可见，仍可能少加一次。

### 按 Home 后，游戏为什么会停？

按 Home 到切回游戏，先只跟踪一个值 `isScreenActive`。主线程负责把它改成 `false` 或 `true`，游戏线程每轮开始前读它，决定先等还是继续。

`screenStateLock` 是 `BaseGame` 创建的一个对象。Java 允许线程用这个对象做锁。两个方法都写 `synchronized (screenStateLock)`，所以这两段代码要**轮流拿同一把锁**。普通情况下，线程进入大括号前拿锁，离开时放锁。这里加锁是为了让「检查页面状态」和「决定要不要等」接得起来。 [BaseGame.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/BaseGame.java)

**主线程写状态。** 下面是 `setScreenActive()` 里从拿锁到放锁的几行。`isActive` 是游戏页传进来的新状态。只有切回游戏时才需要唤醒正在等的线程。 [BaseGame.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/BaseGame.java)

```java
synchronized (screenStateLock) {
    isScreenActive = isActive;
    if (isActive) {
        screenStateLock.notifyAll();
    }
}
```

**游戏线程读状态。** `run()` 每轮开始前都会调用 `awaitActiveScreen()`。`isRunning` 表示这条游戏线程是否还应该继续。线程还在运行、页面暂时不可用时，就进 `while` 等待。 [BaseGame.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/BaseGame.java)

```java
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
```

假设这次按 Home 后，绘图区还在，两条线程是这样交接的：

| 什么时候 | 谁在拿锁、做了什么 |
| --- | --- |
| 你按 Home | 主线程在 `onPause()` 里调用 `setScreenActive(false)`，拿锁，把状态改为 `false`，离开大括号时放锁。 |
| 游戏准备更新下一帧 | 游戏线程拿锁，发现页面暂时不可用，执行 `screenStateLock.wait()`。**这一步会放开这把锁，然后等待。** |
| 你切回游戏 | 主线程拿锁，把状态改为 `true`，再调用 `notifyAll()`。主线程一直拿着锁，直到离开大括号。 |
| 主线程放锁之后 | 被唤醒的游戏线程重新拿到锁，才能从 `wait()` 往下走。它回到 `while` 再检查一次，确认页面可用才继续下一帧。 |

如果你很快就切回来，游戏线程可能还在画上一帧，没走到 `wait()`。等它来检查时，状态已经是 `true`，它就直接继续。如果它已经拿锁检查到 `false`，主线程就得等到它调用 `wait()` 交出锁以后才能改状态和通知。这样可以避免游戏线程先看见 `false`、主线程紧接着发完通知、游戏线程最后才开始等。

`while` 每次都以重新拿锁后读到的状态为准。这里的 `wait()` 和游戏每帧末尾的 `Thread.sleep()` 用途不同，`wait()` 会暂时放开它等待的那把锁，`sleep()` 会保留已经拿到的锁。

如果 Android 还要销毁绘图区，`surfaceDestroyed()` 会找 `stopLoop()` 停止旧线程。`interrupt()` 让处于等待或休息中的线程醒来处理退出，`join()` 等它收尾。这样系统拆掉绘图区之前，旧线程已经归还画布。 [GameActivity.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/GameActivity.java) · [BaseGame.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/BaseGame.java)

## 6. 跟一颗子弹走完第一次加分

还是用上面那次触摸。飞机已经在 `(256, 384)`。简单难度下，默认火力每过 20 个游戏步发一颗子弹，正常节奏下约 `0.8` 秒。`DirectShoot` 从飞机上方两格发弹，所以子弹刚创建时在 `(256, 382)`。它当轮就会移动，向上走 5 格，画出来时在 `(256, 377)`。 [GameSession.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/game/GameSession.java) · [DirectShoot.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/game/shoot/DirectShoot.java)

假设这时同一列有架普通敌机，中心在 `(256, 330)`。敌机每步向下走 6 格，子弹每步向上走 5 格，两者越来越近。`AbstractFlyingObject.crash()` 把两个物体当成矩形，分别检查横向和纵向是否重叠。下面是它返回结果的两行。 [AbstractFlyingObject.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/game/AbstractFlyingObject.java)

```java
return Math.abs(other.locationX - locationX) < (other.sprite.width + sprite.width) / 2
        && Math.abs(other.locationY - locationY) < (otherHeight + ownHeight) / 2;
```

`other` 是拿来比较的另一个飞行物。`Math.abs()` 只取距离的大小。这里横坐标相同，只要比较纵向距离。普通敌机图像高 50，碰撞只用中央一半，也就是 25。子弹完整高度也是 25。两个矩形各取半高，加起来是 `(25 + 25) / 2 = 25`。所以两个中心的纵向距离要**小于 25**才算命中。 [Sprite.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/game/Sprite.java)

| 发弹以后 | 子弹的 `y` | 敌机的 `y` | 两个中心相差 |
| --- | ---: | ---: | --- |
| 当轮画出来 | 377 | 330 | 47，还没碰到 |
| 再过 1 步 | 372 | 336 | 36，还没碰到 |
| 再过 2 步 | 367 | 342 | 25，正好碰边 |
| 再过 3 步 | 362 | 348 | 14，命中 |

下面截取 `GameSession.resolveHeroBullets()` 中命中后的几行。 [GameSession.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/game/GameSession.java)

```java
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
```

1. `bullet.vanish()` 先把子弹标为失效，等这轮统一清理时再从列表移除。
2. 简单难度下普通敌机有 30 点生命，子弹伤害是 50。`decreaseHp()` 把生命最低扣到 0，并把敌机也标为失效。
3. `enemy.notValid()` 此时为真。普通敌机的 `getPoints()` 返回 10，所以 `score` 由 0 变成 10。随后画面读取新分数，敌机消失，原地播放爆炸。 [AbstractAircraft.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/game/aircraft/AbstractAircraft.java) · [MobEnemy.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/game/aircraft/MobEnemy.java) · [GameRenderer.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/GameRenderer.java)

一架敌机一旦被标为失效，同一轮后面的碰撞检查就会跳过它，所以两颗弹同时飞过也只计一次分。普通敌机自然飞到场地底部时也会被移除，计分只在英雄弹击毁敌机的分支里发生。 [AbstractEnemy.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/game/aircraft/AbstractEnemy.java)

## 7. 游戏结束了，谁弹出结算框？

接着看刚才那局。你已经拿到 10 分，之后英雄机血量变成 0。`GameSession` 会产生一个 `GAME_OVER` 事件，也就是一条「本局结束了」的通知。`BaseGame.run()` 把这一轮的事件和当前分数一起装进 `FrameEvents`，交给 `screenHandler`。 [GameSession.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/game/GameSession.java) · [BaseGame.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/BaseGame.java)

```java
FrameEvents frame = new FrameEvents(events, session.getScore());
screenHandler.obtainMessage(FRAME_EVENTS, frame).sendToTarget();
```

这里的 `screenHandler` 就是 `startRound()` 创建 `BaseGame` 时传进去的 `gameHandler`。看它在游戏页的定义。 [GameActivity.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/GameActivity.java)

```java
private final Handler gameHandler = new Handler(Looper.getMainLooper(), this::handleGameMessage);
```

`Looper.getMainLooper()` 指定在主线程处理消息。`this::handleGameMessage` 把当前游戏页的 `handleGameMessage()` 交给 `Handler`，让它收到消息时调用。这样游戏线程负责报告结束，游戏页在主线程上弹窗。

在单人模式下，如果这条消息带有 `GAME_OVER`，`handleGameMessage()` 就执行下面两行。刚才那局带来的是 10，所以 `finalScore` 会从 `-1` 变成 `10`，`showResult()` 读到它后显示「本局得分 10」。 [GameActivity.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/GameActivity.java)

```java
finalScore = frame.score();
showResult();
```

弹窗上的「再玩一局」会重新调用 `startRound()`，创建新的 `BaseGame` 和 `GameSession`，所以分数从 0、生命从 100 开始。「记录成绩」会把当前难度、最终得分和局编号送到排行榜页面。页面暂时在后台时，`showResult()` 会先返回，`onResume()` 看见已经有最终分数时会再尝试显示。 [GameActivity.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/GameActivity.java) · [实验四的存分流程](task-04-rank-and-sqlite.md#实现概览与阅读顺序)

## 验收时怎么讲开发思路

可以先用自己的话说一遍：

> 我先让 Android 应用能启动，再单独确认背景和飞机图片能显示。接下来让背景持续滚动，确认每一帧都能画到屏幕上。最后接上触摸、飞机移动和碰撞计分。分四步做，每一步都能运行，遇到问题也更容易定位。

如果老师问迁移时换了什么，可以说桌面版用 `JFrame` 打开窗口、用 `ImageIO` 读图、用鼠标控制飞机。手机上对应的是 `Activity`、`BitmapFactory` 和 `onTouchEvent()`。例如「两个飞行物靠得多近算碰撞」这条规则，搬到 Android 后仍能用普通 Java 计算。

| 四步迁移 | 当时确认了什么 | 提交 |
| --- | --- | --- |
| 先建能运行的项目 | 应用能够安装和打开 | `632c6ed` |
| 再迁移图片 | 能显示背景和英雄机 | `0086769` |
| 接上绘制循环 | 背景可以连续滚动 | `5cc5861` |
| 最后接入触摸和规则 | 能拖动、射击、碰撞和计分 | `56d557d` |

### 老师问细节时，先去哪看？

| 老师问 | 先打开 |
| --- | --- |
| 点「简单」后，下一页怎么知道你选了哪个难度？ | `MainActivity` 的点击监听把 `Difficulty.EASY` 交给 `launch()`，`GameActivity` 再从收到的 `Intent` 读出难度。 |
| `GameActivity` 和 `BaseGame` 各管什么？ | `GameActivity` 放置游戏控件、处理页面暂停和结算。`BaseGame` 读触摸位置、更新一局并把画面画出来。用 `startRound()` 看两者怎么接上。 |
| 为什么结算要经过 `Handler`？ | `BaseGame.run()` 在游戏线程。它把分数和结束事件送到 `gameHandler`，`GameActivity.handleGameMessage()` 在主线程接收并弹窗。 |
| 直接调用 `run()` 为什么不行？ | `startLoopIfReady()`。直接调用会在当前线程跑，`start()` 才会启动新线程。 |
| 游戏线程在 `wait()`，主线程怎么拿锁？ | `awaitActiveScreen()` 和 `setScreenActive()`。先找释放锁的等待，再找主线程怎样唤醒。 |
| 手指按下时谁执行，为什么 `run()` 里找不到？ | `onTouchEvent()` 写 `target`，`run()` 读 `target`。 |
| 为什么两张背景里有一张从负数开始画？ | `GameRenderer.draw()`。用六行图解释哪一部分还露在画面里。 |
| 换高清图会让飞机更容易被打中吗？ | `Sprite` 和 `crash()`。换 PNG 后碰撞仍按机型的逻辑宽高计算。 |
| 命中能加分吗？ | `resolveHeroBullets()`。找到 `enemy.notValid()` 所在的分支，讲清击中和击毁各发生了什么。 |

补问工程配置时，打开 `app/build.gradle.kts`。`minSdk = 30` 指最低可安装版本，`compileSdk = 36` 指编译时可用的 Android API，`targetSdk = 36` 指应用面向的系统行为版本。Java 语言级别为 17。 [app/build.gradle.kts](../../AircraftWar2026/app/build.gradle.kts)

## 运行与验证

1. 在纯英文路径下用 Android Studio 打开 `AircraftWar2026`，选择 `app` 和 API 30 或更高版本的设备。安装 API 36 SDK 来编译。
2. 进「简单」，把飞机拖到左边，观察机身能否留在场地里。击毁普通敌机看分数加 10。按 Home 后回到同一局，观察游戏是否继续。
3. 在 Android 工程目录运行 `./gradlew :app:assembleDebug :app:testDebugUnitTest`。`GameSessionTest` 中的 `heroStaysWithinThePlayfield()`、`collisionUsesTheAircraftInnerHeight()` 和 `oneBulletDestroysOneMobAndAddsTenPoints()` 分别检查移动边界、碰撞阈值和计分。 [GameSessionTest.java](../../AircraftWar2026/app/src/test/java/edu/hitsz/aircraftwar/game/GameSessionTest.java)

本次整理已对照源码核对代码片段、触摸坐标和命中距离，`:app:testDebugUnitTest` 的 14 项测试均通过。

### 开发时碰到过的问题

- **切到后台时，主线程要等游戏线程退出。** 早期的暂停会直接调用 `stopLoop()`。提交 `5920fc4` 把普通暂停改成由游戏线程自己在 `wait()` 里等待。Surface 被销毁时才等旧线程收尾。 [BaseGame.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/BaseGame.java)
- **想测机身相撞，敌机却先被子弹射掉了。** 测试改为先等敌机出现，再把英雄机移到敌机航线上，才测到直接相撞。 [GameSessionTest.java](../../AircraftWar2026/app/src/test/java/edu/hitsz/aircraftwar/game/GameSessionTest.java)

## AI 使用日志

| 环节 | 原本的思路 | AI 协助和实际采纳 |
| --- | --- | --- |
| 工程空壳 | 从 Empty Views Activity 起步 | 对照课程示例确认清单、启动 Activity 和布局的关系，保留 Java 与最低 API 30，采用系统自带的 View 控件。 |
| 图片加载 | 沿用桌面版的原始图片 | 将按文件路径读取改为按 Android 资源 ID 解码，用独立预览验证装包。 |
| 游戏线程 | 沿用桌面版定时刷新思路 | 通过 Surface 生命周期控制子线程，加入空画布判断和 `finally` 解锁，等待旧线程结束后再允许创建新线程。 |
| 交互与逻辑 | 继续使用桌面版坐标、射击策略和计分 | 统一换算逻辑坐标，用游戏步数计时，并补测边界、命中和机身碰撞。 |

## 小结

合上文档后，试着打开源码讲一遍。**手指把位置存进哪里，游戏从哪里读，分数在哪里变，最后又是谁把它画到屏幕上。** 能沿着这四个问题讲下来，就知道实验二的各段代码是怎么接起来的。

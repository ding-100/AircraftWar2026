# 实验三 · 难度界面、游戏音频与结算（逐行讲解）

## 任务概述

在实验二的游戏循环上加入主菜单与完整音频系统。玩家可以在主菜单选择「简单」「普通」「困难」、开关背景音乐与音效，并在对局中听到普通背景乐、Boss 专属背景乐及命中/道具/炸弹/结束短音效；英雄机阵亡后弹出结算对话框，可选择「再玩一局」「返回菜单」，或通过实验四接入的「记录成绩」。

本轮只重构现有实现：单机与联机结算共用弹窗的显示和清理逻辑；`onResume()` 先处理联机，再处理单机，减少嵌套；背景音乐先选出当前与非当前音轨，再按统一步骤切换。页面、按钮、难度规则、声音总开关和排行榜/联机调用接口均保持原样。

## 关键概念

- **XML 布局和 View**：XML 描述按钮、开关等控件长什么样、放在哪里。Android 创建这些控件后，Java 通过 `findViewById()` 找到它们并绑定点击行为。
- **Intent 与 Extra**：请求 Android 打开下一个 Activity 的信封对象，可以用 `putExtra()` 附带难度名称和音乐开关状态。
- **SharedPreferences**：Android 提供的轻量级键值对持久化存储，本项目用它记住音乐开关，杀掉应用重启后仍能读回。
- **Handler 和 Looper**：`BaseGame` 运行在独立游戏线程，不能直接弹对话框或操作页面；它通过绑定在主线程 `Looper` 上的 `Handler` 把每帧事件投递回 `GameActivity` 处理。
- **MediaPlayer、SoundPool 与音频焦点**：`MediaPlayer` 适合循环播放长背景乐并保留暂停进度；`SoundPool` 适合预加载低延迟短音效；`AudioManager` 音频焦点用于和其他 App 礼貌协调发声权。

## 实现概览与阅读顺序

打开源码前先看类和方法上的 `/** ... */`（Javadoc）：类注释说明职责，方法注释里的 `@param`、`@return` 说明输入与返回。表中的行号对应当前带 Javadoc 的源码；空行和纯收尾花括号在表格里按段合并说明。

下面按 **“从主菜单点「普通」→ 开启音乐开局 → 命中与 Boss 换曲 → 阵亡结算”** 的顺序逐文件阅读：

| 阅读顺序 | 对应文件 | 先回答一个问题 |
| --- | --- | --- |
| 1 | [MainActivity.java](#1-mainactivityjava) | 点下「普通」按钮和切换音乐开关时，执行哪几行？ |
| 2 | [Difficulty.java](#2-difficultyjava) | 三档难度的出敌和 Boss 参数是怎么绑在枚举里的？ |
| 3 | [DifficultyLabels.java](#3-difficultylabelsjava) | 游戏页顶部标题怎么把 `NORMAL` 变成中文「普通」？ |
| 4 | [MusicSettings.java](#4-musicsettingsjava) | 音乐开关为什么关闭应用重启后还记得上次状态？ |
| 5 | [ScreenInsets.java](#5-screeninsetsjava) | 为什么标题和按钮不会被状态栏、刘海屏挡住？ |
| 6 | [GameEvent.java](#6-gameeventjava) | 游戏逻辑层是怎么通知主线程“出 Boss 了 / 命中了 / 结束了”？ |
| 7 | [GameAudio.java](#7-gameaudiojava) | 音频焦点、前后台切换、背景乐和短音效是怎么统一协调的？ |
| 8 | [MyMediaPlayer.java](#8-mymediaplayerjava) | 普通背景乐和 Boss 背景乐是怎么无缝切换并记住进度的？ |
| 9 | [MySoundPool.java](#9-mysoundpooljava) | 短音效为什么要等加载完成回调后才能播放？ |
| 10 | [GameActivity 与 BaseGame 的衔接行段](#10-gameactivity-与-basegame-的衔接行段) | 难度参数怎么传进来，帧事件怎么从游戏线程回到结算框？ |

---

## 1. MainActivity.java

主菜单页面，也是 `AndroidManifest.xml` 里登记的应用入口。布局定义在 [activity_main.xml](../../AircraftWar2026/app/src/main/res/layout/activity_main.xml)，三个难度按钮用 `layout_width="0dp"` 配合 `layout_weight="1"` 平分一行宽度。 [MainActivity.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/MainActivity.java)

### 1–60 行 · 加载菜单、恢复开关、分发入口

| 行 | 这行在做什么 |
| --- | --- |
| 1、3–7 | 声明包名，引入 `Activity`、状态容器 `Bundle`、开关控件 `Switch` 和难度枚举 `Difficulty`。 |
| 13 | 定义主菜单类 `MainActivity`，`final` 表示不再被继承。 |
| 19–22 | `onCreate()` 在主菜单创建时由 Android 调用；`super.onCreate(...)` 先完成父类初始化。 |
| 23 | `setContentView(R.layout.activity_main)` 按 XML 创建菜单上的全部文字、封面、开关和按钮。 |
| 24 | 调用 `ScreenInsets.applyTo()` 给根布局 `menu_root` 加上系统状态栏和导航栏的安全区边距。 |
| 26 | 让封面容器 `menu_art` 沿圆角背景裁切内部图片，避免方角图片盖住圆角。 |
| 29–30 | 找到音乐开关控件 `music_switch`，从 `MusicSettings.isEnabled(this)` 读出上次保存的值并设到界面上。 |
| 31–32 | 注册开关状态变化监听；用户拨动开关时，Android 传入新值 `isChecked`，立即写入 `MusicSettings`。 |
| 35–37 | 分别给简单、普通、困难三个按钮注册点击监听；点击时各自调用 `launch()` 并传入对应难度枚举。 |
| 40–42 | 给「双人联机」按钮注册监听：先弹地址输入框，用户输入合法 `host` 确认后跳转到联机版 `GameActivity`。 |
| 43–45 | 给「云排行榜」按钮注册监听：同样先确认服务器地址，再打开 `CloudRankActivity`。 |
| 47–48 | 给「排行榜」按钮注册监听：直接打开本地排行榜 `RankActivity`，默认先看简单难度。 |
| 56–59 | `launch()` 读取当前最新音乐开关，通过 `GameActivity.createIntent()` 打包难度与声音参数并调用 `startActivity()` 打开游戏页。 |

```java
Switch music = findViewById(R.id.music_switch);
music.setChecked(MusicSettings.isEnabled(this));
music.setOnCheckedChangeListener((button, isChecked) ->
        MusicSettings.setEnabled(this, isChecked));
```

注意 30 行必须写在 31 行之前：先恢复旧开关状态，再注册监听，这样初始化时不会多余触发一次写入磁盘。

---

## 2. Difficulty.java

用枚举把三档难度的数值配置集中在一起，避免把数字散落到刷怪和射击代码里。 [Difficulty.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/game/Difficulty.java)

### 1–55 行 · 三档难度参数与按名称还原

| 行 | 这行在做什么 |
| --- | --- |
| 1、6 | 声明游戏逻辑包并定义公开枚举 `Difficulty`。 |
| 8 | `EASY`：同屏最多 3 架普通敌机，每 50 步刷怪、每 30 步射击、速度 6，Boss 速度与血量均为 0（不出 Boss）。 |
| 10 | `NORMAL`：同屏最多 5 架普通敌机，每 40 步刷怪、每 20 步射击、速度 8，Boss 速度 5、血量 300。 |
| 12 | `HARD`：同屏最多 6 架普通敌机，每 30 步刷怪、每 15 步射击、速度 10，Boss 速度 6、初始血量 400。 |
| 14–19 | 6 个包级可见的不可变字段，直接供同包的 `GameSession` 和 `RandomEnemySpawner` 读取。 |
| 31–39 | 枚举构造方法，把上面括号里的 6 个数字分别赋给对应字段。 |
| 47–54 | `fromName(String name)` 遍历 `values()`，把 `Intent` 里传过来的字符串（例如 `"NORMAL"`）还原回枚举；如果传入 `null` 或未知字符串，安全回退到 `EASY`。 |

---

## 3. DifficultyLabels.java

把逻辑层枚举转成界面展示用的中文字符串资源编号，让 `game` 包保持纯 Java、不依赖 Android 的 `R.string`。 [DifficultyLabels.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/DifficultyLabels.java)

### 1–26 行 · 枚举到字符串资源的映射

| 行 | 这行在做什么 |
| --- | --- |
| 1、3、8 | 声明界面包，引入 `Difficulty` 并定义包级工具类 `DifficultyLabels`。 |
| 10–11 | 私有空构造方法，禁止外部 `new DifficultyLabels()`，只通过类名调静态方法。 |
| 19–25 | `nameOf()` 用 `switch` 表达式把 `EASY`、`NORMAL`、`HARD` 分别映射到 `R.string.difficulty_easy`、`difficulty_normal`、`difficulty_hard`。`GameActivity` 用它设置顶部标题栏文字。 |

---

## 4. MusicSettings.java

封装 `SharedPreferences` 读写，把音乐总开关保存到应用私有目录的 XML 配置文件中。 [MusicSettings.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/MusicSettings.java)

### 1–45 行 · 读取与持久化音乐开关

| 行 | 这行在做什么 |
| --- | --- |
| 1、3–4 | 声明包并引入 `Context` 和 `SharedPreferences`。 |
| 9–14 | 定义工具类、键名常量 `AUDIO_ENABLED = "audio_enabled"` 以及私有空构造方法。 |
| 22–24 | `isEnabled()` 从配置里按 `AUDIO_ENABLED` 读布尔值；首次安装还没有该键时，默认返回 `true`（开启声音）。 |
| 32–34 | `setEnabled()` 调用 `edit()` 打开编辑器，`putBoolean()` 写入新值，`apply()` 立刻更新内存并异步落盘，不阻塞主线程。 |
| 42–44 | `preferences()` 获取名为 `"settings"` 的本应用私有配置对象（`MODE_PRIVATE` 表示其他应用无法读写）。 |

---

## 5. ScreenInsets.java

处理全面屏手机的状态栏、底部导航条和前置摄像头挖孔区域，四个页面在 `onCreate()` 里都调用它。 [ScreenInsets.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/ScreenInsets.java)

### 1–33 行 · 自动累加系统安全区边距

| 行 | 这行在做什么 |
| --- | --- |
| 1、3–5 | 引入 `Insets`、`View` 和 `WindowInsets`。 |
| 11–14 | 定义工具类及私有构造方法。 |
| 21–25 | `applyTo(View root)` 先记下布局 XML 里原本设置好的左、上、右、下四个初始内边距（padding），避免每次回调重复累加导致越推越宽。 |
| 26–31 | 注册 `OnApplyWindowInsetsListener`：系统分配窗口边距时，取出系统栏（状态栏 + 导航栏）与挖孔区（`displayCutout`）占用的像素 `bars`，叠加到初始 padding 上并回传 `windowInsets`。 |

---

## 6. GameEvent.java

纯 Java 事件枚举，充当游戏逻辑层（`GameSession`）与音频/结算层（`GameActivity` / `GameAudio`）之间的桥梁。 [GameEvent.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/game/GameEvent.java)

### 1–20 行 · 六种帧事件定义

| 行 | 这行在做什么 |
| --- | --- |
| 1、7 | 在逻辑包中定义公开枚举 `GameEvent`。 |
| 9 | `BULLET_HIT`：英雄子弹或敌机子弹命中目标，触发击中短音效。 |
| 11 | `SUPPLY_COLLECTED`：英雄机拾取加血、火力或冰冻道具，触发补给音效。 |
| 13 | `BOMB_EXPLODED`：英雄机拾取全屏炸弹并清场，触发爆炸音效。 |
| 15 | `BOSS_ENTERED`：场上由无 Boss 变为出现 Boss，通知 `GameAudio` 切到 Boss 背景乐。 |
| 17 | `BOSS_LEFT`：Boss 被击毁离场，通知 `GameAudio` 切回普通背景乐。 |
| 19 | `GAME_OVER`：英雄机血量归零，停止背景乐、播结束音效并触发结算流程。 |

---

## 7. GameAudio.java

音频系统的总控类，全部方法都在主线程由 `GameActivity` 调用，负责申请/归还系统音频焦点并协调 `MyMediaPlayer` 和 `MySoundPool`。 [GameAudio.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/music/GameAudio.java)

### 1–70 行 · 初始化播放器、音效池与音频焦点

| 行 | 这行在做什么 |
| --- | --- |
| 1、3–10 | 声明音乐包，引入 `AudioAttributes`、`AudioFocusRequest`、`AudioManager`、`GameEvent` 和 `Set`。 |
| 16–25 | 定义 `GameAudio` 字段：系统音频管理器、焦点请求对象、双轨背景音乐 `music`、短音效池 `effects`，以及 5 个状态布尔量（是否前台、是否持焦点、是否有 Boss、本局是否结束、是否已释放）。 |
| 32–36 | 构造方法先构造统一的 `AudioAttributes`：标明用途是游戏（`USAGE_GAME`）、内容是音乐（`CONTENT_TYPE_MUSIC`）。 |
| 37–39 | 分别创建 `MyMediaPlayer`、`MySoundPool`，并从系统获取 `AudioManager`。 |
| 40–45 | 构造 `AudioFocusRequest`：申请独占播放焦点（`AUDIOFOCUS_GAIN`），约定需要降音时改为暂停（`setWillPauseWhenDucked(true)`），并登记焦点变化回调 `this::onFocusChanged`。 |
| 48–53 | `startRound()` 在新开一局时清除 `isFinished` 和 `isBossActive`，把两条背景乐都倒回开头并同步播放状态。 |
| 60–64 | `setForeground(true)` 记录页面在前台，向系统请求音频焦点，把是否获批存入 `hasAudioFocus`。 |
| 65–70 | `setForeground(false)` 放弃焦点并归还给系统（如让后台音乐 App 恢复），最后统一调用 `syncPlayback()` 暂停或恢复声音。 |

### 77–130 行 · 消费帧事件、响应焦点与释放资源

| 行 | 这行在做什么 |
| --- | --- |
| 77–82 | `playEvents()` 检查本帧有没有 `BOSS_ENTERED` 或 `BOSS_LEFT`，更新 `isBossActive`。 |
| 83–85 | 如果本帧包含 `GAME_OVER`，将 `isFinished` 置为 `true`。 |
| 86 | 立刻调 `syncPlayback()`：若 Boss 进出场会切曲，若游戏结束会先停背景乐。 |
| 87–92 | 如果当前允许出声（`canPlay()` 为真），遍历本帧全部事件，交给 `effects.play(event)` 触发对应短音效（包括 `GAME_OVER` 的结束音效）。 |
| 95–100 | `release()` 在 `GameActivity.onDestroy()` 时调用：先切为后台放弃焦点，标记 `isReleased = true`，再依次释放 `music` 和 `effects`。 |
| 107–113 | `onFocusChanged()` 在来电话或别的 App 抢走声音时由系统回调；未释放时更新 `hasAudioFocus` 并立刻同步暂停或恢复。 |
| 116–120 | `syncPlayback()` 把最终状态同时下发给两边：背景乐要求“允许发声且对局未结束”，音效池则在不允许发声时统一静音暂停。 |
| 127–130 | `canPlay()` 判断“页面在前台 **且** 拿到系统音频焦点”，作为所有发声的统一闸门。 |

---

## 8. MyMediaPlayer.java

管理普通背景乐（`R.raw.bgm`）和 Boss 背景乐（`R.raw.bgm_boss`）两条循环音轨。每条音轨包在内部类 `Track` 里，暂停时保留进度。 [MyMediaPlayer.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/music/MyMediaPlayer.java)

### 1–66 行 · 双轨协调与切曲逻辑

| 行 | 这行在做什么 |
| --- | --- |
| 1、3–11 | 声明包，引入 `AssetFileDescriptor`、`MediaPlayer`、`Log`、`R` 和 `IOException`。 |
| 17–23 | 定义日志标签、两条音轨 `regular` / `boss` 以及当前期望状态 `isBossActive`、`canPlay`。 |
| 31–34 | 构造方法分别为普通曲和 Boss 曲创建一个 `Track`，内部异步开始加载解码。 |
| 42–46 | `update()` 由 `GameAudio.syncPlayback()` 调用，记下最新状态并调用 `sync()`。 |
| 49–52 | `reset()` 把两条音轨的进度都倒回 0 毫秒，供新一局从头播起。 |
| 55–58 | `release()` 释放两条底层 `MediaPlayer`。 |
| 61–66 | `sync()` 先选出当前音轨 `active` 和另一条音轨 `inactive`，先暂停后者，再用 `canPlay` 控制前者。有无 Boss 共用同一套播放步骤。 |

```java
Track active = isBossActive ? boss : regular;
Track inactive = isBossActive ? regular : boss;
inactive.setPlaying(false);
active.setPlaying(canPlay);
```

`条件 ? 值一 : 值二` 表示条件成立取值一，否则取值二。例如 `isBossActive = true`、`canPlay = true` 时，`active` 是 Boss 曲，`inactive` 是普通曲；先暂停普通曲，再播放 Boss 曲。若 `canPlay = false`，两首曲子都会暂停。切换顺序保留原来的“先停另一首，再处理当前曲”，不会短暂叠播。

### 69–131 行 · 单条音轨 `Track` 的异步准备与控制

| 行 | 这行在做什么 |
| --- | --- |
| 69–72 | 定义内部类 `Track`，保存底层 `MediaPlayer`、是否已解码就绪 `isPrepared`、当前是否在播放 `isPlaying`。 |
| 81–82 | 构造方法先给播放器设置 `AudioAttributes`。 |
| 83–87 | 注册准备完成监听：后台解码就绪后，标记 `isPrepared = true`、开启单曲循环 `setLooping(true)`，再调用外层 `sync()`。准备完成得比 `onResume()` 晚时，也能按最新状态开始播放。 |
| 88–93 | 注册出错监听：播放异常时重置状态、打印警告日志，并返回 `true` 表示错误已处理。 |
| 94–100 | 用 `try-with-resources` 打开 `res/raw` 资源文件描述符，传给 `setDataSource()` 后调用 `prepareAsync()` 在后台异步解码。 |
| 107–117 | `setPlaying(shouldPlay)` 先检查：还没准备好或者本来就处于目标状态就直接跳过；否则调用 `start()` 或 `pause()` 并更新 `isPlaying`。 |
| 120–124 | `rewind()` 在音轨已就绪时调用 `seekTo(0)` 回到开头。 |
| 127–130 | `release()` 先把 `isPrepared` 置为 `false`，再释放 `MediaPlayer` 占用的原生解码资源。 |

---

## 9. MySoundPool.java

负责 4 种低延迟短音效的预加载和并发播放。 [MySoundPool.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/music/MySoundPool.java)

### 1–85 行 · 预加载回调与按事件触发音效

| 行 | 这行在做什么 |
| --- | --- |
| 1、3–12 | 声明包，引入 `SoundPool`、`GameEvent`、`EnumMap`、`HashSet` 和 `Set`。 |
| 18–22 | 定义 `soundPool`、事件到音效 ID 的映射表 `sounds`、已加载完成的 ID 集合 `loaded` 和释放标记 `isReleased`。 |
| 30–31 | 构造方法通过 `SoundPool.Builder` 创建最多支持 4 路同时发声的音效池，并绑定游戏音频属性。 |
| 32–36 | 注册加载完成监听：只要没释放且 `status == 0`（加载成功），就把该音效 `id` 记进 `loaded` 集合。 |
| 37–41 | 依次预加载 4 个 `.wav` 文件：`BULLET_HIT`、`SUPPLY_COLLECTED`、`BOMB_EXPLODED`、`GAME_OVER`。 |
| 50–52 | `load()` 调用 `soundPool.load()` 启动异步加载，并把返回的整数编号放进 `sounds` 表。 |
| 59–65 | `play(event)` 从 `sounds` 取出 `Integer id`（没有绑定音效的事件如 `BOSS_ENTERED` 会取到 `null`）。只有 `loaded.contains(id)` 为真才播放；`GAME_OVER` 优先级设为 `2`（其余为 `1`），左右声道音量 `0.8f`，不循环（`0`），原速（`1f`）。 |
| 72–78 | `setPaused()` 在页面退到后台或失焦时调用 `autoPause()`，回来时调用 `autoResume()`。 |
| 81–85 | `release()` 置 `isReleased = true` 并释放 `SoundPool`。 |

---

## 10. GameActivity 与 BaseGame 的衔接行段

实验三把「难度选择 → 游戏线程产事件 → 主线程播声音并弹结算」串成闭环，核心落点在 [BaseGame.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/BaseGame.java) 和 [GameActivity.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/GameActivity.java)（完整逐行讲解可结合[实验二](task-02-android-migration.md)和[实验五第 9 节](task-05-network-battle.md#9-gameactivityjava)对照看）：

| 文件与行号 | 这段代码在实验三里起什么作用 |
| --- | --- |
| `GameActivity.java` 40 | 创建绑定在主线程 `Looper` 上的 `gameHandler`，收到消息后自动调用 `handleGameMessage()`。 |
| `GameActivity.java` 60–64 | `createIntent()` 打包难度字符串（`difficulty.name()`）和声音开关，供 `MainActivity` 启动单机局。 |
| `GameActivity.java` 90、95–101 | `onCreate()` 读回 `difficulty`、用 `DifficultyLabels.nameOf()` 设置顶部标题，并在声音开启时创建 `GameAudio(getApplicationContext())`。 |
| `GameActivity.java` 130–143 | `startRound()` 重置 `finalScore = IN_PROGRESS`、新建 `BaseGame`，并调用 `audio.startRound()` 把音乐倒回开头。 |
| `GameActivity.java` 147–185、201–210 | `onResume()` 处理完联机即返回，再处理单机恢复；`onPause()` 暂停游戏与声音，`onDestroy()` 清空消息并释放资源。 |
| `BaseGame.java` 27、181–186、263–264 | 游戏线程在 `run()` 拿到非空 `events` 时，打包成 `FrameEvents(events, session.getScore())`，经 `screenHandler.obtainMessage(FRAME_EVENTS, frame).sendToTarget()` 投递到主线程。 |
| `GameActivity.java` 218–234 | `handleGameMessage()` 在主线程收到帧消息后，先调 `audio.playEvents(frame.events())` 切曲播音效；单机收到 `GAME_OVER` 时记下 `finalScore` 并调 `showResult()`。 |
| `GameActivity.java` 306–318 | `saveResult()` 带着成绩跳本地榜；`showResult()` 只配置单机标题、分数、保存和重玩按钮。 |
| `GameActivity.java` 325–335 | `showResultDialog()` 是单机与联机共用的显示入口：页面不在前台、正在退出或已有弹窗时返回；统一添加返回菜单按钮、禁止取消，关闭后清空 `resultDialog`。 |

例如普通难度结束后，`showResult()` 把本局分数和按钮动作交给 `showResultDialog()`。按钮回调仍分别调用 `saveResult(finalScore)` 和 `startRound()`；共用方法只负责弹窗的生命周期，不决定成绩或对局规则。

**走一遍具体例子（普通难度打到 300 分出 Boss，随后阵亡）**：
1. 在 `MainActivity` 保持音乐开启并点「普通」→ `createIntent()` 装入 `"NORMAL"` 和 `true`。
2. `GameActivity.onCreate()` 创建 `GameAudio` 和普通难度的 `BaseGame`；`onResume()` 拿到焦点后，`MyMediaPlayer` 开始循环播放 `bgm.wav`。
3. 累计到 300 分时，`GameSession.update()` 产出 `BOSS_ENTERED` → `BaseGame` 经 `gameHandler` 送回主线程 → `GameAudio.playEvents()` 令 `MyMediaPlayer` 暂停 `bgm.wav` 并播放 `bgm_boss.wav`。
4. 英雄机血量归零，产出 `GAME_OVER` → `GameAudio` 停止背景乐并由 `MySoundPool` 以高优先级播放 `game_over.wav` → `GameActivity.showResult()` 弹出结算框。

---

## 运行与验证

1. 从主菜单依次进入「简单」「普通」「困难」，核对顶部标题、背景图和敌机数量/速度差异。
2. 开启音乐进入普通难度，确认背景乐循环播放，击中、拾取、炸弹均能听到短音效；打到 300 分出现 Boss 时确认切为 Boss 配乐，击毁 Boss 后切回普通配乐。
3. 关闭音乐开关并彻底退出重开 App，确认开关状态保留，进入游戏全程静音。
4. 开声状态下按 Home 切到后台再切回，确认游戏与音乐同步暂停和恢复；阵亡后核对结算得分，点「再玩一局」确认血量回满 100 且音乐从头开始。
5. 运行 `./gradlew :app:testDebugUnitTest --offline`，14 项单元测试覆盖 Boss 登场事件、`GAME_OVER` 仅触发一次等核心逻辑。

### 本轮重构的回归检查

在纯英文临时目录复制同一份 Android 工程执行检查，避免 Windows 的中文路径检查拦截；未修改项目的 SDK、依赖或构建配置。在改动前后的版本上运行相同的新增设备测试，核对行为一致：

- [GameActivityResultTest.java](../../AircraftWar2026/app/src/androidTest/java/edu/hitsz/aircraftwar/GameActivityResultTest.java)：重复结束消息只显示一个弹窗，重玩创建新一局，返回关闭页面，后台收到结果延后显示，保存时把原难度、分数和局编号交给排行榜。测试在消息边界注入结果，不依赖随机刷怪；后台场景直接调用生命周期方法，不等同于真实进程回收测试。
- [MyMediaPlayerTest.java](../../AircraftWar2026/app/src/androidTest/java/edu/hitsz/aircraftwar/music/MyMediaPlayerTest.java)：在 API 36 模拟器加载真实音频资源，检查普通/Boss 切换时仅目标音轨播放，以及暂停期间切换 Boss 状态仍然静音。模拟器无音频输出，本测试检查播放器状态，不代替人工听音。

2026-12-10 已通过：调试 APK 构建、`lintDebug`、14 项游戏规则单元测试、4 项服务端测试，以及 API 36 模拟器的 9 项设备测试（本轮新增 5 项，原有 SQLite 3 项和贴图 1 项）。新增 5 项测试在重构前后的版本上均通过。服务端代码未变，最终联合检查复用了本轮基线中已通过的服务端结果。本轮未重做双模拟器联机、真机验证或人工听音。

另用本地 TCP 测试端向模拟器发送 `START` 后分别发送 `RESULT` 和 `OPPONENT_LEFT`，检查真实联机页面：正常结束显示 70∶50 和保存/回主菜单按钮；对手离开只显示中止原因和回主菜单按钮。两种情况下都能返回菜单。该检查覆盖共用弹窗在联机页面的表现，不代替两名玩家的完整联调。

Windows 下在英文路径的工程目录运行：

```powershell
.\gradlew.bat :app:testDebugUnitTest :server:test :app:assembleDebug :app:lintDebug :app:connectedDebugAndroidTest
```

## 小结

实验三的核心是两条通信链：**主菜单通过 `Intent` 和 `SharedPreferences` 把配置交给游戏页；游戏线程通过 `GameEvent` 和主线程 `Handler` 把音频与结算事件送回页面。** 弄清 `GameAudio` 如何用 `isForeground && hasAudioFocus` 统管 `MyMediaPlayer`（长音乐）和 `MySoundPool`（短音效），整套界面与声音逻辑就全部通了。

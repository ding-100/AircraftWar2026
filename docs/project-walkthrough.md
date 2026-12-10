# 飞机大战 2026 · 全流程串联指南

`task-02` 到 `task-06` 的文档把每个实验的源码拆开逐行讲了一遍，这篇文档反过来，**把整套程序串成一条完整的线**：从点开桌面图标开始，依次走完 **游戏启动 → 画面渲染 → 单轮对战 → 联机对战 → 本地与云端排行榜**，帮你在脑子里建立一张“全项目地图”。

<img title="" src="/Users/dingyc/Library/Application%20Support/marktext/images/4d2102f2a1bd794247d31644e878192eced5ed24.png" alt="" width="295" data-align="center" />

---

## 0. 先看全局地图：三个模块、四个页面、几条线程

在进入细节前，先记住整个项目只有 **3 个 Gradle 模块** 和 **4 个 Android 页面**：

```mermaid
flowchart LR
    subgraph App[":app（Android 客户端）"]
        Main["MainActivity（主菜单）"]
        Game["GameActivity（对局页）"]
        Rank["RankActivity（本地排行榜）"]
        Cloud["CloudRankActivity（云排行榜）"]
        Main -->|选难度 / 联机| Game
        Main -->|本地榜| Rank
        Main -->|云榜| Cloud
        Game -->|结算保存成绩| Rank
    end

    subgraph Proto[":protocol（共用协议）"]
        Config["NetworkConfig / Json / BattleMessage / CloudScore / ScoreSubmission"]
    end

    subgraph Server[":server（Java 服务端）"]
        Battle["BattleServer + BattleRoom（TCP 8888）"]
        Http["RankHttpServer + CloudRanks（HTTP 8080）"]
    end

    Game <-->|TCP 换行 JSON| Battle
    Cloud <-->|HTTP GET / POST| Http
    App -.-> Proto
    Server -.-> Proto
```

- **`:app`**：跑在手机上的 Android 应用，包含界面、画布渲染、纯 Java 游戏规则、音频、本地 SQLite 数据库和网络客户端。
- **`:protocol`**：客户端和服务端共用的“词典”，规定了端口（`8888` / `8080`）、路径（`/api/ranks`）以及双方收发 JSON 的数据结构。 [NetworkConfig.java](../AircraftWar2026/protocol/src/main/java/edu/hitsz/aircraftwar/net/NetworkConfig.java)
- **`:server`**：跑在电脑上的一个 Java 进程（入口 [GameServer.java](../AircraftWar2026/server/src/main/java/edu/hitsz/aircraftwar/server/GameServer.java)），同时开两个端口：TCP `8888` 负责双人联机，HTTP `8080` 负责云排行榜。

### 手机端最重要的规则：谁在哪个线程干活？

Android 有一条铁律：**只有主线程（UI 线程）能修改界面控件；耗时操作（画图循环、读写数据库、连网）不能堵住主线程**。整个项目之所以出现 `Handler`、`ExecutorService`、`volatile`、`synchronized`，本质都是在解决“后台线程干完活，怎么把结果安全交回主线程”。

| 线程                  | 归属类                                      | 干什么活                                                 | 怎么和主线程交接                                                            |
| --------------------- | ------------------------------------------- | -------------------------------------------------------- | --------------------------------------------------------------------------- |
| **主线程（UI 线程）** | 4 个 `Activity`、`BattleMatch`、`GameAudio` | 显示界面、响应按钮和触摸、播音效、维护联机状态机         | 通过 `Handler` / `runOnUiThread` 接收后台通知                               |
| **游戏循环线程**      | `BaseGame`（`AircraftWar-Game`）            | 每 40ms 推进一次 `GameSession` 并往 `SurfaceView` 画一帧 | 读 `volatile target` 触摸坐标；用 `screenHandler` 发 `FrameEvents` 回主线程 |
| **本地数据库线程**    | `RankActivity`（`AircraftWar-RankDB`）      | 串行执行 `SQLiteRankDao` 的查、存、删                    | 查完后用 `mainHandler.post(...)` 回主线程刷新列表                           |
| **联机读 / 写线程**   | `BattleClient`（2 个单线程池）              | 读线程阻塞等服务端 TCP 消息，写线程发得分/阵亡           | 收到消息后通过 `gameHandler::post` 交给主线程上的 `BattleMatch`             |
| **云榜请求线程**      | `CloudRankActivity`（单线程池）             | 发起 HTTP `GET` / `POST` 或读本地榜供上传                | 完成后用 `runOnUiThread(...)` 刷新云榜界面                                  |

记住这张表，后面所有流程都能一眼看穿。

---

## 1. 游戏启动：从点应用图标到离开主菜单

启动链路经过三个核心文件：[AndroidManifest.xml](../AircraftWar2026/app/src/main/AndroidManifest.xml) → [MainActivity.java](../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/MainActivity.java) → [ServerAddressDialog.java](../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/ServerAddressDialog.java)。

1. **找到入口页面**：Android 在清单 [AndroidManifest.xml](../AircraftWar2026/app/src/main/AndroidManifest.xml) 中看到 `MainActivity` 带有 `MAIN` 和 `LAUNCHER` 标记，于是创建它并调用 `onCreate()`。
2. **铺开布局并避开状态栏**：`MainActivity.onCreate()` 调用 `setContentView(R.layout.activity_main)` 加载 [activity_main.xml](../AircraftWar2026/app/src/main/res/layout/activity_main.xml)，再调用 [ScreenInsets.java](../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/ScreenInsets.java) 给根布局加上状态栏、导航栏和刘海屏的内边距。
3. **恢复音乐设置**：[MusicSettings.java](../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/MusicSettings.java) 从 `SharedPreferences("settings")` 读出上次保存的开关状态（默认开启），设置给 `Switch`，再监听后续切换并即时写回磁盘。
4. **六个按钮分流到三个目的地**：
   - 点 **简单 / 普通 / 困难**：调用 `GameActivity.createIntent(this, difficulty, isSoundEnabled)`，把难度名和声音开关装进 `Intent`，跳到 `GameActivity` 开启单机局。
   - 点 **双人联机**：先弹出 [ServerAddressDialog.java](../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/ServerAddressDialog.java)（默认填模拟器访问宿主机的地址 `10.0.2.2`，并记住上次成功输入的地址），校验通过后调用 `GameActivity.createBattleIntent(this, host, isSoundEnabled)`，同样跳到 `GameActivity`，但多带了一个 `battle_host` 参数且固定使用普通难度。
   - 点 **云排行榜**：同样先弹 `ServerAddressDialog`，确认地址后跳到 `CloudRankActivity`。
   - 点 **排行榜**：直接调用 `RankActivity.createIntent(this, Difficulty.EASY)` 跳到本地榜。

到这里，启动阶段结束，后续所有玩法都由目标 `Activity` 接管。

---

## 2. 游戏渲染：一帧画面是怎么画到手机屏幕上的

理解渲染只要抓牢 **三件事**：画在哪儿、坐标怎么换算、一层一层画什么。核心类是 [BaseGame.java](../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/BaseGame.java)、[GameRenderer.java](../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/GameRenderer.java)、[GameImages.java](../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/GameImages.java) 和 [CombatEffectsRenderer.java](../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/CombatEffectsRenderer.java)。

### 2.1 为什么用 `SurfaceView`（`BaseGame`）？

普通的 `TextView` / `Button` 只能在主线程刷新，适合菜单和榜单；飞机大战每秒要重画 25 帧（每 40ms 一帧），放主线程会卡顿。`BaseGame` 继承自 `SurfaceView`，它向系统申请了一块**独立绘图表面（Surface）**，允许后台的 `AircraftWar-Game` 线程直接锁定 `Canvas` 作画并提交显示。

游戏线程启动需要**同时满足两个条件**（见 `BaseGame.startLoopIfReady()`）：

- 页面已经进入前台：`GameActivity.onResume()` 调用 `game.setScreenActive(true)`；
- 绘图表面已经创建好：Android 回调 `BaseGame.surfaceCreated()` 把 `isSurfaceReady` 设为 `true`。

谁先到都无所谓，等两边都准备好后，才启动唯一一条游戏线程。

### 2.2 逻辑坐标和手机屏幕怎么对齐？

所有飞机、子弹的坐标和碰撞盒都写死在一块 **`512 × 768`** 的虚拟场地里（定义在 [AbstractFlyingObject.java](../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/game/AbstractFlyingObject.java) 和 [Sprite.java](../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/game/Sprite.java)），这样不同分辨率的手机玩法完全一致。

当 Android 告诉 `BaseGame` 实际视图宽和高（`surfaceChanged`）时，代码算出一个 `Viewport(scale, left, top)`：

- `scale = min(屏幕宽 / 512, 屏幕高 / 768)`：取较小比例等比放大，确保场地完整放下不变形；
- `left`、`top`：把多出来的黑边平分到左右或上下，使场地居中。

之后**画图**和**触摸**互为逆运算：

- **画图（逻辑 → 屏幕）**：`drawFrame()` 先涂黑边，再执行 `canvas.translate(left, top)` → `canvas.scale(scale, scale)` → `canvas.clipRect(0, 0, 512, 768)`。做完这一步，`GameRenderer` 就可以完全假装屏幕就是 `512 × 768`。
- **触摸（屏幕 → 逻辑）**：`onTouchEvent()` 在主线程收到手指像素坐标 `(event.getX(), event.getY())`，减去 `(left, top)` 再除以 `scale`，写进 `volatile TouchPosition target`。游戏线程下一帧直接读 `target` 移动英雄机。

### 2.3 一帧画面的 7 层绘制顺序

开局创建 `GameRenderer` 时，[GameImages.java](../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/GameImages.java) 会一次性把背景图、爆炸图、全部精灵图以及 5 种敌机的**冰冻 / 减速变体图**全部解码成 `Bitmap` 缓存在内存里，避免每帧重复读盘。

每帧 `GameRenderer.draw()` 按从底到顶的顺序把画面叠起来：

```mermaid
flowchart TD
    L1["1. 滚动背景：两张 background 上下拼接（offset 与 offset - 768）"]
    L2["2. 补给道具：放大 1.25 倍绘制，便于看清和拾取"]
    L3["3. 敌机：GameImages.getEnemy() 按冰冻 / 减速 / 正常挑贴图"]
    L4["4. 英雄子弹 & 敌机子弹：按 atan2(speedX, -speedY) 旋转朝向飞行方向"]
    L5["5. 英雄机 + 困难模式护盾（shield 激活时叠加在机身位置）"]
    L6["6. 战斗特效：CombatEffectsRenderer 推进 HIT 火花 / EXPLOSION 爆炸 / BOMB_WAVE 冲击波"]
    L7["7. 顶部 HUD：半透明圆角栏，左画 Score、右画 Life"]
    L1 --> L2 --> L3 --> L4 --> L5 --> L6 --> L7
```

画完后，`BaseGame.drawFrame()` 在 `finally` 块里调用 `holder.unlockCanvasAndPost(canvas)`，把这一帧真正提交到屏幕上。

---

## 3. 单轮对战：单机一局从开局到结算的完整闭环

单机模式下，`GameActivity`、`BaseGame`、`GameSession`、`GameAudio` 四个角色协同跑完一整局。

```mermaid
sequenceDiagram
    participant Act as GameActivity（主线程）
    participant Audio as GameAudio（主线程）
    participant View as BaseGame（游戏线程）
    participant Logic as GameSession（纯逻辑）

    Act->>Act: startRound() 生成 roundId、finalScore = -1
    Act->>View: new BaseGame() + addView()
    Act->>Audio: startRound() 重置 BGM
    Act->>View: onResume() -> setScreenActive(true)

    loop 每 40ms 一帧
        View->>View: awaitActiveScreen()（后台时 wait 挂起）
        View->>Logic: moveHero(target.x, target.y)
        View->>Logic: events = update()
        View->>View: drawFrame() 渲染画面与特效
        alt events 非空
            View-->>Act: screenHandler 发 FrameEvents(events, score)
            Act->>Audio: playEvents(events) 切 BGM / 播短音效
        end
    end

    Note over Logic,Act: 英雄机 HP == 0 -> 本帧包含 GAME_OVER
    Act->>Act: 保存 finalScore，调用 showResult() 弹结算框
    Note over View: 若爆炸特效仍在播，继续画完剩余帧后线程退出
```

### 3.1 `GameSession.update()` 每一帧具体算了什么？

[GameSession.java](../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/game/GameSession.java) 不依赖任何 Android 类，是整局游戏的规则引擎。每 40ms 调用一次 `update()`，按固定顺序做 10 件事：

1. **清空上一帧的临时特效列表** `frameEffects`，准备本帧的 `EnumSet<GameEvent>`。
2. **推进时间与难度等级**：`ticks++`，背景偏移 `backgroundOffset` 下移 1 逻辑像素；普通/困难模式每 600 帧（24 秒）提升 1 级 `level`，加快刷怪、增加敌机血量和速度。
3. **更新困难模式护盾**：仅 `Difficulty.HARD` 拥有 [ShieldSkill.java](../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/game/ShieldSkill.java)（激活 125 帧 = 5 秒，冷却 200 帧 = 8 秒循环）。
4. **刷怪与 Boss 登场**：由 [RandomEnemySpawner.java](../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/game/RandomEnemySpawner.java) 随机生成普通、精英、Pro、Plus 四种敌机；普通/困难模式每累计 300 分且场上无 Boss 时生成 [BossEnemy.java](../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/game/aircraft/BossEnemy.java)（困难模式每次 Boss 血量额外 +100）。
5. **开火**：英雄机、普通敌机、Boss 各自按冷却计数发射子弹，具体弹道交给策略接口 [ShootStrategy.java](../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/game/shoot/ShootStrategy.java)（直射 `DirectShoot`、散射 `ScatterShoot`、环形 `CircularShoot`）。
6. **全体飞行物前进一步**：调用 `forward()` 更新坐标、处理左右碰壁反弹、飞出边界标记失效，同时倒计时火力强化和冰冻/减速时长。
7. **碰撞结算**：
   - **敌弹打英雄**：命中后子弹消失，无护盾则扣血并产生 `BULLET_HIT`。
   - **英雄弹打敌机**：命中扣血产生 `BULLET_HIT`；敌机血量归零则产生 `EXPLOSION` 特效、加分并掉落道具，否则产生 `HIT` 火花。
   - **撞机**：敌机直接爆炸消失，无护盾则英雄机生命值归零。
8. **判断胜负或拾取道具**：若英雄机血量归零，写入 `GAME_OVER`；否则检测拾取 [Supply.java](../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/game/Supply.java)：
   - `HEALTH`：回血 30（不超过上限 100）。
   - `FIRE` / `SUPER_FIRE`：切为 3 发散射或 20 发环形弹道，持续 5 秒。
   - `BOMB`：发 `BOMB_WAVE` 冲击波、触发敌机 `onBomb()`（普通/精英秒杀、Plus 扣 60 血、Boss 免疫）、清空所有敌弹，事件记 `BOMB_EXPLODED`。
   - `FREEZE`：触发敌机和敌弹的 `onFreeze()`（普通永久冻住、精英/Plus 限时冻住、Pro 减速 5 秒、Boss 免疫）。
9. **清理失效对象**：从列表删除所有 `notValid()` 对象；若 Boss 刚被击毁则把 `boss` 置空。
10. **检测 Boss 状态变化**：对比本帧前后 `boss != null` 是否改变，产出 `BOSS_ENTERED` 或 `BOSS_LEFT`，返回整包 `events`。

### 3.2 音频、暂停与结算怎么衔接？

- **音频同步**：`GameActivity.handleGameMessage()` 在主线程收到 `FrameEvents` 后直接交给 [GameAudio.java](../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/music/GameAudio.java)。`MyMediaPlayer` 维护普通/Boss 两首循环 BGM 并在 `BOSS_ENTERED` / `BOSS_LEFT` 时无缝切换，`GAME_OVER` 时停止 BGM；`MySoundPool` 播放击中、拾取、炸弹、结束短音效。
- **切后台暂停与恢复**：按 Home 键触发 `GameActivity.onPause()` → 调 `game.setScreenActive(false)` 和 `audio.setForeground(false)`（让出系统音频焦点）。游戏线程在 `BaseGame.awaitActiveScreen()` 里调用 `screenStateLock.wait()` 原地休眠，不耗 CPU；回到前台 `onResume()` 时调用 `setScreenActive(true)` 里的 `notifyAll()` 唤醒同一局继续。
- **结算与防丢失**：收到 `GAME_OVER` 后，`GameActivity` 记下 `finalScore` 并弹出结算框（**保存成绩**跳到 `RankActivity`、**再来一局**重新调 `startRound()`、**返回菜单**调用 `finish()`）。即使此时页面被系统回收重建，`onSaveInstanceState()` 保存的 `finalScore` 和 `roundId` 也会在重建后直接恢复结算框，不会丢分。

---

## 4. 联机对战：两台手机和服务端怎么协同打完一局

双人联机的架构非常克制且清晰：**两台手机各自本地运行一局普通难度的 `BaseGame`，服务端完全不运行飞机和子弹模拟，只负责“两人配对 + 实时转发对手分数 + 双方都阵亡后统一算胜负”。**

### 4.1 手机端的状态机：`BattleMatch`

[BattleMatch.java](../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/network/BattleMatch.java) 把复杂的网络过程收拢成 7 个阶段（`Phase`），且**所有状态只在主线程读写**：

```mermaid
stateDiagram-v2
    [*] --> CONNECTING: connect(host)
    CONNECTING --> WAITING: 收到 WAITING（先到排队）
    CONNECTING --> PLAYING: 收到 START（后到直接开局）
    WAITING --> PLAYING: 收到 START（对手来了）
    PLAYING --> LOCAL_FINISHED: 本地阵亡 reportScore(score, true)
    PLAYING --> FINISHED: 极少数同帧收到 RESULT
    LOCAL_FINISHED --> FINISHED: 收到 RESULT（双方都阵亡）
    CONNECTING --> DISCONNECTED: 连接失败 / 断网
    WAITING --> DISCONNECTED: 断网
    PLAYING --> OPPONENT_LEFT: 收到 OPPONENT_LEFT
    LOCAL_FINISHED --> OPPONENT_LEFT: 收到 OPPONENT_LEFT
    PLAYING --> DISCONNECTED: 断网
    LOCAL_FINISHED --> DISCONNECTED: 断网
```

在 [GameActivity.java](../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/GameActivity.java) 里，这行代码把联机和界面绑在一起：

```java
battle = new BattleMatch(gameHandler::post, this::renderBattle);
```

- `BattleClient` 在后台读线程收到服务端的一行 JSON 后，通过 `gameHandler::post` 把它投递到主线程执行 `BattleMatch.receive()`；
- `BattleMatch` 通过 `updateState(nextState, shouldNotify)` 统一保存状态；服务端消息和本机阵亡会回调 `GameActivity.renderBattle(state)` 刷新顶部状态条，普通本机报分只更新记录；
- 一旦进入 `PLAYING` 且 `game == null`，`renderBattle()` 才调用 `startRound()` 创建游戏画布开打；
- 进入终态（`FINISHED` / `OPPONENT_LEFT` / `DISCONNECTED`）时，停掉 `BaseGame` 并弹出联机结算框。

### 4.2 双人联机完整交互时序（玩家 A 先到，玩家 B 后到）

涉及类：[BattleClient.java](../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/network/BattleClient.java) ↔ [BattleServer.java](../AircraftWar2026/server/src/main/java/edu/hitsz/aircraftwar/server/BattleServer.java) + [BattleRoom.java](../AircraftWar2026/server/src/main/java/edu/hitsz/aircraftwar/server/BattleRoom.java) + [BattleMessage.java](../AircraftWar2026/protocol/src/main/java/edu/hitsz/aircraftwar/net/BattleMessage.java)。

```mermaid
sequenceDiagram
    participant A as 手机 A（GameActivity + BattleMatch）
    participant S as 服务端（BattleServer + BattleRoom）
    participant B as 手机 B（GameActivity + BattleMatch）

    A->>S: TCP 连接 8888
    S->>S: join(A)：waiting 为空，记 waiting = A
    S-->>A: {"type":"WAITING"}（显示等待对手）

    B->>S: TCP 连接 8888
    S->>S: join(B)：取出 waiting(A)，new BattleRoom(A, B)，waiting = null
    S-->>A: {"type":"START"}
    S-->>B: {"type":"START"}
    Note over A,B: 双方 renderBattle() 看到 PLAYING，各自调用 startRound() 开打

    A->>S: {"type":"SCORE","score":30}（分数变化时才发）
    S-->>B: {"type":"OPPONENT","opponentScore":30,"opponentFinished":false}
    Note over B: 顶部状态栏更新为“对手分数：30”

    A->>S: {"type":"DEAD","score":45}（A 血量归零）
    Note over A: 切为 LOCAL_FINISHED，显示“本局已结束，等待对手…”
    S-->>B: {"type":"OPPONENT","opponentScore":45,"opponentFinished":true}
    Note over B: 顶部显示“对手已阵亡，最终 45 分”，B 继续打

    B->>S: {"type":"DEAD","score":60}（B 血量归零）
    S->>S: first.isDead && second.isDead -> 结算
    S-->>A: {"type":"RESULT","score":45,"opponentScore":60,"outcome":"LOSS"}
    S-->>B: {"type":"RESULT","score":60,"opponentScore":45,"outcome":"WIN"}
    Note over A,B: 各自弹出胜负结算框，可点“保存成绩”写入本地普通榜
```

### 4.3 联机里的三个关键细节

1. **网络协议是“每行一条 JSON”**：`BattleClient` 和 `BattleServer.Peer` 发送时都调用 `Json.encode(msg)` + `newLine()` + `flush()`，接收端用 `BufferedReader.readLine()` 逐行拆包，避免 TCP 粘包问题。
2. **只发变化的分数**：`GameActivity.handleGameMessage()` 每帧事件都会调 `battle.reportScore(score, gameOver)`，但 `BattleMatch` 会过滤掉分数没变且未阵亡的帧，只在分数上涨或阵亡时才发网络包。
3. **中途掉线不卡死**：如果一方在结算前退出或断网，服务端的读循环结束并在 `finally` 中调用 `leave(peer)`；如果还在排队则清空 `waiting`，如果已进房间则 `BattleRoom.leave()` 标记结束并向对手发 `OPPONENT_LEFT`，对手手机立刻弹窗结束对局。

---

## 5. 排行榜闭环：本地 SQLite 与云端 HTTP 怎么打通

无论单机局还是联机局，结算时点 **保存成绩** 都会把本局数据送进本地排行榜；之后随时可以从云榜页面挑选本地记录上传到服务器。两套排行榜特意用同一份 `roundId`（UUID）做去重主键，避免同一局成绩被反复保存或反复上传。

### 5.1 本地排行榜：从结算弹窗到 SQLite 落盘

涉及类：[RankActivity.java](../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/RankActivity.java)、[RankEntryDialog.java](../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/rank/RankEntryDialog.java)、[SQLiteRankDao.java](../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/rank/SQLiteRankDao.java)、[RankAdapter.java](../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/rank/RankAdapter.java)。

1. **带着成绩进入**：`GameActivity.saveResult(score)` 把 `difficulty`、`score` 和本局 `roundId` 放进 `Intent` 跳转 `RankActivity`。如果是从主菜单直接进来，则没有 `score`，只展示榜单。
2. **异步读库展示**：`RankActivity.onCreate()` 创建 `RankAdapter` 绑定 `ListView`，并在全局单线程队列 `DATABASE_QUEUE` 上执行 `dao.list(difficulty)`，按 `score DESC, played_at ASC, _id ASC` 查询 `rank.db` 中的 `rank_entries` 表。快速切换三个难度标签时，用自增 `queryVersion` 丢弃过期的旧查询结果。
3. **输入姓名并保存**：如果带着待保存成绩进入（或用户点了底部「添加记录」），弹出 `RankEntryDialog` 校验姓名非空（最多 20 字）和分数非负。点保存后，`saveChange()` 禁用按钮防止连点，并在 `DATABASE_QUEUE` 里**连续执行写入和重查**：
   - `SQLiteRankDao.save()` 使用 `INSERT ... ON CONFLICT (round_id) DO NOTHING`，即便旋转屏幕导致重试，同一局也只会存一条；
   - 查出最新排序列表后，通过 `mainHandler.post()` 回到主线程交给 `adapter.replaceRecords(records)`，第一名自动套用金色边框样式 `rank_leader`。
4. **删除记录**：点每行的删除按钮会先弹二次确认框，确认后同样走 `saveChange(() -> dao.delete(id), ...)` 删库并刷新。

### 5.2 云排行榜：从本地选记录到服务端持久化

涉及类：[CloudRankActivity.java](../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/CloudRankActivity.java)、[CloudRankClient.java](../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/network/CloudRankClient.java) ↔ [RankHttpServer.java](../AircraftWar2026/server/src/main/java/edu/hitsz/aircraftwar/server/RankHttpServer.java) + [CloudRanks.java](../AircraftWar2026/server/src/main/java/edu/hitsz/aircraftwar/server/CloudRanks.java)。

```mermaid
flowchart LR
    subgraph Phone["手机端（CloudRankActivity）"]
        UI["复用 activity_rank.xml + RankAdapter"]
        LocalDB["SQLiteRankDao（读本地成绩供挑选）"]
        HttpClient["CloudRankClient（HttpURLConnection）"]
        UI -->|点上传先查本地| LocalDB
        LocalDB -->|弹窗选定一条| HttpClient
        UI -->|切难度 / 点刷新| HttpClient
    end

    subgraph PC["服务端（RankHttpServer :8080）"]
        Router["/api/ranks 路由分发（GET / POST）"]
        CloudDB["CloudRanks -> server-data/cloud-rank.db"]
        Router --> CloudDB
    end

    HttpClient -->|"GET /api/ranks?difficulty=NORMAL"| Router
    Router -->|"200 JSON CloudScore[]（前 20 名）"| HttpClient
    HttpClient -->|"POST /api/ranks（ScoreSubmission JSON）"| Router
    Router -->|"201 新增 / 200 同局已存在"| HttpClient
```

有三个设计亮点串在一起看会很清楚：

- **布局与适配器复用**：`CloudRankActivity` 直接加载和本地榜一模一样的 [activity_rank.xml](../AircraftWar2026/app/src/main/res/layout/activity_rank.xml)，只做了三处调整：显示顶部「刷新」按钮、隐藏删除列（给 `RankAdapter` 传 `onDelete = null`）、把底部按钮文案改成「上传本地成绩」。
- **查榜与上传共用一个路径 `/api/ranks`**：服务端 [RankHttpServer.java](../AircraftWar2026/server/src/main/java/edu/hitsz/aircraftwar/server/RankHttpServer.java) 按 HTTP 方法分流——`GET` 校验 `?difficulty=` 参数后查 `cloud_scores` 前 20 名返回；`POST` 限制请求体不超过 4096 字节，解析 `ScoreSubmission` 并校验 UUID 格式的 `roundId`、难度、1~20 字姓名和非负分数，按 `round_id` 去重写入 `server-data/cloud-rank.db`。
- **上传自动闭环**：手机端上传拿到 `2xx` 后，弹 Toast 提示“已上传到云榜”，紧接着自动调用一次 `loadRanking()` 拉取最新云榜，立刻看到自己的新排名。

---

## 6. 一分钟回顾：跟着一位玩家走完整个项目

假设你现在启动服务端 `./gradlew :server:run`，再打开手机 App：

1. **启动**：`MainActivity` 亮起，从 `SharedPreferences` 恢复音乐开关。
2. **单机开打**：点「普通」→ `Intent` 带难度和声音设置跳到 `GameActivity` → `startRound()` 创建 `BaseGame` 与 `GameSession`。
3. **渲染与对战**：`BaseGame` 的游戏线程每 40ms 推进一帧，把逻辑坐标 `512 × 768` 等比映射到屏幕画出 7 层画面；你的手指拖动被逆算回逻辑坐标控制英雄机；每帧事件经 `Handler` 回到主线程交给 `GameAudio` 播音乐和音效。
4. **本地存分**：阵亡后点「保存成绩」→ 跳到 `RankActivity` 填名字 → `DATABASE_QUEUE` 写入 `rank.db` 并以 `round_id` 防重 → `RankAdapter` 刷新列表。
5. **双人联机**：回主菜单点「双人联机」→ `ServerAddressDialog` 确认主机地址 → `BattleClient` 连 `8888` 端口 → `BattleServer` 凑齐两人开 `BattleRoom` → 双方收到 `START` 同时开打并互传分数 → 双方都阵亡后收到 `RESULT` 判胜负。
6. **上传云榜**：回主菜单点「云排行榜」→ `CloudRankActivity` 调 `GET /api/ranks` 查榜 → 点「上传本地成绩」从本地 `rank.db` 选一条记录 → `POST /api/ranks` 写入服务端 `cloud-rank.db` → 自动刷新上榜。

### 延伸阅读（按需要回头查逐行细节）

- 想细看画布缩放、触摸换算和锁机制 → [实验二 · 从桌面迁移到 Android](tasks/task-02-android-migration.md)
- 想细看难度菜单、`MediaPlayer` / `SoundPool` 和音频焦点 → [实验三 · 难度界面、游戏音频与结算](tasks/task-03-interface-and-audio.md)
- 想细看 SQLite 建表、防乱序和 `ListView` 复用 → [实验四 · 本地排行榜与 SQLite](tasks/task-04-rank-and-sqlite.md)
- 想细看服务端与客户端网络源码逐行注释 → [实验五 · 双人联机与云排行榜](tasks/task-05-network-battle.md)
- 想细看旋转子弹、冰冻/减速贴图和战斗特效 → [实验六 · 弹道与战斗特效](tasks/task-06-combat-visuals.md)

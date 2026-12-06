# 实验五 · 双人联机与云排行榜

## 先玩一遍，再读代码

先在电脑上启动 Java 服务端，再用两台模拟器打开游戏。让甲先点「双人联机」，看到等待提示后，再让乙加入。两人开局后，试着让甲打一架敌机，看看乙的屏幕上有没有出现新的对手分数。等两人都阵亡，再看两边的结算。

接着在甲的设备上把这一局保存到本地榜，再打开「云排行榜」上传它。用乙的设备查同一难度，就能看到甲的成绩。

实验五就做这两件事。**对战要在游戏进行中不断传分数，云榜要让多台设备查到同一份已保存的成绩。** 如果还不清楚游戏页怎么启动、游戏线程怎么把分数交回页面，可以先回看[实验二](task-02-android-migration.md)。

## 实现概览

下面一直用同一局做例子。甲先加入并打到 30 分，乙打到 50 分。甲先阵亡，乙后来也阵亡。结束后，甲把这局 30 分保存并上传，乙打开普通云榜就能看见这条记录。分数是用来讲解代码的示例。

| 先确认 | 在这个实验中是什么意思 |
| --- | --- |
| 客户端 | 两台运行飞机大战的设备。它们都往同一台电脑连接。 |
| 服务端 | 电脑上单独启动的 Java 程序，负责配对、转发分数、结算和保存云榜。 |
| 地址和端口 | 地址决定连哪台电脑，端口决定找电脑上的哪项服务。模拟器访问本机服务端时，地址填 `10.0.2.2`。对战使用 `8888`，云榜使用 `8080`。 |

代码分在三个 Gradle 模块。`app` 跑在手机或模拟器上。`server` 跑在电脑上，可以单独启动。`protocol` 放双方共用的约定，例如一条「得分」消息有哪些字段。 [settings.gradle.kts](../../AircraftWar2026/settings.gradle.kts) · [NetworkConfig.java](../../AircraftWar2026/protocol/src/main/java/edu/hitsz/aircraftwar/net/NetworkConfig.java)

## 1. 点「连接」以后，手机怎么找到服务端？

电脑上执行 `./gradlew :server:run` 后，Java 从 `GameServer.main()` 开始做事。它准备云榜数据库和两个网络服务。下面是启动后实际运行的几行。 [GameServer.java](../../AircraftWar2026/server/src/main/java/edu/hitsz/aircraftwar/server/GameServer.java)

```java
http.start();
System.out.printf("Battle TCP port %d, ranking HTTP port %d%n", battle.port(), http.port());
battle.serve();
```

`http.start()` 开始接收云榜请求。`battle.serve()` 留在对战接待循环里，等手机连进来。终端打印端口后会继续运行，因为服务端还要接收后面的连接。

手机上点「双人联机」时，执行的是 `MainActivity` 给按钮登记的这段代码。 [MainActivity.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/MainActivity.java)

```java
findViewById(R.id.play_online).setOnClickListener(view ->
        ServerAddressDialog.show(this, R.string.online_battle, host ->
                startActivity(GameActivity.createBattleIntent(this, host, MusicSettings.isEnabled(this)))));
```

这里有两处 `->`，分别在两个时刻执行：

1. **点「双人联机」**时，Android 把被点的控件传给 `view`，箭头后面的代码打开地址弹窗。
2. **在弹窗里点「连接」**时，弹窗先检查你填的地址，再把它传给第二个箭头前面的 `host`。例如 `host` 是 `10.0.2.2`，就把这个地址和当前音乐设置放进 `Intent`，打开普通难度的联机游戏页。 [ServerAddressDialog.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/ServerAddressDialog.java) · [GameActivity.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/GameActivity.java)

游戏页的 `startBattle()` 创建 `BattleMatch` 并连接。`BattleMatch` 记住这一局联机到了哪一步，`BattleClient` 负责真正的联网。下面是 `BattleClient.connect()`。 [BattleMatch.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/network/BattleMatch.java) · [BattleClient.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/network/BattleClient.java)

```java
void connect(String host) {
    reader.execute(() -> readMessages(host));
}
```

`reader.execute(...)` 把任务交给后台线程。那条线程才会在 `readMessages()` 中用 `Socket` 打开到 `host:8888` 的连接。`Socket` 可以理解为程序读写这条网络连接用的对象。它最长等待约 5 秒建立连接，连上后会继续等服务端的消息。等待网络时，Android 主线程还可以响应返回按钮。

## 2. 甲为什么先等，乙一进来就会开局？

服务端的 `ServerSocket` 在 `8888` 等待新连接。`accept()` 接到一个客户端后，给它一个独立的 `Socket`。`BattleServer` 把该连接交给后台线程去处理，后台线程会调用下面的 `join()`。 [BattleServer.java](../../AircraftWar2026/server/src/main/java/edu/hitsz/aircraftwar/server/BattleServer.java)

```java
private synchronized void join(Peer peer) {
    if (waiting == null) {
        if (peer.send(BattleMessage.signal(BattleMessage.Type.WAITING))) {
            waiting = peer;
        }
        return;
    }
    BattleRoom room = new BattleRoom(waiting, peer);
    waiting = null;
    room.start();
}
```

- 甲先来，`waiting` 为空。发出 `WAITING` 后，服务端记住甲的连接。`Peer` 就是服务端用来保存一位玩家连接的对象。
- 乙随后连接，`waiting` 已经是甲。于是拿甲和乙创建一个 `BattleRoom`，清空 `waiting`。房间会把两人的连接登记进来，再分别发出 `START`。 [BattleRoom.java](../../AircraftWar2026/server/src/main/java/edu/hitsz/aircraftwar/server/BattleRoom.java)
- `synchronized` 让两个连接线程轮流进这个方法。否则它们可能同时看到 `waiting` 为空，各自以为自己是第一个。清空以后，后来的玩家可以继续配对到其他房间。

手机收到 `WAITING` 时显示等待，收到 `START` 才进入对战。`BattleMatch.receive()` 中连续的几行是这样的。 [BattleMatch.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/network/BattleMatch.java)

```java
case WAITING -> publish(Phase.WAITING, 0, 0, false);
case START -> publish(Phase.PLAYING, 0, 0, false);
case OPPONENT -> publish(state.phase(), state.score(), message.opponentScore(),
        message.opponentFinished());
```

这里 `case … ->` 是 `switch` 的分支，可以读作「收到左边这种消息，就做右边的事」。`Phase` 是当前所处阶段。收到 `START` 后，`publish()` 把阶段更新成 `PLAYING`，随后通知 `GameActivity.renderBattle()` 更新页面。游戏页面看到阶段是 `PLAYING`，而且还没建 `BaseGame`，才调用实验二的 `startRound()`。 [GameActivity.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/GameActivity.java)

### 后台收到消息，怎么轮到页面更新？

游戏页创建 `BattleMatch` 时传了两个方法。 [GameActivity.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/GameActivity.java)

```java
battle = new BattleMatch(gameHandler::post, this::renderBattle);
battle.connect(host);
```

`::` 表示把方法交过去，等需要时再调用。`gameHandler::post` 给 `BattleMatch` 一个办法，把任务排给主线程处理。`this::renderBattle` 告诉它，状态变了就调用当前游戏页的 `renderBattle()`。在 `BattleMatch` 的构造方法里，`message -> mainThread.execute(() -> receive(message))` 把收到的消息交给主线程处理。这样，网络线程可以等消息，主线程可以安全地改屏幕上的文字。 [BattleMatch.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/network/BattleMatch.java)

## 3. 甲从 20 分变成 30 分，乙怎么马上看到？

先回忆实验二。一轮里发生游戏事件时，`BaseGame.run()` 把这些事件和当前分数交给 `Handler`。联机页在主线程的 `handleGameMessage()` 里收到这份数据。如果这一局有 `battle`，就把本机分数交给它。 [BaseGame.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/BaseGame.java) · [GameActivity.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/GameActivity.java)

```java
boolean gameOver = frame.events().contains(GameEvent.GAME_OVER);
if (battle != null) {
    battle.reportScore(frame.score(), gameOver);
} else if (gameOver) {
    finalScore = frame.score();
    showResult();
}
```

甲击毁一架普通敌机，分数从 20 变成 30。`reportScore(30, false)` 会发送 `SCORE`。这里发的是**目前总分 30**。同一分数的普通更新会被跳过，少送重复消息。若甲阵亡，即使分数还停在 30，也会发 `DEAD`，让服务端知道人已经阵亡。 [BattleMatch.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/network/BattleMatch.java) · [BattleMessage.java](../../AircraftWar2026/protocol/src/main/java/edu/hitsz/aircraftwar/net/BattleMessage.java)

### 分数怎样从 Java 对象变成网络消息？

直接发送的是一行文本。`JSON` 就是一种用文本写字段和值的格式。例如甲的得分消息里会出现 `"type":"SCORE"` 和 `"score":30`。`BattleClient.send()` 把写入工作排给另一个后台线程，所以读消息的线程可以继续等服务端的回复。下面是 `writeMessage()` 的关键三行。 [BattleClient.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/network/BattleClient.java)

```java
output.write(Json.encode(message));
output.newLine();
output.flush();
```

1. `Json.encode()` 用 Gson 把 Java 消息对象变成 JSON 文本。
2. `newLine()` 加一个换行。TCP 连续传的是字节，两端约定**一行是一条消息**，接收方才能用 `readLine()` 分清每条消息。
3. `flush()` 把缓冲区里刚写好的内容交给连接发送。对方读到一整行，再用 `Json.decode()` 还原成 `BattleMessage`。 [Json.java](../../AircraftWar2026/protocol/src/main/java/edu/hitsz/aircraftwar/net/Json.java) · [BattleServer.java](../../AircraftWar2026/server/src/main/java/edu/hitsz/aircraftwar/server/BattleServer.java)

服务端根据这条消息来自哪个连接，知道是甲得了 30 分。房间更新甲的纪录，再给乙发一条 `OPPONENT`，把 `30` 放在乙视角里的 `opponentScore` 字段。乙的 `BattleMatch` 更新对手分数，`renderBattle()` 改掉屏幕顶部的文字。以后甲再涨分，双方沿用已经打开的连接收发。这个持续使用的连接就是**长连接**。 [BattleRoom.java](../../AircraftWar2026/server/src/main/java/edu/hitsz/aircraftwar/server/BattleRoom.java) · [GameActivity.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/GameActivity.java)

## 4. 为什么甲阵亡了，游戏还没结算？

`BattleRoom` 手里有两位玩家各自的分数和阵亡状态。下面是 `receive()` 更新这些信息后的判断。 [BattleRoom.java](../../AircraftWar2026/server/src/main/java/edu/hitsz/aircraftwar/server/BattleRoom.java)

```java
player.score = message.score();
player.isDead = isDeath;
if (first.isDead && second.isDead) {
    isFinished = true;
    first.peer.send(BattleMessage.result(first.score, second.score));
    second.peer.send(BattleMessage.result(second.score, first.score));
} else {
    opponent.peer.send(BattleMessage.opponent(player.score, player.isDead));
}
```

| 发生的事 | 服务端怎么判断 | 两边看到什么 |
| --- | --- | --- |
| 甲带着 30 分阵亡 | 甲的 `isDead` 为真，乙的仍为假。`&&` 要求两边都为真，还不能结算。 | 甲停在「已阵亡，等待对手结束」。乙继续玩，也能看到甲已阵亡。 |
| 乙继续打到 50 分 | 乙发 `SCORE`，房间继续向甲转发。 | 甲虽然停下了自己的游戏，也能看到乙的分数变化。 |
| 乙带着 50 分阵亡 | 两个 `isDead` 都为真。房间标记结束，给双方各发一条 `RESULT`。 | 甲看到「自己 30，对手 50」并判负，乙看到「自己 50，对手 30」并判胜。同分会判平局。 |

两条结算消息互换了分数的顺序，因为第一项总是收消息的玩家自己的分。房间的 `receive()` 也用 `synchronized`，让两人的更新按顺序处理。一旦 `isFinished` 已经为真，后来进来的更新会直接返回。 [BattleRoom.java](../../AircraftWar2026/server/src/main/java/edu/hitsz/aircraftwar/server/BattleRoom.java) · [BattleMessage.java](../../AircraftWar2026/protocol/src/main/java/edu/hitsz/aircraftwar/net/BattleMessage.java)

甲如果在结算前直接返回主菜单，`GameActivity.onDestroy()` 会关闭联机连接。服务端读到连接结束后进行清理，房间向乙发出 `OPPONENT_LEFT`，乙看到「本局中止」。这是另一条流程。**本机阵亡会继续等，提前离开会结束连接。** [GameActivity.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/GameActivity.java) · [BattleServer.java](../../AircraftWar2026/server/src/main/java/edu/hitsz/aircraftwar/server/BattleServer.java)

## 5. 把甲的 30 分上传，乙怎么能查到？

### 先从甲的手机里选一条本地成绩

对战结算后，甲点「记录成绩」，进入实验四的本地排行榜，输入名字「甲」并保存。现在这条普通难度的 30 分只保存在甲的本地 SQLite 数据库里。它有自己的 `roundId`，可以把它理解为这一局的编号。 [GameActivity.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/GameActivity.java) · [实验四的本地保存流程](task-04-rank-and-sqlite.md#实现概览)

甲回主菜单，打开「云排行榜」，选「普通」，再点「上传本地成绩」。`CloudRankActivity.pickLocalScore()` 从本地表中取出普通难度的记录，弹窗让甲选一条。甲选中「甲 · 30 分」，才进入 `uploadScore()`。 [CloudRankActivity.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/CloudRankActivity.java)

```java
private void uploadScore(Difficulty mode, RankEntry entry) {
    runRequest(() -> {
        client.upload(new ScoreSubmission(entry.roundId(), mode.name(), entry.name(), entry.score()));
        return null;
    }, unused -> {
        toast(R.string.cloud_uploaded);
        loadRanking();
    }, () -> toast(R.string.cloud_upload_failed));
}
```

`runRequest()` 收到三段「之后要做的事」。第一段交给后台线程，打包局编号、难度 `NORMAL`、姓名和分数，发送给服务端。第二段是成功后交回主线程做的事，显示上传成功，再查询最新榜单。第三段在失败后显示错误。`unused` 是成功回调接到的返回值，这次上传工作完成后只需刷新页面，因此前面的任务返回 `null`。

假设甲这一局的 `roundId` 是下面这个编号，手机发出的 JSON 会带上这四个字段。`score` 的 `30` 是数字，姓名和难度是文字。 [ScoreSubmission.java](../../AircraftWar2026/protocol/src/main/java/edu/hitsz/aircraftwar/net/ScoreSubmission.java)

```json
{"roundId":"9b48eac5-0d5b-4c9e-9075-43f344f629bf","difficulty":"NORMAL","name":"甲","score":30}
```

### 服务端怎么收，重复点击为什么只有一条？

云榜用 **HTTP 请求和响应**。甲的 `CloudRankClient.upload()` 发出 `POST /api/ranks`，地址端口是 `8080`，请求正文装着选中的成绩。服务端的 `RankHttpServer` 收到 `POST` 后调用 `acceptScore()`，下面是读出正文后的几行。 [CloudRankClient.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/network/CloudRankClient.java) · [RankHttpServer.java](../../AircraftWar2026/server/src/main/java/edu/hitsz/aircraftwar/server/RankHttpServer.java)

```java
ScoreSubmission score = Json.decode(new String(body, StandardCharsets.UTF_8), ScoreSubmission.class);
boolean isNew = ranks.save(score);
reply(exchange, isNew ? 201 : 200, Map.of("created", isNew));
```

`ranks.save()` 会校验难度、分数、名字和局编号，然后写进**服务端自己的** SQLite 文件 `server-data/cloud-rank.db`。`round_id` 是主键，同一个局编号只能有一条。SQL 中的 `ON CONFLICT (round_id) DO NOTHING` 表示已有这条编号时保留原记录。第一次保存成功返回 `201`，重复上传返回 `200`。客户端收到这两种状态都会走成功回调，榜上仍只有一条。 [CloudRanks.java](../../AircraftWar2026/server/src/main/java/edu/hitsz/aircraftwar/server/CloudRanks.java) · [RankHttpServer.java](../../AircraftWar2026/server/src/main/java/edu/hitsz/aircraftwar/server/RankHttpServer.java)

### 乙打开普通榜以后，查的是哪份数据？

乙选「普通」并点刷新，`loadRanking()` 让 `CloudRankClient.list("NORMAL")` 发出 `GET /api/ranks?difficulty=NORMAL`。服务端看到 `GET` 就查询自己的榜单。下面截取的是 `CloudRanks.list()` 里的 SQL。 [CloudRankClient.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/network/CloudRankClient.java) · [CloudRanks.java](../../AircraftWar2026/server/src/main/java/edu/hitsz/aircraftwar/server/CloudRanks.java)

```sql
SELECT rowid, name, score, played_at FROM cloud_scores
WHERE difficulty = ?
ORDER BY score DESC, played_at ASC, rowid ASC
LIMIT 20
```

`?` 是留给条件值的位置。Java 用 `query.setString(1, …)` 把第一个 `?` 和请求里的 `NORMAL` 绑在一起，所以查出来的都是普通难度的成绩。`DESC` 让分数从高到低排，同分时优先显示服务端先收到的记录。服务端只取前 20 条，把查到的列表变成 JSON 返回。乙收到列表后，`finishRequest()` 调用 `runOnUiThread()`，再更新页面上的排行榜。只要甲的 30 分在普通榜前 20，乙就能看到。 [CloudRankActivity.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/CloudRankActivity.java)

## 验收时怎么讲开发思路

可以先用自己的话讲一遍：

> 对战中，对手得分时我需要马上知道，所以两台手机各开一条 TCP 长连接，服务端收到分数就转发。云榜只有在上传、打开或刷新榜单时才需要交换数据，所以用 HTTP，上传走 POST，查询走 GET。成绩保存到服务端的 SQLite 里，两台设备查的是同一份榜单。

| 老师问什么 | 指给老师看哪里 |
| --- | --- |
| 第一台为什么等？第二台怎么让双方开局？ | `BattleServer.join()` 的 `waiting`，再看 `BattleRoom.start()` 怎样发送 `START`。 |
| 为什么加一行 `newLine()`？ | `BattleClient.writeMessage()` 写入一整条 JSON 后加换行，服务端用 `readLine()` 读一整条。 |
| 为什么先阵亡的一方还能看到对手涨分？ | `BattleRoom.receive()`。只死一方时继续转发，双方都死才发两条不同视角的 `RESULT`。 |
| 网络线程怎么改界面？ | 对战的 `gameHandler::post` 把任务交给主线程，云榜的 `finishRequest()` 用 `runOnUiThread()`。 |
| 云端怎么避免重复上榜？ | `CloudRanks.save()` 以 `round_id` 为主键。重复提交同一局时保持原记录。 |
| 两台设备是不是在同一张地图上飞？ | `startRound()` 各自创建一份 `GameSession`。服务端保存双方的分数和阵亡状态，比赛画面由各自的客户端更新。 |

如果老师问工程配置，`app` 和 `server` 都依赖 `protocol`，共用消息和端口定义。手机应用在清单里声明 `INTERNET` 权限，并允许实验环境使用明文 HTTP。电脑端用 JDBC 操作云榜 SQLite，Android 的本地榜继续用系统 SQLite。 [AndroidManifest.xml](../../AircraftWar2026/app/src/main/AndroidManifest.xml) · [server/build.gradle.kts](../../AircraftWar2026/server/build.gradle.kts) · [protocol/build.gradle.kts](../../AircraftWar2026/protocol/build.gradle.kts)

## 运行与验证

1. 在 `AircraftWar2026` 工程目录，用 JDK 17 或以上启动服务端。保留这个窗口，直到演示结束。

   ```sh
   ./gradlew :server:run
   ```

   看到 `Battle TCP port 8888, ranking HTTP port 8080` 就可以连接。也可以运行 `./gradlew :server:installDist` 生成独立启动脚本，在 `server/build/install/server/bin/server` 找到它。
2. 用 Android Studio 把 `app` 运行到两台模拟器。两边在「双人联机」填写 `10.0.2.2`。先让第一台等待，再让第二台加入。若用真机，填运行服务端的电脑在同一 Wi-Fi 下的局域网 IP，并确认能访问两个端口。
3. 先让甲打出非零分数，再让甲阵亡，观察乙继续得分。最后让乙也阵亡，核对两边的自己和对手分数是否互换。提前返回可单独验证中止提示。
4. 甲在结算页保存分数，去「云排行榜」选普通难度并上传。乙在同难度刷新，查找甲的名字。可重复上传，确认榜上只有一条相同的对局成绩。
5. 运行 `./gradlew :server:test :app:testDebugUnitTest :app:lintDebug :app:assembleDebug`。服务端测试覆盖双方阵亡、房间互相独立、提前断线、云榜排序和去重。连接模拟器后可用 `./gradlew :app:connectedDebugAndroidTest` 验证 Android 端本地数据等功能。 [BattleServerTest.java](../../AircraftWar2026/server/src/test/java/edu/hitsz/aircraftwar/server/BattleServerTest.java) · [RankHttpServerTest.java](../../AircraftWar2026/server/src/test/java/edu/hitsz/aircraftwar/server/RankHttpServerTest.java)

### 实际验证过什么

- 实验五完成时，用两台 API 36 模拟器连接本机 Java 服务端，验证了等待、开局、对手分数从 0 更新到非零及双方结算。一次对局分别显示 110∶0 和 0∶110。第一台上传 110 分后，第二台在普通云榜查到了记录。
- 后续验收彩排再次用双模拟器核对。两边分别显示 130∶0 和 0∶130，另一台也查到了本次彩排上传的成绩。
- 本次整理复习文档时，重新运行了 4 项服务端测试和 14 项 Android 单元测试，构建和 Lint 检查也通过。
- 服务端测试验证了重启后数据仍在、同一局重复上传和不同难度单独排序。真机局域网互连仍待实测。

### 出问题时先检查哪一段

- **两台都连不上**。确认服务端已经显示端口。模拟器填写 `10.0.2.2`，手机里的 `localhost` 指手机自己。对战相关日志用 `AircraftWarBattle` 筛选。
- **一台显示等待**。先查另一台是否已经连到同一地址。第一位等待者收到 `WAITING` 后，服务端还要等下一位才发 `START`。
- **云榜看不到已保存的成绩**。确认第一台在对应难度点了「上传本地成绩」，第二台也选择相同难度并刷新。失败时可以用 `AircraftWarCloud` 筛选日志。
- **切后台或离开后对战中止**。开发联调时曾遇到后台切换后连接断开。页面会提示中止，可以回到主菜单重新配对。

## 小结

合上文档后，试着沿着两件事讲一遍。**甲得 30 分时，消息怎么到乙的屏幕？甲上传 30 分时，记录怎么到乙的榜单？** 分别讲清是谁发的、服务端做了什么、哪一段代码让页面看到结果，就能把实验五的两条流程串起来。

# 实验五 · 双人联机与云排行榜

## 任务概述

在手机端加入「双人联机」和「云排行榜」。两台设备连到同一个 Java 服务端即可配对。对战沿用普通难度，双方各自操纵英雄机。得分变化会立即发给对方。一人阵亡后还能看到对手的分数，双方都阵亡时才收到服务端的最终分数和胜负。

云排行榜提供简单、普通、困难三份榜单。玩家可以选择一条已保存的本地成绩上传。其他设备刷新同一难度即可查到这条记录。

## 关键概念

- **客户端、服务端和端口**。手机是客户端，运行 Java 程序的电脑是服务端。IP 或域名指定哪台电脑，端口指定这台电脑上的哪个服务。本实验默认用 TCP 8888 进行对战，用 HTTP 8080 查询和上传成绩。
- **TCP 长连接**。连接建立后，可以反复收发数据，服务端也可以主动推送。TCP 传输的是连续字节，代码约定每行一个 JSON 对象，用换行表示一条消息结束。
- **HTTP 请求与响应**。客户端需要数据时发送请求，服务端处理后返回状态码和结果。这里用 `GET` 读取榜单，用 `POST` 上传成绩。
- **JSON**。一种用文本传递数据的格式。比如 `{"type":"SCORE","score":30}` 表示本机目前累积了 30 分。Gson 在 Java 对象和 JSON 文本之间转换，手机和服务端复用同一套消息类型。
- **客户端线程**。建立连接和等待数据可能要花时间，所以都由后台线程负责。Android 上需要改界面时，后台线程把动作送回主线程。

## 实现概览

假设甲、乙分别打开「双人联机」。甲先连上后会看到等待提示。乙连上时，服务端将他们放进同一局并发出 `START`。甲由 20 分涨到 30 分时，客户端发出现在的总分 30，服务端把它转发给乙。甲先阵亡时，乙仍可继续得分。到乙也阵亡，服务端才向两台设备发出各自视角的结算。

对局成绩可以按实验四的方式保存到本机。从「云排行榜 → 普通 → 上传本地成绩」选择刚才记录的 30 分，手机会发 HTTP 请求。服务端将它写入自己的 SQLite 文件，下次查询或重启服务端后仍可读到。

| 代码位置 | 职责 |
| --- | --- |
| `app` | Android 界面、后台联网、现有游戏和本地成绩 |
| `protocol` | 两端共用的消息类型、JSON 转换和端口 |
| `server` | 可独立启动的 Java 程序，负责配对、结算和云榜存储 |

## 关键代码

以下片段来自当前源码，可通过链接查看完整方法。

### 1. 服务端如何让两位玩家开局

每次 TCP 连接建立时，`BattleServer` 为客户端安排后台任务，由任务调用 `join()`。 [BattleServer.java](../../AircraftWar2026/server/src/main/java/edu/hitsz/aircraftwar/server/BattleServer.java)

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

- `waiting` 只保存一个等待者。第一次有人进来时，服务端先确认能发出 `WAITING` 再记录连接。
- 第二个连接进来时，创建一个包含两人的 `BattleRoom`。清空 `waiting` 后，下一批玩家就会进入新的房间。`room.start()` 将同一个开局信号发给本房间的两人。
- `synchronized` 表示同一时刻只有一个线程可以进入这段逻辑。两人几乎同时连接时，先执行的线程设置 `waiting`，后执行的线程才能取到它。

### 2. Android 如何把游戏分数写到连接上

游戏线程仍用实验三的 Handler 发送本帧事件和分数。主线程收到以后，如果是联机模式，会把它交给 `BattleMatch`。 [GameActivity.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/GameActivity.java)

```java
boolean gameOver = frame.events().contains(GameEvent.GAME_OVER);
if (battle != null) {
    battle.reportScore(frame.score(), gameOver);
} else if (gameOver) {
    finalScore = frame.score();
    showResult();
}
```

`gameOver` 是布尔值。联机时，`reportScore()` 会跳过重复分数，得分变化时发送 `SCORE`，阵亡时发送 `DEAD`，两种消息都携带当前**总分**。即使最后一帧仍然是 30 分，也必须把阵亡消息发出去。发送动作交给独立的写入线程。 [BattleMatch.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/network/BattleMatch.java)

```java
output.write(Json.encode(message));
output.newLine();
output.flush();
```

这三行来自 `BattleClient.writeMessage()`。`write()` 先写 JSON，`newLine()` 标出本条消息的结束，`flush()` 让缓冲区中的本条消息尽快发出。对端用 `readLine()` 读到一整条后才解析。客户端读消息后，也会通过传入的主线程执行器把状态更新送回页面。 [BattleClient.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/network/BattleClient.java)

### 3. 为什么先阵亡的人仍然能看见对手涨分

下面节选自 `BattleRoom.receive()`。进入这几行之前，服务端已检查消息类型和分数，并跳过了该玩家阵亡之后再发来的更新。 [BattleRoom.java](../../AircraftWar2026/server/src/main/java/edu/hitsz/aircraftwar/server/BattleRoom.java)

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

1. 甲先带着 30 分阵亡。第一个布尔值为真，乙的 `isDead` 仍为假，`&&` 条件尚未成立。此时乙收到甲的分数和阵亡状态，甲的连接仍可接收乙接下来的分数。
2. 乙此后带着 50 分阵亡。条件成立，房间只结算一次。服务端分别创建 `RESULT(30, 50)` 和 `RESULT(50, 30)`，并按分数确定各自的胜负。同分时返回平局。 [BattleMessage.java](../../AircraftWar2026/protocol/src/main/java/edu/hitsz/aircraftwar/net/BattleMessage.java)
3. 如果其中一人主动退出，服务端发出 `OPPONENT_LEFT`，对手看到中止提示。它与正常结算使用不同的消息。

### 4. 云榜如何发送并保存一条成绩

`CloudRankActivity` 会让用户从当前难度的本地成绩里选择一条。下面是取出这条记录并上传的代码。 [CloudRankActivity.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/CloudRankActivity.java)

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

- 第一个 lambda 是后台要做的事。它把这条成绩的局编号、难度、姓名和分数组成 `ScoreSubmission`，由 `CloudRankClient` 用 `HttpURLConnection` 发出 HTTP POST。这里没拿列表回来，所以任务返回 `null`。 [CloudRankClient.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/network/CloudRankClient.java)
- 第二个 lambda 在成功后运行。它提示用户上传完成，再用 GET 重新读取列表。第三个 lambda 是失败时的提示。
- `RankHttpServer` 接收 JSON，调用 `CloudRanks.save()` 插入记录。服务端的 `round_id` 是唯一的。同一个局编号重复上传时，`ON CONFLICT (round_id) DO NOTHING` 让数据库保留原来的记录。上传成功返回 201，已有记录重复上传返回 200，分数或难度不合法时返回 400。 [RankHttpServer.java](../../AircraftWar2026/server/src/main/java/edu/hitsz/aircraftwar/server/RankHttpServer.java)

下面是 `CloudRanks.list()` 执行的查询主体。参数占位符用 `setString()` 绑定，服务端只返回当前难度的前 20 名。 [CloudRanks.java](../../AircraftWar2026/server/src/main/java/edu/hitsz/aircraftwar/server/CloudRanks.java)

```java
try (var connection = open(); var query = connection.prepareStatement("""
        SELECT rowid, name, score, played_at FROM cloud_scores
        WHERE difficulty = ?
        ORDER BY score DESC, played_at ASC, rowid ASC
        LIMIT 20
        """)) {
    query.setString(1, requireDifficulty(difficulty));
    try (var cursor = query.executeQuery()) {
        while (cursor.next()) {
            result.add(new CloudScore(cursor.getLong(1), cursor.getString(2),
                    cursor.getInt(3), cursor.getLong(4)));
        }
    }
}
```

`var` 让编译器从右边推断变量类型，例如这里的 `query` 是 `PreparedStatement`，即可以在执行前绑定参数的 SQL 对象。Java JDBC 的结果列从 1 开始，实验四的 Android `Cursor` 从 0 开始。同分时先按**服务端收到记录的时间**排序，再按行编号稳定排序。手机端沿用实验四的列表适配器来显示查询结果。

## 运行与验证

1. 在项目目录 `AircraftWar2026` 用 JDK 17 或以上启动服务端。

   ```sh
   ./gradlew :server:run
   ```

   终端显示 TCP 8888 和 HTTP 8080 后保持运行。云榜文件默认在项目的 `server-data/cloud-rank.db`。也可以用 `./gradlew :server:installDist` 生成独立启动脚本，生成位置为 `server/build/install/server/bin/server`。

2. 用 Android Studio 运行 `app` 到两个模拟器。两边打开「双人联机」，服务器地址填 `10.0.2.2`。真机与电脑在同一 Wi-Fi 时填电脑的局域网 IP，并允许局域网访问上述两个端口。
3. 先连接一台，确认它显示等待。再连接另一台，确认两边进入普通难度。让一方得分后核对对手分数。一人阵亡时核对等待提示，另一人也阵亡后核对两边结算的分数和胜负。主动返回可验证对手收到中止提示。
4. 在结算页保存成绩，再从主菜单打开「云排行榜」。选中该成绩所属的难度，点「上传本地成绩」，选择对应记录。在另一台设备打开同一难度或点「刷新」，核对记录。重复选择同一局应只显示一条。
5. 运行 `./gradlew :server:test :app:testDebugUnitTest :app:lintDebug :app:assembleDebug`。连接设备后可运行 `./gradlew :app:connectedDebugAndroidTest` 回归本地排行榜。

模块设置之所以新增 `protocol` 和 `server`，是为了让服务端可独立运行，并复用同一份协议。Gson 负责 JSON 转换，SQLite JDBC 只随服务端分发，Android 本地榜继续使用系统 SQLite。应用增加 `INTERNET` 权限，并允许在实验网络上用明文 HTTP 访问由玩家输入的地址。 [Gson](https://github.com/google/gson/releases/tag/gson-parent-2.13.2) [SQLite JDBC](https://github.com/xerial/sqlite-jdbc/releases/tag/3.50.3.0)

如果连接不上，先查服务端是否监听，并检查地址。手机上的 `localhost` 指手机自己，模拟器使用 `10.0.2.2` 才能访问运行模拟器的电脑。Android Studio 的 Logcat 可以分别按 `AircraftWarBattle` 和 `AircraftWarCloud` 查对战和云榜错误。

## 本次验证结果

- 两台 API 36 模拟器连接本机 Java 17 服务端。一台先显示等待，第二台接入后双方开局。对手分数在对战中从 0 更新到非零。双方最终分别显示 110∶0 和 0∶110，对应胜负提示一致。
- 用第一台保存并上传 110 分，第二台在普通云榜查到了记录。通过服务端自动化测试验证了重启后持久化、同一局重复上传及不同难度分开排序。
- 服务端 4 项测试和 Android 7 项单元测试通过。本地 SQLite 的 3 项设备回归测试在两台模拟器上均通过，Android 构建与 Lint 通过。

一次后台切换联调出现了连接断开，页面正常显示对战中止。短暂切后台复测可以恢复，主动返回也能通知对手中止。断线后可回主菜单重新配对。真机局域网互连仍待实测。

## 小结

即时对战沿着「本帧分数 → TCP 消息 → 房间 → 对手界面」流动。云榜沿着「本地记录 → HTTP POST → 服务端 SQLite → HTTP GET」流动。两者都让网络工作在线程后台完成，更新界面的动作再交回主线程。

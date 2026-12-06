# 实验五 · 服务端 Java 源码逐行讲解

## 实现概览

这篇按 `AircraftWar2026/server/src/main/java/edu/hitsz/aircraftwar/server` 目录里的 **5 个 Java 文件**来讲，最后补上手机端和服务端共用的 `NetworkConfig.java`。建议在 Android Studio 左边打开源码，右边看讲解。表里的数字就是当前源码的行号，一条语句占了好几行时合在一起解释。空行和只用来收尾的花括号可以跳过。

打开源码可以先读类和方法前面的 `/** ... */`，这叫 Javadoc。类前的注释说明它负责什么。方法前的注释里，`@param` 说明调用者应该传什么，`@return` 说明调用者会拿到什么，`@throws` 说明遇到什么问题时会抛出异常。逐行表格中的行号已按带 Javadoc 的源码更新。

先记住电脑上只启动了**一个 Java 程序**。它同时提供两项服务：`8888` 等玩家联机，`8080` 接收上传和查询成绩的请求。

| 阅读顺序 | 先回答一个问题 |
| --- | --- |
| [1. GameServer.java](#1-gameserverjava) | 运行服务端后，从哪一行开始？ |
| [2. BattleServer.java](#2-battleserverjava) | 两个玩家是怎么连进来、被分进同一个房间的？ |
| [3. BattleRoom.java](#3-battleroomjava) | 房间收到分数后，什么时候转发、什么时候结算？ |
| [4. RankHttpServer.java](#4-rankhttpserverjava) | 收到一个云榜请求，怎么判断是查询还是上传？ |
| [5. CloudRanks.java](#5-cloudranksjava) | 一条成绩怎么写进 SQLite，之后又怎么查出来？ |
| [6. NetworkConfig.java](#6-networkconfigjava) | 手机和服务端怎么用上同一组端口和云榜路径？ |

手机端的入口只需要知道两件事：点「双人联机」会连服务端 `8888`，点「云排行榜」会访问 `8080`。下面用同一局做例子。甲先加入、拿到 30 分，乙拿到 50 分。双方结算后，甲把 30 分上传到普通云榜。 [手机菜单 MainActivity.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/MainActivity.java)

## 1. GameServer.java

这是**服务端的入口**。运行 `./gradlew :server:run` 时，Gradle 按配置找到这个类、运行它的 `main()`。 [GameServer.java](../../AircraftWar2026/server/src/main/java/edu/hitsz/aircraftwar/server/GameServer.java) · [server/build.gradle.kts](../../AircraftWar2026/server/build.gradle.kts)

### 1–16 行 · 文件开头

| 行 | 这行在做什么 |
| --- | --- |
| 1 | `package` 声明这个类在 `edu.hitsz.aircraftwar.server` 包里。包就是给一组 Java 类分的目录和命名空间。 |
| 3 | 引入两端共用的 `NetworkConfig`，后面要从它取默认端口。这个文件在[第 6 节](#6-networkconfigjava)逐行讲解。 |
| 5–7 | `IOException` 用来处理读写或关闭失败，`Files`、`Path` 分别用来操作文件目录和表示路径。 |
| 12–15 | `public final class GameServer` 定义入口类。`final` 表示这个类不能被继承。空的 `private` 构造方法把创建实例的入口留在类内部。这份程序从静态的 `main()` 启动。 |

### 23–37 行 · 把两个服务开起来

| 行 | 这行在做什么 |
| --- | --- |
| 23 | `main(String[] args)` 是 Java 进程的起点。`args` 保存启动时附带的参数。`static` 允许 Java 直接调用这个入口。`throws Exception` 让启动过程中没有处理的错误交给上层报告。 |
| 24 | 有第一个参数就把它转成整数，当对战端口。没传则用默认的 `8888`。问号这组写法可以读成「条件成立取冒号左边，否则取右边」。 |
| 25 | 第二个参数用来指定云榜端口。默认 `8080`。 |
| 26 | 第三个参数用来指定存云榜的目录。没传时用 `server-data`。`Path.of()` 把路径文字变成 Java 的路径对象。 |
| 27 | 创建数据目录。目录已经存在时可以继续。 |
| 28 | 把目录和文件名 `cloud-rank.db` 拼成数据库路径，用它创建 `CloudRanks`。第 5 节会看到这里还会建表。 |
| 29 | 用对战端口创建 `BattleServer`。它会准备一个用来等手机连接的监听对象。 |
| 30 | 用云榜端口和刚才的数据库对象创建 `RankHttpServer`。29–30 行属于 `try-with-resources`，走出这段时 Java 会自动关闭创建成功的两个服务。 |
| 31 | 准备一条名叫 `AircraftWar-Stop` 的线程。`() -> stop(battle, http)` 表示线程执行时会调用 `stop()`。 |
| 32 | 把这条线程登记给运行 Java 程序的 JVM。程序正常结束或收到常见的退出信号时，JVM 会启动它做清理。 |
| 33 | 启动 HTTP 云榜服务。 |
| 34 | 打印两个实际端口。`%d` 的位置放整数，`%n` 表示换行。 |
| 35 | 进入对战服务的接待循环。服务端会在这里一直等新连接，所以终端打印完端口后还会继续运行。 |
| 36–37 | 分别结束资源管理块和 `main()`。只要 35 行还在等待连接，就还没走到这里。 |

下面三行是启动的分界点。`http.start()` 先让云榜能接请求，随后主线程进 `battle.serve()` 等玩家。 [GameServer.java](../../AircraftWar2026/server/src/main/java/edu/hitsz/aircraftwar/server/GameServer.java)

```java
http.start();
System.out.printf("Battle TCP port %d, ranking HTTP port %d%n", battle.port(), http.port());
battle.serve();
```

### 45–54 行 · 退出时关掉服务

| 行 | 这行在做什么 |
| --- | --- |
| 45 | `stop()` 收到刚才创建的对战和云榜对象。31 行登记的退出线程会调用它。 |
| 46 | 先关闭 HTTP 云榜。 |
| 47–48 | 在 `try` 里尝试关闭对战监听和已连接的手机。 |
| 49–51 | 如果关闭时遇到 `IOException`，`catch` 接住错误，用这个类名记录一条警告，保留异常信息方便排查。 |
| 52–54 | 结束异常处理、`stop()` 方法和整个类。 |

## 2. BattleServer.java

这个文件管**连接进来、两人配对、把消息交给房间**。先分清两个对象。`ServerSocket` 专门等新玩家连接。每接到一人，会给这人一个独立的 `Socket`，后面就用这个 `Socket` 和他收发数据。 [BattleServer.java](../../AircraftWar2026/server/src/main/java/edu/hitsz/aircraftwar/server/BattleServer.java)

### 1–48 行 · 准备监听和连接记录

| 行 | 这行在做什么 |
| --- | --- |
| 1、3–4 | 声明服务端包，引入两端共用的对战消息 `BattleMessage` 和 JSON 转换工具 `Json`。 |
| 6–10 | 引入读写文本需要的工具。`InputStreamReader` 把收到的字节解成文字，`BufferedReader` 让后面的代码能一行一行读。`OutputStreamWriter` 和 `BufferedWriter` 用来写文字。`IOException` 表示读写可能失败。 |
| 11–14 | 引入监听用的 `ServerSocket`、单条连接用的 `Socket`、相关异常，以及 UTF-8 字符编码。 |
| 15–19 | 引入集合和线程池工具。集合记录所有连接，线程池让接到的客户端交给后台线程处理。 |
| 25 | `implements AutoCloseable` 表示这个类提供 `close()`，因此可放进 `GameServer` 的 `try-with-resources`。 |
| 26 | `listener` 保存一个监听对象。`final` 表示初始化后一直引用这个对象。 |
| 27 | `clients` 是给已连上的客户端使用的线程池。等消息的任务各自执行，服务器还能继续接下一个人。 |
| 28 | `connections` 是所有当前连接的集合。多个线程会添加或移除连接，所以用支持并发访问的集合。 |
| 29 | `waiting` 最多记一个正在排队的玩家。初始值是 `null`，表示没人等。 |
| 37–39 | 构造方法在 `GameServer` 创建服务时运行。`new ServerSocket(port)` 在指定端口准备监听。 |
| 46–48 | `port()` 返回实际监听的端口，入口程序用这个数字打印启动提示。 |

### 55–72 行 · 接到一个人，就把这条连接交给后台

`GameServer.main()` 调 `serve()` 后，服务端主线程就进入这一段。 [BattleServer.java](../../AircraftWar2026/server/src/main/java/edu/hitsz/aircraftwar/server/BattleServer.java)

```java
Socket socket = listener.accept();
connections.add(socket);
try {
    clients.execute(() -> handle(socket));
} catch (RejectedExecutionException exception) {
    connections.remove(socket);
    closeSocket(socket);
}
```

| 行 | 这行在做什么 |
| --- | --- |
| 55–57 | `serve()` 用 `while` 持续接待。只要监听还开着，就进入下一轮。 |
| 58 | `accept()` 等一位玩家接入。接到后返回专门和这个玩家通信的 `socket`。 |
| 59 | 把连接记进集合，服务器关闭时能找到它。 |
| 60–61 | `clients.execute(...)` 把 `handle(socket)` 交给线程池。箭头后面的代码稍后由后台线程执行。 |
| 62–64 | 如果线程池已关闭一类的原因导致任务被拒绝，把刚记下的连接移出集合并关掉。 |
| 66–69 | 监听关闭时，正在等待新连接的 `accept()` 可能报 `SocketException`。如果监听仍然开着，就把异常上报。监听已经关闭时，循环可以退出。 |
| 70–72 | 结束异常处理、循环和方法。 |

### 79–103 行 · 一位玩家的连接怎样一直收消息

| 行 | 这行在做什么 |
| --- | --- |
| 79 | 线程池安排的后台线程进入 `handle(socket)`，负责刚才接到的那一个玩家。 |
| 80–82 | 取得连接的输入流，用 UTF-8 把字节变成文字，再包装成可按行读的 `input`。`try (...)` 会在结束时帮忙关闭读入对象和连接。 |
| 83 | `setTcpNoDelay(true)` 让小消息可以尽快发送，适合这种经常发短分数消息的场景。 |
| 84 | 用这条连接创建一个 `Peer`。后面用它找玩家所属的房间，也用它给玩家发送消息。 |
| 85 | `join(peer)` 先让玩家排队或配对。 |
| 86–88 | 定义 `line`，用 `readLine()` 等一整行文本。读到 `null` 表示输入结束，就退出循环。 |
| 89 | 从 `peer` 身上取出它现在所属的房间。 |
| 90–92 | 还没进房间就收到数据时抛出错误，后面会进入连接清理流程。 |
| 93 | `Json.decode()` 把本行文本转成 `BattleMessage`，再把发送者和消息一起交给 `room.receive()`。这里开始由第 3 个文件解释。 |
| 95–97 | `finally` 保证读消息结束时执行 `leave(peer)`，即使中途出错也要清掉排队或通知房间。 |
| 98–99 | 遇到连接读写错误或解析错误时关连接。 |
| 100–103 | 最后从正在连接的集合移除这个 `socket`，结束当前玩家的处理任务。 |

这里为什么按行读？客户端和服务端约定**一个 JSON 对象占一行**。JSON 是带字段和值的文本，例如甲的得分消息里有 `"type":"SCORE"` 和 `"score":30`。`readLine()` 读到换行才知道一条消息已经收全。 [Json.java](../../AircraftWar2026/protocol/src/main/java/edu/hitsz/aircraftwar/net/Json.java)

### 111–139 行 · 第一位等、第二位开局、离开时清理

| 行 | 这行在做什么 |
| --- | --- |
| 111 | `synchronized` 放在方法上，表示进 `join()` 前要先拿到这个 `BattleServer` 对象的锁。两位玩家几乎同时进来也会轮流检查 `waiting`。 |
| 112 | 检查现在是否没人排队。甲先来时，这里为真。 |
| 113 | 先给现在这个人发 `WAITING`。`send()` 返回 `true` 表示发送成功。 |
| 114 | 把成功收到等待提示的连接记在 `waiting`。 |
| 116 | 第一位玩家处理到此返回，等第二位进来再建房。 |
| 118 | 乙来了，把原来在等的甲和刚来的乙放进一个 `BattleRoom`。 |
| 119 | 清空等待位置，下一组玩家可以重新从第一个开始排。 |
| 120 | `room.start()` 启动本房间，发送开局通知。 |
| 128–130 | 连接退出时进入 `leave(peer)`。它手动用 `synchronized (this)` 拿同一把配对锁，才能安全地检查等待位置。 |
| 131–133 | 退出的人如果正是 `waiting`，清空对应位置，避免下一位玩家配对到已经断开的对象。 |
| 134–135 | 取出这个人的房间引用，随后释放配对锁。 |
| 136–139 | 已经进房的人交给 `room.leave(peer)` 处理。房间的退出通知在释放配对锁之后发送。 |

### 146–211 行 · 关连接和发送一条消息

| 行 | 这行在做什么 |
| --- | --- |
| 146–147 | `@Override` 表明下面实现了 `AutoCloseable` 约定的 `close()`。 |
| 148 | 关闭监听对象，等待新玩家接入的 `accept()` 会结束。 |
| 149 | 让处理客户端的线程池停止接收任务，并尝试中断正在工作的任务。 |
| 150–151 | 对集合里每条连接调用 `closeSocket()`，然后结束关闭方法。`BattleServer::closeSocket` 是把方法交给 `forEach()`，由它逐条调用。 |
| 158–164 | `closeSocket()` 尝试关闭一条连接。关闭出错时捕获 `IOException`，让其他连接仍能继续清理。 |
| 167 | `Peer` 是定义在服务端类里的一个小类，代表一名已连上的玩家。 |
| 168–170 | 保存连接、用于发文字的 `output` 和所属房间。`room` 用 `volatile`，让另一个线程把房间写进去后，接收消息的线程能读到它。 |
| 178–182 | 接收这位玩家的 `socket`，从连接拿写出数据的通道，用 UTF-8 按文本写。`this.socket = socket` 把参数保存到对象字段。 |
| 189–191 | 开局时 `BattleRoom` 调用 `enter()`，把房间记到对应 `Peer` 里。 |
| 199–200 | `send()` 给这一个玩家发消息。它用同一个 `Peer` 的锁让写入轮流完成，避免并发发送把两条 JSON 混写到一起。 |
| 201 | `Json.encode(message)` 把消息对象变成文本，再写进输出缓冲区。 |
| 202 | 补一个换行。手机就能按行区分消息。 |
| 203 | `flush()` 把缓冲区里的内容交给连接发送。 |
| 204 | 写入和写出过程中都没有抛异常，返回 `true`。 |
| 205–211 | 写入失败就关连接并返回 `false`。`join()` 或 `start()` 可以根据这个值处理失败。最后几行结束方法、`Peer` 和外层类。 |

## 3. BattleRoom.java

这个文件只管**一个房间里的两个人**。甲的消息到这里后，房间才决定是发给乙，还是双方结算。 [BattleRoom.java](../../AircraftWar2026/server/src/main/java/edu/hitsz/aircraftwar/server/BattleRoom.java)

### 1–40 行 · 保存两人并发开局通知

| 行 | 这行在做什么 |
| --- | --- |
| 1、3–6 | 声明服务端包。`BattleMessage` 是双方约定的消息类型，`Peer` 是前一节的玩家连接，`IOException` 用来报告非法的对战更新。 |
| 12–14 | 房间类定义了两个位置。`first` 和 `second` 各保存一位玩家的状态对象。 |
| 15 | `isFinished` 表示房间是否结束。新建对象时，`boolean` 字段默认是 `false`。 |
| 23–26 | 甲、乙刚配对时执行。把两个连接各包进一个 `Player`，这样房间可以分别记住两人的分数和阵亡状态。 |
| 29 | `start()` 拿的是**这个房间**的锁。同房间里的开局、分数更新和离开要轮流处理。 |
| 30–31 | 把当前房间登记到两人的 `Peer`。接下来收到分数时，两条连接都知道应该送到哪个房间。 |
| 32 | 创建一条类型是 `START` 的消息。 |
| 33 | 发给甲，记下是否发送成功。 |
| 34 | 发给乙，也记下是否成功。两台设备收到 `START` 才开始画这一局。 |
| 35–39 | 如果给某一方发开局消息失败，就按那一方离开处理。 |
| 40 | 开局方法结束，释放这间房的锁。 |

### 49–71 行 · 收到得分或阵亡消息

| 行 | 这行在做什么 |
| --- | --- |
| 49–52 | `BattleServer.handle()` 把消息发到 `receive()`。先拿房间锁，发现这一局已经结束就直接返回。 |
| 53 | 根据发送者的 `Peer` 判断是甲还是乙，把对应的 `Player` 取为 `player`。 |
| 54 | 用同一次判断取另一人成为 `opponent`。甲是发送者时，乙就是对手。 |
| 55–57 | 已经阵亡的发送者再报分，房间直接忽略。 |
| 58 | 消息类型为 `DEAD` 时，`isDeath` 为真。 |
| 59–61 | 房间只接收 `SCORE` 或 `DEAD`，并要求新总分至少和之前一样高。非法更新抛出异常，交由连接处理方法清理。 |
| 62 | 把消息中的总分存进房间。比如甲从 20 分涨到 30，这里直接把甲的 `score` 改成 30。 |
| 63 | 用 `isDeath` 记录甲这一刻是否阵亡。 |
| 64–65 | `&&` 要求两边都为真。两人都阵亡，才把房间标为结束。 |
| 66 | 给甲发送结算。第一个数是甲的分数，第二个数是乙的分数。例子里是 `30, 50`。 |
| 67 | 给乙发送结算，因此把两个参数的位置换成 `50, 30`。胜负由 `BattleMessage.result()` 比较分数得出。 |
| 68–71 | 还有人活着时，把发送者的当前分数和阵亡状态转发给对手，然后结束本次处理。 |

读这几行时，用手指在源码中分别找两次判断。甲先以 30 分阵亡时，64 行只满足一边，乙仍能玩。乙继续打到 50 分时，`69` 行还会把 50 转发给正在等的甲。乙也阵亡后，双方才收到最终结果。 [BattleRoom.java](../../AircraftWar2026/server/src/main/java/edu/hitsz/aircraftwar/server/BattleRoom.java) · [BattleMessage.java](../../AircraftWar2026/protocol/src/main/java/edu/hitsz/aircraftwar/net/BattleMessage.java)

```java
if (first.isDead && second.isDead) {
    isFinished = true;
    first.peer.send(BattleMessage.result(first.score, second.score));
    second.peer.send(BattleMessage.result(second.score, first.score));
} else {
    opponent.peer.send(BattleMessage.opponent(player.score, player.isDead));
}
```

### 78–101 行 · 有人提前走了，以及一个玩家存什么

| 行 | 这行在做什么 |
| --- | --- |
| 78–79 | 其中一位的连接结束时，`BattleServer` 会调用房间的 `leave()`。房间先检查是否尚未结束。 |
| 80 | 把还在进行的房间标为结束，避免下一条消息再触发结算。 |
| 81–82 | 找到离开者的对手，给他发 `OPPONENT_LEFT`。手机收到后会提示对战中止。 |
| 83–84 | 结束分支和方法。如果房间已经正常结算，这个分支就不会执行。 |
| 87–90 | `Player` 保存三样东西：连接 `peer`、总分 `score`、是否阵亡 `isDead`。Java 默认让整数为 0，布尔值为假。 |
| 97–101 | 构造玩家状态时把传进来的连接保存在字段中，随后结束内部类和房间类。 |

## 4. RankHttpServer.java

这个文件管**收到云榜请求后怎么办**。`GET` 是查询，比如乙想看普通榜。`POST` 是上传，比如甲想把本机的 30 分交给服务器。两种请求都到 `8080` 的 `/api/ranks`，这个文件根据请求方法分开处理。 [RankHttpServer.java](../../AircraftWar2026/server/src/main/java/edu/hitsz/aircraftwar/server/RankHttpServer.java)

### 1–53 行 · 准备 HTTP 服务

| 行 | 这行在做什么 |
| --- | --- |
| 1、3–4 | 声明服务端包，引入 JDK 提供的 `HttpServer` 和 `HttpExchange`。一次 `HttpExchange` 就装着收到的请求和要发回的响应。 |
| 6–8 | 引入 JSON 工具、公共端口与路径，以及包含局编号、难度、姓名、分数的 `ScoreSubmission`。 |
| 10–14 | 引入读写异常、监听地址、UTF-8、数据库异常和 `Map`。这里常用 `Map.of(...)` 准备一份简短的响应数据。 |
| 15–16 | 引入线程池工具，安排线程处理收到的 HTTP 请求。 |
| 21 | 声明 HTTP 云榜类，实现 `AutoCloseable`，方便入口在退出时关闭它。 |
| 22 | 规定一条上传请求的正文最多接受 4096 字节。 |
| 23–25 | `ranks` 存数据库操作对象，`server` 存 HTTP 服务对象，`workers` 是有 4 个工作线程的线程池。 |
| 34–35 | 构造方法接收 `GameServer` 传进来的端口和数据库对象，把后者存到字段。 |
| 36 | 在给定端口创建 HTTP 服务。本项目默认 8080。第二个参数 `0` 让系统使用默认的连接等待队列设置。 |
| 37 | 登记路径 `/api/ranks` 和处理方法 `this::handle`。之后请求到这个路径，HTTP 服务会把本次的 `exchange` 传给 `handle()`。 |
| 38–39 | 指定用 `workers` 处理请求，结束构造方法。 |
| 42–44 | `GameServer` 调用 `start()` 时，真正开始接收 HTTP 请求。 |
| 51–53 | 返回正在监听的端口，供入口打印。 |

### 61–84 行 · 收到请求，先判断要做什么

| 行 | 这行在做什么 |
| --- | --- |
| 61–62 | HTTP 服务收到符合登记路径的请求时调用 `handle()`。`try (exchange)` 让这次请求处理完后自动关闭交换对象。 |
| 63–66 | 比较请求路径和 `/api/ranks`。路径不同就回 `404`，表示找不到这个路径，然后直接返回。 |
| 67–68 | 在 `try` 里按请求方法分支。`switch` 用来选择实际要执行的那条路线。 |
| 69 | `GET` 先通过 `readDifficulty()` 取出难度，再用 `ranks.list()` 查数据库，带上列表返回 `200`。 |
| 70 | `POST` 把上传处理交给 `acceptScore()`。 |
| 71–75 | 其他方法返回 `405`，并通过响应头 `Allow` 告诉客户端这个路径只支持 `GET` 和 `POST`。 |
| 76–77 | 请求参数或者 JSON 不符合要求，返回 `400`。 |
| 78–81 | 查询或写入数据库出错，记录异常并返回 `500`，表示服务端没有处理成功。 |
| 82–84 | 结束异常处理和本次交换。 |

`GET` 和 `POST` 的分界就在这两行。追乙的查询先读 69 行，追甲的上传先读 70 行。 [RankHttpServer.java](../../AircraftWar2026/server/src/main/java/edu/hitsz/aircraftwar/server/RankHttpServer.java)

```java
case "GET" -> reply(exchange, 200, ranks.list(readDifficulty(exchange)));
case "POST" -> acceptScore(exchange);
```

### 94–118 行 · 拿到上传内容或查询难度

| 行 | 这行在做什么 |
| --- | --- |
| 94–95 | `acceptScore()` 处理上传正文。它最多读 4097 字节，也就是上限加 1，这样能判断正文有没有超出 4096。 |
| 96–99 | 超限就返回 `413`，表示请求正文太大。`return` 让本次请求到这里结束。 |
| 100 | 把收到的字节按 UTF-8 变成 JSON 文本，再交给 `Json.decode()` 读成一个 `ScoreSubmission`。甲的正文里就有局编号、`NORMAL`、名字和 `30`。 |
| 101 | 调用 `CloudRanks.save()`。它验证并尝试保存，返回这次是否插入了新记录。 |
| 102–103 | 插入新记录回 `201`，同一局已存在时回 `200`。响应中的 `created` 会对应 `true` 或 `false`。 |
| 112–113 | `readDifficulty()` 读取 URL 中问号后面那段。例如 `/api/ranks?difficulty=NORMAL` 取到 `difficulty=NORMAL`。 |
| 114–116 | 如果没有查询参数，或者开头不符合 `difficulty=`，抛出参数错误，由 `handle()` 回 `400`。 |
| 117–118 | `substring(...)` 去掉开头的 `difficulty=`，只留下 `NORMAL`，供查询使用。 |

### 128–141 行 · 把结果回给手机和关闭服务

| 行 | 这行在做什么 |
| --- | --- |
| 128–129 | `reply()` 收到要返回的状态码和正文对象。先把正文转成 JSON，再编码成 UTF-8 字节。 |
| 130 | 告诉手机正文是 JSON，并且按 UTF-8 编码。 |
| 131 | 发送状态码和正文的字节长度。 |
| 132–133 | 写出正文，客户端就能读到成绩列表或错误说明。 |
| 136–140 | `close()` 让 HTTP 服务停止接收请求，并停止后台线程池。 |
| 141 | 结束这个类。 |

## 5. CloudRanks.java

这个文件管**服务端的 SQLite 文件**。`RankHttpServer` 知道手机要查询还是上传，`CloudRanks` 知道怎么让数据库查出或保存成绩。服务端文件默认是 `server-data/cloud-rank.db`。 [CloudRanks.java](../../AircraftWar2026/server/src/main/java/edu/hitsz/aircraftwar/server/CloudRanks.java)

### 1–41 行 · 第一次打开数据库时建表

| 行 | 这行在做什么 |
| --- | --- |
| 1、3–4 | 声明服务端包，引入 `CloudScore` 和 `ScoreSubmission`。前者是返回给手机的榜单一行，后者承载手机上传的成绩。 |
| 6–9 | `Path` 负责文件路径。`Connection` 表示数据库连接，`DriverManager` 用来打开连接，`SQLException` 用来报告数据库错误。 |
| 10–13 | `ArrayList`、`List` 存查出来的多条成绩，`Set` 保存允许的难度，`UUID` 用来验证局编号的格式。 |
| 18–20 | 定义云榜类。`MODES` 列出允许的三档难度，`jdbcUrl` 保存数据库的连接地址。JDBC 是 Java 操作数据库的一套接口。 |
| 28–29 | 构造方法接收数据库路径。`toAbsolutePath()` 得到完整路径，再在前面加 `jdbc:sqlite:`，告诉 JDBC 要打开的 SQLite 文件。 |
| 30 | `open()` 打开数据库连接，`createStatement()` 准备执行 SQL。这里的 `var` 让 Java 根据右边的返回值判断变量类型。`try (...)` 会在用完后关闭它们。 |
| 31–32 | `executeUpdate()` 执行下面的建表 SQL。`CREATE TABLE IF NOT EXISTS` 表示只有缺少这张表时才创建，之前的成绩会留在原表中。 |
| 33 | `round_id` 是文字类型的主键。每个局编号在这张表里只对应一条记录。 |
| 34–35 | 存难度和姓名，两个字段都要求有值。 |
| 36 | 分数是整数，`CHECK (score >= 0)` 让数据库拒绝负分。 |
| 37 | `played_at` 存服务端收到并插入成绩的时间。 |
| 38–41 | 结束建表语句、关闭资源，构造方法结束。 |

### 51–71 行 · 保存甲的 30 分

`RankHttpServer.acceptScore()` 读到甲的上传请求后，调用 `save(entry)`。假设甲带来一条难度 `NORMAL`、姓名「甲」、分数 `30` 的记录，以及用来标识这局的编号。 [CloudRanks.java](../../AircraftWar2026/server/src/main/java/edu/hitsz/aircraftwar/server/CloudRanks.java)

| 行 | 这行在做什么 |
| --- | --- |
| 51 | `save()` 接收一条上传记录，返回布尔值表示有没有插入一条新记录。 |
| 52 | 调 `requireDifficulty()` 检查难度是不是三种允许值之一。 |
| 53 | 取出这局的编号。 |
| 54 | 如果姓名没传就先当空字符串，否则用 `trim()` 去掉两边的空格，接下来统一检查。 |
| 55–58 | 拒绝无编号、无法解析或形式不规范的 UUID、空姓名、超过 20 字符的姓名、未填写的分数或负分。`\|\|` 表示任意一项成立就拒绝。 |
| 59–60 | 打开数据库连接，准备一条向 `cloud_scores` 添加成绩的 SQL。 |
| 61 | 五个 `?` 是留给 Java 依次填入的位置。 |
| 62–63 | 如果 `round_id` 已存在，SQLite 保留原来的记录。这就是重复上传同一局时榜上只留一条的原因。 |
| 64 | 第一个 `?` 放局编号。 |
| 65 | 第二个 `?` 放难度。 |
| 66 | 第三个 `?` 放姓名。 |
| 67 | 第四个 `?` 放整数分数。 |
| 68 | 第五个 `?` 放服务端此刻的时间。 |
| 69–71 | 执行插入。影响 1 行就返回 `true`。遇到重复编号时插入 0 行，返回 `false`。结束时关闭语句和数据库连接。 |

下面这段可以边指边讲。`1` 到 `5` 是 SQL 中从左到右的五个位置，甲的 30 分送进第四个位置。 [CloudRanks.java](../../AircraftWar2026/server/src/main/java/edu/hitsz/aircraftwar/server/CloudRanks.java)

```java
insert.setString(1, id);
insert.setString(2, difficulty);
insert.setString(3, name);
insert.setInt(4, entry.score());
insert.setLong(5, System.currentTimeMillis());
return insert.executeUpdate() == 1;
```

### 81–98 行 · 乙刷新普通榜时怎么查

| 行 | 这行在做什么 |
| --- | --- |
| 81–82 | `list(difficulty)` 接收要查的难度，准备一个空列表装结果。 |
| 83–84 | 打开连接，准备 SQL，从榜单表里取行号、姓名、分数和时间四列。 |
| 85 | 用 `WHERE` 限制难度。例如这次填 `NORMAL`，只查普通榜。 |
| 86 | 先按分数从高到低排。同分时按写入时间从早到晚，再按行号从小到大，保证顺序稳定。 |
| 87–88 | `LIMIT 20` 只取前 20 条，结束 SQL 文本。 |
| 89 | 先校验难度，再把它绑到第一个 `?`。 |
| 90–91 | 执行查询，`cursor.next()` 每次移动到下一条记录，有数据就进入循环。 |
| 92–93 | 把这行结果读成 `CloudScore`，加到列表中。JDBC 用 `1`、`2`、`3`、`4` 指代 84 行的四列。 |
| 94–98 | 查完关闭查询结果和数据库连接，最后把列表交回 HTTP 服务。HTTP 服务会把它变成 JSON 发给乙。 |

### 106–123 行 · 两个帮助方法

| 行 | 这行在做什么 |
| --- | --- |
| 106–108 | `open()` 用构造时保存的 `jdbcUrl` 打开数据库连接。建表、插入和查询都用它。 |
| 117–120 | `requireDifficulty()` 检查传入的是不是 `EASY`、`NORMAL`、`HARD` 之一。不合法就抛出参数错误，外层 HTTP 方法会回 `400`。 |
| 121–123 | 难度合法就返回原值，结束方法和类。 |

## 6. NetworkConfig.java

这个文件在 `protocol` 模块，手机端的 `app` 和电脑端的 `server` 都依赖它。它把双方需要一致的三项设置集中在一起。手机用这些值找到服务端，服务端用这些值开监听、登记云榜路径。 [NetworkConfig.java](../../AircraftWar2026/protocol/src/main/java/edu/hitsz/aircraftwar/net/NetworkConfig.java) · [app/build.gradle.kts](../../AircraftWar2026/app/build.gradle.kts) · [server/build.gradle.kts](../../AircraftWar2026/server/build.gradle.kts)

```java
/** 双人对战使用的默认 TCP 端口。 */
public static final int BATTLE_PORT = 8888;

/** 云排行榜使用的默认 HTTP 端口。 */
public static final int RANK_PORT = 8080;

/** 云榜查询和上传共用的 HTTP 路径，由请求方法区分两种操作。 */
public static final String RANK_PATH = "/api/ranks";
```

| 行 | 这行在做什么 |
| --- | --- |
| 1 | `package edu.hitsz.aircraftwar.net;` 声明这个类所属的包。其他类通过这个包名导入 `NetworkConfig`。 |
| 7 | `public final class NetworkConfig` 定义一个公开的配置类。类名前的 `final` 表示它不能被继承。 |
| 9 | `BATTLE_PORT` 是对战端口，值为 `8888`。电脑端 `GameServer.main()` 默认让对战服务监听它，手机端 `BattleClient` 也用它连接。 |
| 12 | `RANK_PORT` 是云榜端口，值为 `8080`。电脑端默认在这个端口开 HTTP 服务，手机端 `CloudRankClient` 用它拼出请求地址。 |
| 15 | `RANK_PATH` 是云榜路径，值为 `/api/ranks`。服务端用它登记处理请求的位置，手机端也用它拼地址。上传和查询都走这条路径，由 `POST` 和 `GET` 区分。 |
| 18–19 | 空的 `private NetworkConfig()` 是构造方法。`private` 把调用构造方法的权限留在类内部。类外的代码直接读公开的常量，例如 `NetworkConfig.BATTLE_PORT`。 |
| 20 | 结束 `NetworkConfig` 类。 |

这三个字段前面的 `public static final` 可以分开读。`public` 表示其他类可以取这个值，`static` 表示这个值挂在类名上，可以直接写 `NetworkConfig.BATTLE_PORT`，`final` 表示设置之后不能再给它赋值。

**拿模拟器查普通榜走一遍。** 用户在弹窗里输入的 `10.0.2.2` 是电脑的地址。`CloudRankClient` 加上 `RANK_PORT`、`RANK_PATH` 和当前难度，就拼成下面的查询地址。服务器在 **8080 端口**收到请求后，用 **`/api/ranks` 路径**找到云榜处理方法，再用 `difficulty=NORMAL` 筛选普通榜。 [CloudRankClient.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/network/CloudRankClient.java) · [RankHttpServer.java](../../AircraftWar2026/server/src/main/java/edu/hitsz/aircraftwar/server/RankHttpServer.java)

```text
GET http://10.0.2.2:8080/api/ranks?difficulty=NORMAL
```

对战的例子更短。`BattleClient` 把弹窗里拿到的地址和 `BATTLE_PORT` 交给 `Socket`，连接 `10.0.2.2:8888`。双方从建立的连接里按行收发对战消息。 [BattleClient.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/network/BattleClient.java) · [GameServer.java](../../AircraftWar2026/server/src/main/java/edu/hitsz/aircraftwar/server/GameServer.java)

## 运行与验证

1. 在 `AircraftWar2026` 工程目录使用 JDK 17 或以上运行 `./gradlew :server:run`。看到两个端口的启动信息后，保持运行。需要独立脚本时，可以用 `./gradlew :server:installDist`，脚本在 `server/build/install/server/bin/server`。
2. 两台模拟器都填 `10.0.2.2`，先让甲等待，再让乙连进来。制造一次非零得分并观察对手分数，再让双方阵亡，核对两个结算窗口。真机与电脑同一 Wi-Fi 时，填运行服务端的电脑在局域网的 IP。
3. 保存甲的成绩，在普通云榜中上传。乙选择同一难度并刷新。重复上传同一局可以复查是否去重。
4. 要单独跑服务端测试，在工程目录执行 `./gradlew :server:test`。`BattleServerTest` 检查配对、双方视角的结算和断开处理。`RankHttpServerTest` 检查榜单排序、去重、重启持久化和错误提交。 [BattleServerTest.java](../../AircraftWar2026/server/src/test/java/edu/hitsz/aircraftwar/server/BattleServerTest.java) · [RankHttpServerTest.java](../../AircraftWar2026/server/src/test/java/edu/hitsz/aircraftwar/server/RankHttpServerTest.java)

本次整理时重新运行了 `:server:test`，4 项服务端测试均通过。之前的双模拟器联调和验收彩排均验证过实时分数、双方结算和跨设备查榜。两次结算样例分别为 110∶0 和 130∶0，对端按相反顺序显示。真机局域网连接仍待实测。

## 看完后怎么串起来讲

1. **点联机到进房**。说出 `GameServer.main()`、`BattleServer.serve()`、`join()`、`BattleRoom.start()` 之间谁调用谁。
2. **得分到结算**。从 `BattleServer.handle()` 的 `readLine()` 讲到 `BattleRoom.receive()`。找到判断两人阵亡的条件，解释为什么只有一个人阵亡时会继续转发，双方都阵亡才发结算。
3. **上传到查榜**。从 `RankHttpServer.handle()` 区分 `POST` 和 `GET`，再打开 `CloudRanks.save()` 和 `list()`。讲清同一个局编号为什么只插一次，以及普通榜如何筛选难度。

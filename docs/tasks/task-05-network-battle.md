# 实验五 · 联机与云榜源码逐行讲解

## 实现概览

第 1–6 节讲服务端的 **5 个 Java 文件**和双方共用的 `NetworkConfig.java`。第 7–13 节讲手机端，按菜单、联机、云榜的顺序看。建议在 Android Studio 左边打开源码，右边看讲解。表里的数字对应仓库中的源码行号，一条语句占了好几行时合在一起解释。工作区里临时增加的注释可能会让后面的行号偏移。空行和只用来收尾的花括号可以跳过。 [跳到客户端阅读顺序](#客户端阅读顺序)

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

### 1–54 行 · 准备 HTTP 服务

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
| 37 | 在给定端口创建 HTTP 服务。本项目默认 8080。第二个参数 `0` 让系统使用默认的连接等待队列设置。 |
| 38 | 登记路径 `/api/ranks` 和处理方法 `this::handle`。之后请求到这个路径，HTTP 服务会把本次的 `exchange` 传给 `handle()`。 |
| 39–40 | 指定用 `workers` 处理请求，结束构造方法。 |
| 43–45 | `GameServer` 调用 `start()` 时，真正开始接收 HTTP 请求。 |
| 52–54 | 返回正在监听的端口，供入口打印。 |

### 62–85 行 · 收到请求，先判断要做什么

| 行 | 这行在做什么 |
| --- | --- |
| 62–63 | HTTP 服务收到符合登记路径的请求时调用 `handle()`。`try (exchange)` 让这次请求处理完后自动关闭交换对象。 |
| 64–67 | 比较请求路径和 `/api/ranks`。路径不同就回 `404`，表示找不到这个路径，然后直接返回。 |
| 68–69 | 在 `try` 里按请求方法分支。`switch` 用来选择实际要执行的那条路线。 |
| 70 | `GET` 先通过 `readDifficulty()` 取出难度，再用 `ranks.list()` 查数据库，带上列表返回 `200`。 |
| 71 | `POST` 把上传处理交给 `acceptScore()`。 |
| 72–76 | 其他方法返回 `405`，并通过响应头 `Allow` 告诉客户端这个路径只支持 `GET` 和 `POST`。 |
| 77–78 | 请求参数或者 JSON 不符合要求，返回 `400`。 |
| 79–82 | 查询或写入数据库出错，记录异常并返回 `500`，表示服务端没有处理成功。 |
| 83–85 | 结束异常处理和本次交换。 |

`GET` 和 `POST` 的分界就在这两行。追乙的查询先读 70 行，追甲的上传先读 71 行。 [RankHttpServer.java](../../AircraftWar2026/server/src/main/java/edu/hitsz/aircraftwar/server/RankHttpServer.java)

```java
case "GET" -> reply(exchange, 200, ranks.list(readDifficulty(exchange)));
case "POST" -> acceptScore(exchange);
```

### 95–119 行 · 拿到上传内容或查询难度

| 行 | 这行在做什么 |
| --- | --- |
| 95–96 | `acceptScore()` 处理上传正文。它最多读 4097 字节，也就是上限加 1，这样能判断正文有没有超出 4096。 |
| 97–100 | 超限就返回 `413`，表示请求正文太大。`return` 让本次请求到这里结束。 |
| 101 | 把收到的字节按 UTF-8 变成 JSON 文本，再交给 `Json.decode()` 读成一个 `ScoreSubmission`。甲的正文里就有局编号、`NORMAL`、名字和 `30`。 |
| 102 | 调用 `CloudRanks.save()`。它验证并尝试保存，返回这次是否插入了新记录。 |
| 103–104 | 插入新记录回 `201`，同一局已存在时回 `200`。响应中的 `created` 会对应 `true` 或 `false`。 |
| 113–114 | `readDifficulty()` 读取 URL 中问号后面那段。例如 `/api/ranks?difficulty=NORMAL` 取到 `difficulty=NORMAL`。 |
| 115–117 | 如果没有查询参数，或者开头不符合 `difficulty=`，抛出参数错误，由 `handle()` 回 `400`。 |
| 118–119 | `substring(...)` 去掉开头的 `difficulty=`，只留下 `NORMAL`，供查询使用。 |

### 129–142 行 · 把结果回给手机和关闭服务

| 行 | 这行在做什么 |
| --- | --- |
| 129–130 | `reply()` 收到要返回的状态码和正文对象。先把正文转成 JSON，再编码成 UTF-8 字节。 |
| 131 | 告诉手机正文是 JSON，并且按 UTF-8 编码。 |
| 132 | 发送状态码和正文的字节长度。 |
| 133–134 | 写出正文，客户端就能读到成绩列表或错误说明。 |
| 137–141 | `close()` 让 HTTP 服务停止接收请求，并停止后台线程池。 |
| 142 | 结束这个类。 |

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

## 客户端阅读顺序

还是用前面的那一局。甲先连上，乙加入后两人开局，最后甲把 30 分上传到普通榜。可以先在 Android Studio 打开要看的文件，再用下表跳到对应的讲解。

| 想看哪一步 | 按顺序读这些文件 |
| --- | --- |
| 点菜单、填地址 | [MainActivity.java](#7-mainactivityjava) → [ServerAddressDialog.java](#8-serveraddressdialogjava) |
| 联机开局、同步分数、结算 | [GameActivity.java](#9-gameactivityjava) → [BattleMatch.java](#10-battlematchjava) → [BattleClient.java](#11-battleclientjava) |
| 选本地成绩上传、刷新云榜 | [CloudRankActivity.java](#12-cloudrankactivityjava) → [CloudRankClient.java](#13-cloudrankclientjava) |

## 7. MainActivity.java

这是首页。甲点「双人联机」或「云排行榜」时，这个页面先询问服务器地址，拿到地址以后再打开对应页面。 [MainActivity.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/MainActivity.java)

| 行 | 这行在做什么 |
| --- | --- |
| 1、3–7 | 声明包，引入 Android 页面、页面状态、开关控件和游戏难度。 |
| 13、19–26 | Android 创建主菜单时调用 `onCreate()`。先加载菜单布局、给系统栏留空间，再把封面裁成圆角。 |
| 28–32 | 找到音乐开关，先读上次保存的值，之后在用户切换时保存新值。 |
| 34–37 | 三个单机按钮都调用 `launch()`，各自传入不同难度。 |
| 39–42 | 联机按钮被点后，打开地址弹窗。输入有效地址并点「连接」后，才调用 `createBattleIntent()`。它把地址和音乐开关传给游戏页。 |
| 43–45 | 云榜也先问地址。确认后，把地址交给 `CloudRankActivity`。 |
| 46–49 | 本地榜直接打开展示，从简单难度开始。这里结束菜单的设置。 |
| 56–60 | `launch()` 负责单机跳转，把难度和声音设置交给游戏页。单机创建过程详见[实验二](task-02-android-migration.md)。 |

```java
findViewById(R.id.play_online).setOnClickListener(view ->
        ServerAddressDialog.show(this, R.string.online_battle, host ->
                startActivity(GameActivity.createBattleIntent(this, host, MusicSettings.isEnabled(this)))));
```

外面的 `view ->` 等你点菜单，里面的 `host ->` 等你在弹窗确认地址。`host` 是弹窗稍后传进来的字符串，例如 `10.0.2.2`。这就是两层箭头各自在等谁调用。

## 8. ServerAddressDialog.java

这个文件只管一件事。**让用户填服务器地址，检查格式，确认后把地址交回菜单登记的方法。** 联机端口和云榜端口都由后面的网络类添加。 [ServerAddressDialog.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/ServerAddressDialog.java)

| 行 | 这行在做什么 |
| --- | --- |
| 1、3–9 | 声明包，引入页面、弹窗、文本框和布局。 |
| 11–13 | `URI` 用来检查地址格式，`URISyntaxException` 是格式不合法时的异常，`Consumer<String>` 表示接收一个字符串的方法。 |
| 15–20 | 定义弹窗工具。`HOST` 是保存地址用的名字，`EMULATOR_HOST` 是模拟器默认值。私有构造方法把使用入口留给静态的 `show()`。 |
| 22–23 | 菜单调用 `show()`，传入当前页面、标题资源编号和确认后要执行的 `onConnect`。先打开名为 `network` 的应用私有设置。 |
| 25–29 | 创建单行输入框，配置适合输入网址的键盘和提示。曾输入过地址就恢复它，否则显示 `10.0.2.2`。 |
| 30–34 | 创建一个容器，给输入框留左右边距，宽度铺满，按内容决定高度。 |
| 36–39 | 组装弹窗，填标题、帮助文字和刚准备好的输入框。 |
| 40–42 | 放上取消和连接按钮，显示弹窗。连接按钮的点击逻辑会在下一行单独设置，便于输入有误时继续留在弹窗里。 |
| 43–48 | 点击「连接」后读取文字，用 `trim()` 去掉两端空白。格式不合要求时，在输入框上显示错误并结束这次处理。 |
| 49–53 | 保存通过检查的地址，关掉弹窗，再调用 `onConnect.accept(host)`。这一步才会执行上节 `host ->` 右边的跳转。 |
| 55–62 | 用 `host` 构造一份地址，能取出主机名就通过。构造失败会返回 `false`。检查的是格式，真正尝试连接发生在网络类里。 |

下面这三行连着读。保存地址之后关闭弹窗，最后把地址传给菜单。 [ServerAddressDialog.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/ServerAddressDialog.java)

```java
settings.edit().putString(HOST, host).apply();
dialog.dismiss();
onConnect.accept(host);
```

## 9. GameActivity.java

先把这个类当成**游戏页面的负责人**。它把游戏控件放进页面，按联机状态显示「等待」「对手几分」和结算。每个玩家各有自己的 `BaseGame`。具体的飞机移动仍由实验二的游戏循环负责。 [GameActivity.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/GameActivity.java)

### 1–108 行 · 分清从哪个入口进来

| 行 | 这行在做什么 |
| --- | --- |
| 1、3–13 | 声明包，引入页面、跳转请求、消息、弹窗和画面控件。 |
| 15–20 | 引入难度、游戏事件、声音、联机状态和生成局编号的 `UUID`。 |
| 26、28、30、32、34、36、38 | 定义游戏页及几项数据的名字。`EXTRA_*` 对应打开页面时带的参数，`STATE_*` 对应系统重建页面时用的数据。`-1` 表示单机还未结算。 |
| 40 | 创建处理游戏消息的 `Handler`。`Looper.getMainLooper()` 指定在主线程处理，`this::handleGameMessage` 指明收到消息要调用的方法。 |
| 41–50 | 存游戏容器、游戏控件、联机对象、联机提示文字、音频、难度、局编号、最终分数、前台状态和结算框。联机入口才会创建 `battle`。 |
| 60–64 | 创建指向游戏页的 `Intent`，装入难度和声音开关。 |
| 74–76 | 联机入口沿用这个请求，固定传普通难度，再把服务器地址放进去。 |
| 84、86–90 | 加载游戏布局、找到预留的区域，从请求中取出难度。 |
| 91–97 | 有旧页面数据时恢复最终分数和局编号，再设置顶部标题及返回按钮。 |
| 99–101 | 如果开着声音，就创建游戏音频对象。 |
| 102–108 | 有联机地址时走 `startBattle()`。单机且还没结算时直接走 `startRound()`。两条入口从这里分开。 |

### 116–210 行 · 连接、建游戏和退出页面

| 行 | 这行在做什么 |
| --- | --- |
| 116–120 | `startBattle()` 发现这是系统重建的旧联机页面时会结束页面。玩家要从菜单重新发起连接。 |
| 121–124 | 显示联机状态文字，把页头改为「双人联机」。 |
| 125–127 | 创建 `BattleMatch`，交给它两个方法，随后连接。`gameHandler::post` 用来把任务排给主线程，`this::renderBattle` 用来把新的联机状态画到页面上。 |
| 130–135 | `startRound()` 重置结算状态并生成新编号，移走旧游戏控件，再创建这一局的 `BaseGame`。联机时要等服务器发开局消息才会来到这里。 |
| 136–143 | 让音频准备这一局，并告诉游戏控件页面当前是否在前台。绘图区也准备好后，游戏线程才会启动。 |
| 147–155 | 回到游戏页时，先标记在前台。如果是联机，读出最新状态，按条件恢复声音，再刷新提示。 |
| 156–160 | 联机处于 `PLAYING` 才继续游戏，处理后直接返回，后面的单机分支不会执行。 |
| 161–172 | 单机页面正在退出时返回；其余情况恢复声音，已有最终分数就显示结算，否则继续已有游戏。见[实验二](task-02-android-migration.md)。 |
| 175–185 | 切出页面时暂停游戏循环和音频。TCP 连接的关闭由后面的销毁流程负责。 |
| 192–197 | 保存最终分数和局编号，供重建页面时读取。 |
| 200–210 | 页面销毁时清掉待处理消息，关闭已有的联机连接，释放已有音频。玩家在比赛中返回主菜单后，服务器能从连接结束开始走退出流程。 |

```java
battle = new BattleMatch(gameHandler::post, this::renderBattle);
battle.connect(host);
```

这里的两个 `::` 都在登记之后要调用的方法。收到网络消息时，先用第一个方法把任务送到主线程，再由联机状态对象在需要刷新时调用第二个方法。

### 218–336 行 · 上报分数、显示结算

| 行 | 这行在做什么 |
| --- | --- |
| 218–222 | 主线程收到 `BaseGame` 的一帧消息。先检查类型和页面是否还有效，然后从消息里拿出分数及事件。 |
| 223–226 | 按事件播放音效，并判断这帧有没有 `GAME_OVER`，有就表示本机英雄机阵亡。 |
| 227–228 | 联机时把本机总分和阵亡状态交给 `BattleMatch.reportScore()`。 |
| 229–234 | 单机在这一步直接结算。处理完成返回 `true`，告诉 `Handler` 这条消息已处理。 |
| 241–244 | `renderBattle()` 收到一份联机状态。页面正在退出时直接返回。 |
| 245–254 | 按阶段选提示文字。等待时提示等人，进行中显示对手得分，自己阵亡后显示等待对手，终局显示双方分数。提前离开和断线有各自提示。 |
| 255–257 | 把文字写到页面上。进入 `PLAYING` 且还没有游戏控件时才创建一局。以后更新对手分数也会运行这个方法，已有游戏就继续留着。 |
| 258–267 | 正常结束、对手离开或断线时暂停游戏。中止的情况也暂停音频，随后显示相应窗口。 |
| 275–279 | `showBattleResult()` 以胜负或中止作为标题，配置分数或中止原因。 |
| 280–285 | 正常结束时才加「记录成绩」，再交给共用的 `showResultDialog()` 显示。中止时只有返回菜单按钮。 |
| 293–298 | 把服务端的 `WIN`、`LOSS`、`DRAW` 换成页面上的文字资源编号。 |
| 306–309 | 带着难度、最终得分和局编号打开本地排行榜，再结束游戏页。 |
| 312–318 | `showResult()` 配置单机标题、分数、保存和重玩按钮，也交给共用方法显示。详见[实验二的结算讲解](task-02-android-migration.md)。 |
| 325–335 | `showResultDialog()` 统一检查前台和已有弹窗状态，添加返回菜单按钮、禁止取消，显示前登记关闭回调，关闭后清空引用。 |

## 10. BattleMatch.java

这个类负责记住**这台手机眼里的对局进展**。例如甲自己阵亡、乙还活着时，甲的阶段是 `LOCAL_FINISHED`。甲的游戏停止更新，`BattleMatch` 还可以继续收乙的分数。它把需要联网的事交给下一节的 `BattleClient`。 [BattleMatch.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/network/BattleMatch.java)

除字段初始化外，状态赋值与页面通知都集中到 `updateState(nextState, shouldNotify)`。调用位置负责构造下一份状态，并决定是否通知；普通报分只更新记录，阵亡和服务端消息才通知页面。原有阶段、协议和公开接口保持不变。

### 12–69 行 · 阶段、状态快照与线程交接

| 行 | 这行在做什么 |
| --- | --- |
| 1、3、5–6、12 | 声明网络包，引入共用消息、安排任务的 `Executor` 和接收数据的 `Consumer`，定义联机状态类。 |
| 14、16、18、20、22、24、26、28 | `Phase` 定义七个阶段；本机阵亡后还要等对手，最终结算、对手离开和断线才是终止阶段。 |
| 35–38 | `isTerminal()` 判断当前阶段是否已结束对局。 |
| 49–51 | `State` 用 Java `record` 保存阶段、双方得分、对手是否阵亡和胜负；编译器自动生成构造方法和取值方法。 |
| 53–56 | 保存网络客户端和页面回调。初始阶段为连接中，双方为零分，尚未关闭。 |
| 64–69 | 构造网络客户端，将收消息和断线处理都排入传入的页面执行器。 |

```java
client = new BattleClient(
        message -> mainThread.execute(() -> receive(message)),
        () -> mainThread.execute(() -> end(Phase.DISCONNECTED)));
```

外层 `message ->` 的输入由网络线程提供。里层 `() ->` 表示把「用这条消息更新状态」先包成一个任务，等主线程有机会再执行。断开那条动作只需要知道已经断线，所以没有输入参数。

### 76–127 行 · 报分与处理服务端消息

| 行 | 这行在做什么 |
| --- | --- |
| 76–79 | `connect()` 经统一入口通知页面当前状态，再让网络层连接。首次调用时页面显示「正在连接」。 |
| 86–88 | `state()` 返回最新状态，普通报分没有通知页面时也能读到新分数。 |
| 96–99 | 只有进行中的对局处理报分。分数没变且没有阵亡时返回，避免重复发送。 |
| 100–103 | 先发送 `SCORE` 或 `DEAD`。普通报分保持 `PLAYING`，仅更新记录；阵亡切到 `LOCAL_FINISHED`，同时通知页面。 |
| 110–113 | 已关闭或已终止时跳过消息，防止排队中的旧回调覆盖最终结果。 |
| 114–118 | `WAITING` 和 `START` 分别改为等待和开局；`OPPONENT` 只改变对手信息，保留本机阶段与分数。这些消息都通知页面。 |
| 119–123 | `RESULT` 先关闭网络，再保存服务端给出的最终分数和胜负，并通知页面。 |
| 124–127 | 对手离开时按 `OPPONENT_LEFT` 中止；其他不合适的消息类型按断线处理。 |

```java
updateState(new State(isDead ? Phase.LOCAL_FINISHED : Phase.PLAYING, score,
        state.opponentScore(), state.isOpponentFinished(), null), isDead);
```

例如本机从 0 分打到 70 分，`isDead = false`，发送 `SCORE` 后只更新本机记录，页面不收到额外回调。随后仍以 70 分阵亡，虽然分数没变，`isDead = true` 仍会发送 `DEAD`，切到 `LOCAL_FINISHED` 并通知页面等待对手。之后收到对手 50 分的 `OPPONENT`，本机仍保持 `LOCAL_FINISHED`，但页面会收到更新后的对手分数。

### 134–161 行 · 中止、统一更新与关闭

| 行 | 这行在做什么 |
| --- | --- |
| 134–141 | `end()` 忽略已关闭或已终止的对局；否则关闭连接，保留已知分数并发布中止状态。 |
| 149–154 | `updateState()` 是运行期唯一的状态赋值和页面回调入口。先保存 `nextState`，仅当 `shouldNotify` 为真时通知页面。 |
| 157–161 | 页面销毁时调用 `close()`，标记关闭并释放网络资源，不主动触发页面刷新。 |

```java
private void updateState(State nextState, boolean shouldNotify) {
    state = nextState;
    if (shouldNotify) {
        onChange.accept(state);
    }
}
```

`shouldNotify` 控制的是页面回调，不控制是否发送网络消息。发送仍由 `reportScore()` 中的 `client.send(...)` 负责，因此减少页面刷新不会漏报分数。

## 11. BattleClient.java

前一节决定**要发什么消息**，这个文件负责**把消息写进 TCP 连接，或从连接里读出来**。它有一条线程读、一条线程写。读线程等服务器消息时，写线程还可以发出本机分数。 [BattleClient.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/network/BattleClient.java)

### 1–100 行 · 打开连接、接收与解析消息

| 行 | 这行在做什么 |
| --- | --- |
| 1、3–8 | 声明网络包，引入日志、JSON、消息类型和默认对战端口。 |
| 9–16 | 引入文字读写、异常、网络地址和 `Socket`，约定按 UTF-8 读写文字。 |
| 17–21 | 引入线程池、任务被拒绝时的异常、可安全比较并修改的布尔值、接收消息的 `Consumer`。 |
| 27–32 | 定义类、日志标签、`Socket`、单线程读写队列和关闭标记。`new Socket()` 先创建对象，真正建连发生在 64 行。 |
| 33–35 | 保存收消息和处理断开的回调，以及写文字的 `output`。读线程准备 `output`，写线程读取它，因此声明为 `volatile`。 |
| 43–46 | 构造方法保存 `BattleMatch` 提供的两个后台回调。 |
| 53–55 | `connect(host)` 把连接和接收循环交给读线程。 |
| 62–66 | 用地址和 `BATTLE_PORT` 建连，等待上限为 5000 毫秒；连上后启用小消息及时发送并记录日志。 |
| 67–70 | 初始化 UTF-8 输出流和按行读取的输入流，输入流由资源管理块负责关闭。 |
| 71–75 | 接收循环只负责逐行读取、调用 `parseMessage()` 并转交有效消息。输入结束时退出循环。 |
| 76–83 | 连接、读取或解析失败时保留原有日志处理；正常结束或异常都在 `finally` 调用 `disconnect()`。 |
| 93–100 | `parseMessage()` 解析 JSON 并检查消息类型；`RESULT` 还必须包含胜负。解析或校验失败会抛回接收循环，由同一清理路径收尾。 |

```java
while ((line = input.readLine()) != null) {
    onMessage.accept(parseMessage(line));
}
```

例如收到 `RESULT` 且没有 `outcome`，`parseMessage()` 抛出 `IOException`，消息不会交给页面；接收循环记录失败并在 `finally` 清理连接。这里只提取原有校验，没有新增协议字段或改变合法消息的范围。

### 107–165 行 · 发分数消息并收尾

| 行 | 这行在做什么 |
| --- | --- |
| 107–113 | `send()` 把任务交给写线程，队列关闭后拒绝任务时安全忽略。 |
| 120–124 | `writeMessage()` 将 JSON、换行和缓冲中的内容依次发送，保留原有消息边界。 |
| 125–131 | 写入失败时记录错误并进入断开清理。 |
| 134–138 | `disconnect()` 仅在 `stop()` 首次成功时通知异常断线。 |
| 145–148 | 用 `compareAndSet(false, true)` 保证多个线程同时收尾时，只有一个继续清理。 |
| 149–158 | 关闭 `Socket`，即使关闭报错仍在 `finally` 停掉读写队列，返回本次是否负责清理。 |
| 161–165 | 页面退出或正常结算调用 `close()`，只清理资源，不主动通知异常断线。 |

```java
output.write(Json.encode(message));
output.newLine();
output.flush();
```

比如甲从 20 分变到 30 分，发出的是携带总分 30 的 `SCORE` 消息。服务器 [BattleServer.java](#2-battleserverjava) 用 `readLine()` 接住一整行。反过来，服务器回一行 `OPPONENT`，客户端的读线程用同样的方式收到它。

## 12. CloudRankActivity.java

这是云排行榜页面。它自己能读实验四的本地记录，联网时会交给下一节的 `CloudRankClient`。**从甲手机里选成绩用本地 SQLite，上传和刷新榜单才访问服务端。** [CloudRankActivity.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/CloudRankActivity.java)

### 1–121 行 · 进入页面、连接按钮和列表

| 行 | 这行在做什么 |
| --- | --- |
| 1、3–14 | 声明包，引入页面、弹窗、跳转请求、数据库异常、日志和控件。 |
| 16–23 | 引入难度、云榜记录、上传数据、HTTP 客户端，以及实验四已有的列表适配器和本地数据库。 |
| 25–31 | 引入网络异常、以枚举为键的表、列表、后台队列和列表转换工具。 |
| 37–41 | 定义云榜页面，准备地址和难度的参数名、单线程任务队列、难度对应的按钮表。 |
| 43–49 | 保存当前难度、网络对象、本地数据库、列表适配器、提示文字、刷新和上传按钮。默认先看简单榜。 |
| 58–60 | 在主菜单创建跳转请求，用 `host` 参数携带服务器地址。 |
| 67–74 | 页面创建时沿用榜单布局。有恢复状态时把上次选择的难度读回来。 |
| 75–79 | 用地址创建 `CloudRankClient`，再取得这台手机自己的 SQLite。绑定页面控件后发出查询。 |
| 82–89 | 设置标题、返回按钮，隐藏本地榜的操作列。显示刷新按钮，点它就重新查询。 |
| 90–93 | 把底部按钮改为「上传本地成绩」，点击后调用 `pickLocalScore()`。 |
| 95–98 | 复用实验四的 `RankAdapter`。传入 `null` 表示没有删除操作，列表空时显示提示文字。 |
| 100–107 | 用三种难度做键，分别存起按钮。循环登记按钮点击动作，并标出当前选中的难度。 |
| 114–121 | 点当前难度时直接返回；点不同难度时先更新按钮状态，再查询新榜单。 |

### 124–199 行 · 查榜、统一提示、挑选并上传

| 行 | 这行在做什么 |
| --- | --- |
| 124–127 | 保存当前要查的难度，调用 `showStatus()` 显示加载提示并关闭旧重试动作，再清空旧列表。 |
| 128–130 | 将查榜任务、成功后的 `showRanking()` 和失败提示一起交给 `runRequest()`。点「普通」时查询参数为 `NORMAL`。 |
| 137–143 | `showRanking()` 恢复空榜提示，把 `CloudScore` 转成共用适配器认识的 `RankEntry`。有记录时列表会遮住空榜提示。 |
| 151–155 | `showStatus()` 集中处理提示文字和点击动作；失败时允许重试，加载或成功时清除旧动作。 |
| 158–162 | 上传前读取当前难度的本地成绩，成功后把列表交给 `showScorePicker()`。 |
| 170–174 | 对应难度没有本地成绩时显示提示，直接返回。 |
| 175–177 | 把成绩转换为选项文字，例如「甲 · 30 分」。`String[]::new` 为 `toArray()` 创建文字数组。 |
| 178–183 | 显示选择框。Android 传入选项编号 `position`，用它从 `entries` 找回完整记录再上传。 |
| 191–199 | 发送所选记录的局编号、难度、姓名和分数。上传成功提示并重新查榜，失败时保留当前列表并提示错误。 |

```java
.setItems(choices, (dialog, position) -> uploadScore(mode, entries.get(position)))
```

例如甲点了「甲 · 30 分」，弹窗把它在数组中的位置传给 `position`。菜单上的这一行文字对应 `entries` 中的一条完整记录，那才是要上传的数据。

### 209–291 行 · 统一请求前后处理与页面生命周期

| 行 | 这行在做什么 |
| --- | --- |
| 209–210 | `runRequest()` 接收任务及成功、失败回调，统一禁用按钮；`T` 表示结果类型。 |
| 211–215 | 后台线程执行 `request.run()`，成功时把消费结果的动作保存为 `update`，此时还不操作界面。 |
| 216–219 | 网络、参数或数据库异常时记录日志，把 `onError` 选为本次收尾动作。 |
| 220–222 | 成功和失败共用一次 `finishRequest(update)`，避免两条路径分别安排主线程收尾。 |
| 229–236 | 回到主线程后先检查页面是否有效，再解除忙碌状态并执行结果动作。 |
| 243–248 | `setBusy()` 统一启停提示区、刷新、上传和难度按钮。 |
| 255–257 | `toast()` 根据资源编号显示短提示。 |
| 264–268 | 页面重建前保存当前难度。 |
| 271–275 | 页面销毁时停止后台队列并取消尚未执行的任务。 |
| 282、289–291 | `Request<T>` 约定可抛出 `IOException` 的 `run()`，允许将网络调用写成 Lambda。 |

```java
runRequest(() -> client.list(mode.name()), this::showRanking,
        () -> showStatus(R.string.cloud_load_failed, true));
```

例如查普通榜时，先显示加载提示并锁定按钮；后台成功就由 `showRanking()` 更新列表，失败就显示可点击重试的提示。两种结果都经过 `finishRequest()` 检查页面状态并恢复按钮。上传成功后仍会调用 `loadRanking()`，因此刷新请求完成前按钮保持禁用；上传失败只提示错误，不清空已有榜单。

## 13. CloudRankClient.java

这个类只负责**准备 HTTP 请求、发给云榜、读回结果**。它由上一节安排在后台线程调用。可以对照服务端的 [RankHttpServer.java](#4-rankhttpserverjava) 看，一边在发请求，另一边正好在收。 [CloudRankClient.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/network/CloudRankClient.java)

### 1–38 行 · 设置地址并查询榜单

| 行 | 这行在做什么 |
| --- | --- |
| 1、3–7 | 声明网络包，引入云榜记录、上传数据、端口配置和 JSON 工具。 |
| 8–17 | 引入 HTTP 连接、地址表示、读文字、字符编码和转换列表需要的 Java 类型。 |
| 19–24 | 构造方法把菜单传来的 `host` 存起来，例如 `10.0.2.2`。同一个页面接着查榜、上传时会使用这个服务器地址。 |
| 26–29 | `list()` 按当前难度拼出 `difficulty=NORMAL` 之类的查询条件。HTTP 默认方法是 GET，先检查响应码是否表示成功。 |
| 30–32 | 从成功响应读取正文，把收到的 UTF-8 文本各行合起来。 |
| 33–38 | 把 JSON 结果解析成 `CloudScore` 数组并转成列表。结束时关闭读取对象和这次 HTTP 连接。 |

### 40–76 行 · 上传正文、处理状态码

| 行 | 这行在做什么 |
| --- | --- |
| 40–43 | `upload()` 收到用户选中的成绩，准备一次 HTTP 请求，把记录编码成 UTF-8 JSON 字节。 |
| 44–47 | 请求方法改为 `POST`，打开输出，告诉服务端正文格式和字节数。 |
| 48–50 | 从连接拿到输出流，把 JSON 正文写进去。资源管理块在写完后关闭输出流。 |
| 51–55 | 查看服务器返回的状态码，结束时关闭连接。云榜页用调用是否成功来决定显示哪种提示。 |
| 57–61 | `open()` 将 `http`、服务器地址、`8080`、`/api/ranks` 和查询条件拼起来，准备一条 HTTP 连接。查询普通榜时完整地址的末尾是 `/api/ranks?difficulty=NORMAL`。上传时 `query` 为 `null`。 |
| 62–68 | 连接和读取超时各设为 5 秒。把连接交回调用者。网址格式无效时转成 `IOException`，由上层处理。 |
| 70–71 | `requireSuccess()` 读取服务器回给这次请求的数字。 |
| 72–76 | `200` 到 `299` 都算成功。比如查榜 `200`、重复上传 `200`、新建记录 `201`。碰到 `400`、`404` 或 `500` 就抛异常，云榜页进入失败处理。 |

```java
int status = connection.getResponseCode();
if (status < 200 || status >= 300) {
    throw new IOException("Ranking server returned HTTP " + status);
}
```

再走一次完整的云榜例子。甲选中本地 30 分，页面让 `CloudRankClient.upload()` 用 POST 写正文，服务端回 `201`。甲的页面收到成功后走 `loadRanking()`，乙也可以在自己的页面点刷新。两次查询都由 `CloudRankClient.list()` 用 GET 向同一个服务端查普通榜。

## 运行与验证

1. 在 `AircraftWar2026` 工程目录使用 JDK 17 或以上运行 `./gradlew :server:run`。看到两个端口的启动信息后，保持运行。需要独立脚本时，可以用 `./gradlew :server:installDist`，脚本在 `server/build/install/server/bin/server`。
2. 两台模拟器都填 `10.0.2.2`，先让甲等待，再让乙连进来。制造一次非零得分并观察对手分数，再让双方阵亡，核对两个结算窗口。真机与电脑同一 Wi-Fi 时，填运行服务端的电脑在局域网的 IP。
3. 保存甲的成绩，在普通云榜中上传。乙选择同一难度并刷新。重复上传同一局可以复查是否去重。
4. 要单独跑服务端测试，在工程目录执行 `./gradlew :server:test`。`BattleServerTest` 检查配对、双方视角的结算和断开处理。`RankHttpServerTest` 检查榜单排序、去重、重启持久化和错误提交。 [BattleServerTest.java](../../AircraftWar2026/server/src/test/java/edu/hitsz/aircraftwar/server/BattleServerTest.java) · [RankHttpServerTest.java](../../AircraftWar2026/server/src/test/java/edu/hitsz/aircraftwar/server/RankHttpServerTest.java)

补写客户端讲解时重新运行了 `:app:testDebugUnitTest` 和 `:server:test`，14 项 Android 单元测试和 4 项服务端测试均通过。之前的双模拟器联调和验收彩排均验证过实时分数、双方结算和跨设备查榜。两次结算样例分别为 110∶0 和 130∶0，对端按相反顺序显示。真机局域网连接仍待实测。

### BattleMatch 状态更新重构的回归检查（2026-12-10）

新增 [BattleMatchTest.java](../../AircraftWar2026/app/src/androidTest/java/edu/hitsz/aircraftwar/network/BattleMatchTest.java) 的 5 项设备测试，在重构前后的版本上均通过。测试在模拟器内建立真实回环 TCP 连接，用任务队列模拟页面线程的串行调度，不依赖外部服务器，也没有新增生产接口：

1. 等待时不上报，进行中只发送变化的分数；普通报分更新记录但不回调页面，同分阵亡仍发送 `DEAD` 并通知一次。
2. 本机阵亡后仍能更新对手分数；收到结果时保留最终分数与胜负，忽略已排队的后续对手消息。
3. 对手离开时保留已知分数、通知中止并关闭连接。
4. 连接断开时保留已知分数并通知页面，随后主动关闭不会重复通知。
5. 页面先关闭、开局回调后执行时，状态和页面通知均不再变化。

在纯英文临时目录复制同一份工程运行检查，避免 Windows 的中文路径限制，未修改构建配置。已通过调试 APK 构建、`lintDebug`、14 项游戏规则单元测试，以及 API 36 模拟器的 14 项设备测试（本轮新增 5 项，原有 9 项）。`:server:test` 复用已通过的 4 项测试结果。本轮未重做完整双模拟器对战或真机局域网联调。

```powershell
.\gradlew.bat :app:testDebugUnitTest :server:test :app:assembleDebug :app:lintDebug :app:connectedDebugAndroidTest
```

### CloudRankActivity 请求整理的回归检查（2026-12-11）

本轮只整理云榜页面内部实现：提示与重试动作由 `showStatus()` 管理，成功数据由 `showRanking()` 展示；请求统一经过“禁用按钮 → 后台执行 → 选择成功或失败动作 → 主线程检查页面、恢复按钮并执行动作”。上传成功后仍会查榜，上传失败仍保留当前列表，HTTP 客户端、协议和本地数据库接口均未改动。

新增 [CloudRankActivityTest.java](../../AircraftWar2026/app/src/androidTest/java/edu/hitsz/aircraftwar/CloudRankActivityTest.java) 的 4 项设备测试，在重构前后均通过。测试在模拟器内使用回环 HTTP 测试端，检查真实页面的加载与按钮禁用、切难度与空榜、失败点击重试、上传原局编号和分数、上传成功后继续查榜，以及上传失败后恢复按钮并保留列表。选择记录时通过文字节点的屏幕范围点选，不增加生产测试接口。

在英文临时目录中的同一份源码上，调试 APK 构建、`lintDebug`、14 项游戏规则测试和 API 36 模拟器的 18 项设备测试通过；`:server:test` 复用已通过的 4 项结果。本轮未重做完整双机对战、真机或远程云服务联调。

### BattleClient 解析拆分与联合回归检查（2026-12-11）

本轮仅将原有 JSON 解析和协议必填检查提取到私有的 `parseMessage()`。接收循环仍持有原来的资源管理块、异常捕获和 `finally`；主动关闭与异常断开仍分别处理，读写队列和关闭标记保持原样。

新增 [BattleClientTest.java](../../AircraftWar2026/app/src/androidTest/java/edu/hitsz/aircraftwar/network/BattleClientTest.java) 的 5 项设备测试，在拆分前后的版本上均通过。测试使用模拟器内的回环 TCP 连接，覆盖合法消息顺序与报分换行、无效 JSON、缺少消息类型、结算缺少胜负、输入结束后的连接关闭和单次断线通知，也检查主动关闭后不会通知异常断线且迟到发送可安全忽略。

同时强化云榜的上传失败用例：初始榜单已有 `ExistingPilot` 的 90 分，另一条成绩上传失败后仍保留原记录。该断言也在云榜重构前的版本上验证通过。

最终联合检查使用与仓库一致的源码，在英文临时目录完成调试 APK 构建、`lintDebug`、14 项游戏规则测试和 API 36 模拟器的 23 项设备测试，全部通过；服务端任务复用已通过的 4 项结果。新增的云榜 4 项与 Socket 5 项均在各自重构前后通过。未重做完整双机对战、真机或远程服务联调。

## 看完后怎么串起来讲

1. **点联机到进房**。说出 `GameServer.main()`、`BattleServer.serve()`、`join()`、`BattleRoom.start()` 之间谁调用谁。
2. **得分到结算**。从 `BattleServer.handle()` 的 `readLine()` 讲到 `BattleRoom.receive()`。找到判断两人阵亡的条件，解释为什么只有一个人阵亡时会继续转发，双方都阵亡才发结算。
3. **上传到查榜**。从 `RankHttpServer.handle()` 区分 `POST` 和 `GET`，再打开 `CloudRanks.save()` 和 `list()`。讲清同一个局编号为什么只插一次，以及普通榜如何筛选难度。
4. **手机怎样把后台收到的数据画出来**。联机从 `BattleClient` 读到一条消息，沿着 `BattleMatch` 找到 `GameActivity.renderBattle()`。云榜从 `CloudRankClient` 拿到列表，沿着 `finishRequest()` 找到回主线程刷新列表的地方。

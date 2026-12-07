# 实验四 · 本地排行榜与 SQLite（逐行讲解）

## 任务概述

从主菜单打开本地排行榜，可以按「简单」「普通」「困难」分别查看保存在手机本地 SQLite 数据库中的成绩。玩家既可以在对局结算时点「记录成绩」带入本局分数补填姓名，也可以用底部的「添加记录」手动录入；榜单按分数降序排列，第一名高亮，每条记录支持二次确认后删除，关闭应用重开数据依然保留。

## 关键概念

- **SQLite 与 SQLiteOpenHelper**：Android 内置的轻量级关系型数据库，保存在应用私有目录 `/data/data/edu.hitsz.aircraftwar/databases/rank.db`。`SQLiteOpenHelper` 在首次打开数据库时自动回调 `onCreate()` 建表。
- **DAO（数据访问对象）**：页面只依赖接口 `RankDao`，具体读写由 `SQLiteRankDao` 完成，把界面与存储实现分开。
- **ListView、Adapter 与 ViewHolder（`RowViews`）**：`ListView` 负责滚动展示列表，`RankAdapter` 负责把 `RankEntry` 填入每一行，并借助 `convertView` 和 `setTag()` 复用滑出屏幕的行视图。
- **单线程后台队列与版本号防乱序**：所有 SQLite 读写都在静态单线程队列 `DATABASE_QUEUE` 上按提交顺序串行执行，再用 `Handler` 把结果交回主线程；快速切换难度时通过递增 `queryVersion` 丢弃迟到的旧查询结果。

## 实现概览与阅读顺序

打开源码前先看类和方法上的 `/** ... */`（Javadoc）。表里的行号对应当前带 Javadoc 的源码，按 **“数据模型 → 存储接口与 SQLite 实现 → 录入弹窗与列表适配器 → 排行榜页面总控”** 顺序阅读，并用 **“普通难度打了 70 分 → 结算保存 → 刷新排序 → 删除记录”** 这条主线贯穿：

| 阅读顺序 | 对应文件 | 先回答一个问题 |
| --- | --- | --- |
| 1 | [RankEntry.java](#1-rankentryjava) | 排行榜上的一条记录包含哪 5 个字段，各自有什么用？ |
| 2 | [RankDao.java](#2-rankdaojava) | 为什么先定义接口，再写 SQLite 实现类？ |
| 3 | [SQLiteRankDao.java](#3-sqliterankdaojava) | 表和索引怎么建？同一局怎么防重复？按什么规则排序和删除？ |
| 4 | [RankEntryDialog.java](#4-rankentrydialogjava) | 弹窗怎么区分“结算补填姓名”和“手动添加”并校验输入？ |
| 5 | [RankAdapter.java](#5-rankadapterjava) | 一条记录怎么画成一行，滚动时为什么不会把第一名高亮错乱？ |
| 6 | [RankActivity.java](#6-rankactivityjava) | 页面怎么把读写排到后台线程，再安全回到主线程刷新界面？ |

---

## 1. RankEntry.java

用 Java `record` 定义不可变的单条排行记录，同时给本地排行榜和实验五的云排行榜适配器复用。 [RankEntry.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/rank/RankEntry.java)

### 1–13 行 · 单条成绩的数据模型

| 行 | 这行在做什么 |
| --- | --- |
| 1 | 声明包名 `edu.hitsz.aircraftwar.rank`。 |
| 12–13 | 声明 `public record RankEntry(...)`。Java 会自动生成全参构造方法以及 `id()`、`name()`、`score()`、`playedAt()`、`roundId()` 五个只读取值方法。其中 `id` 是数据库主键 `_id`（删除时唯一定位），`roundId` 是对局 UUID（防止同一局重复存分或重复上传云榜）。 |

---

## 2. RankDao.java

约定排行榜数据层必须提供的三个动作：查榜、保存、删除。 [RankDao.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/rank/RankDao.java)

### 1–36 行 · 数据访问接口

| 行 | 这行在做什么 |
| --- | --- |
| 1、3、5 | 声明包名，引入 `Difficulty` 和泛型列表 `List`。 |
| 10 | 定义公开接口 `RankDao`。`RankActivity` 和 `CloudRankActivity` 都面向这个接口编程。 |
| 17 | `list(Difficulty difficulty)`：按难度返回已排好序的 `List<RankEntry>`。 |
| 28 | `save(...)`：把难度、局编号、姓名、分数和时间戳写入存储层。 |
| 35 | `delete(long id)`：按数据库行编号删除一条记录。 |

---

## 3. SQLiteRankDao.java

基于 Android `SQLiteOpenHelper` 实现 `RankDao`，负责建表、防重写入、排序查询和精确删除。 [SQLiteRankDao.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/rank/SQLiteRankDao.java)

### 1–78 行 · 单例获取、建表与版本升级

| 行 | 这行在做什么 |
| --- | --- |
| 1、3–11 | 声明包名，引入 `Context`、`Cursor`、`SQLiteDatabase`、`SQLiteOpenHelper`、`Difficulty` 和列表类。 |
| 17–20 | 继承 `SQLiteOpenHelper` 并实现 `RankDao`；定义表名 `rank_entries`、数据库版本号 `VERSION = 1` 和静态单例字段 `instance`。 |
| 28–33 | `getInstance()` 用 `synchronized` 保证多线程只创建一次数据库实例。注意第 30 行传入 `context.getApplicationContext()` 而不是页面 `Activity`，防止静态单例长期持有页面引用造成内存泄漏。 |
| 41–43 | 包级构造方法，把数据库文件名传给父类 `super(context, databaseName, null, VERSION)`；测试代码（`SQLiteRankDaoTest`）可以传入独立文件名，避免污染真实数据。 |
| 50–52 | `onCreate()` 只在设备首次打开数据库、文件尚不存在时由 Android 自动调用一次。 |
| 53–61 | 执行建表 SQL（三个引号 `"""` 是 Java 多行文本块）：`_id` 自增主键、`difficulty` 难度文本、`round_id` 唯一约束、`name` 非空、`score` 附带 `CHECK (score >= 0)` 拒绝负分、`played_at` 记录时间戳。 |
| 62–65 | 创建复合索引 `rank_order (difficulty, score DESC, played_at, _id)`，和查询时的过滤与排序顺序完全一致，加快查榜速度。 |
| 74–78 | `onUpgrade()` 在未来版本号升高时被系统调用；目前未编写迁移脚本，直接抛异常提醒开发者显式处理升级。 |

### 86–129 行 · 查询、防重保存与按 ID 删除

| 行 | 这行在做什么 |
| --- | --- |
| 86–90 | `list()` 准备空列表、要读取的 5 列列名数组 `columns`，以及绑定到 `?` 的筛选参数 `filter = {difficulty.name()}`（例如 `"NORMAL"`）。 |
| 91–92 | 调用 `getReadableDatabase().query(...)` 执行条件查询：`WHERE difficulty = ?`，排序规则为 `score DESC, played_at ASC, _id ASC`（高分在前、同分早交在前、时间也相同按行号排）。`try (Cursor cursor = ...)` 保证游标用完自动关闭。 |
| 93–97 | `cursor.moveToNext()` 逐行推进游标，按列下标 `0` 到 `4` 读出字段拼成 `RankEntry` 放进列表。 |
| 98–99 | 返回排好序的结果列表。 |
| 110–118 | `save()` 使用带 `?` 占位符的参数化 SQL 写入 5 个字段，避免姓名中含引号破坏 SQL；`ON CONFLICT (round_id) DO NOTHING` 保证同一局编号（比如旋转屏幕恢复后重试）不会插入第二条重复记录。 |
| 125–129 | `delete(long id)` 按主键 `_id = ?` 精确删掉那一行，即使榜上有两条同名同分记录也不会误删另一条。 |

```java
getWritableDatabase().execSQL("""
        INSERT INTO rank_entries (difficulty, round_id, name, score, played_at)
        VALUES (?, ?, ?, ?, ?)
        ON CONFLICT (round_id) DO NOTHING
        """, new Object[]{difficulty.name(), roundId, name, score, playedAt});
```

---

## 4. RankEntryDialog.java

本地排行榜的成绩录入弹窗，布局定义在 [dialog_rank_entry.xml](../../AircraftWar2026/app/src/main/res/layout/dialog_rank_entry.xml)。它同时服务“结算保存（锁定分数）”和“手动添加（自由填分）”两种场景。 [RankEntryDialog.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/rank/RankEntryDialog.java)

### 1–56 行 · 构建并展示录入弹窗

| 行 | 这行在做什么 |
| --- | --- |
| 1、3–12 | 声明包名，引入 `Activity`、`AlertDialog`、输入长度过滤器 `InputFilter`、控件类以及双参回调 `BiConsumer`。 |
| 18–23 | 保存宿主 `activity`、弹窗对象 `dialog`、姓名输入框 `nameInput`、分数输入框 `scoreInput` 和传入的本局分数 `roundScore`。 |
| 32–35 | 构造方法保存字段，并用 `getLayoutInflater().inflate(...)` 把 `dialog_rank_entry.xml` 加载成视图对象 `form`。 |
| 36–39 | 找到姓名和分数两个输入框，分别通过 `LengthFilter` 限制姓名最多 20 字、分数最多 10 位数字。 |
| 41–46 | 如果 `roundScore >= 0`（从游戏结算带过来的真实分数，包括 0 分），就把只读文本 `entry_final_score` 显示出来并填上「本局得分 XX」，同时隐藏分数输入框 `scoreInput`。 |
| 48–54 | 创建并显示 `AlertDialog`：按是否带本局分数选标题（“记录成绩”或“添加记录”）。注意第 52 行「保存」按钮监听先传 `null`。 |
| 55–56 | 弹窗 `show()` 之后，单独给确认按钮设置点击监听 `view -> submit(onSave)`。这样输入不合法时弹窗**不会自动关闭**，用户可以就地修改后重提交。 |

### 63–111 行 · 表单校验与写库期间锁定

| 行 | 这行在做什么 |
| --- | --- |
| 63–69 | `submit()` 取出姓名并 `trim()` 去首尾空白；若为空，在姓名框上显示错误提示、把光标移回并 `return` 提前终止。 |
| 71–76 | 结算模式直接取 `roundScore`；手动模式用 `Integer.parseInt()` 把输入文字转为整数，若小于 0 也主动抛出 `NumberFormatException`。 |
| 77–81 | 捕获非法数字（空串、字母、溢出或负数），在分数框显示错误提示、聚焦并提前返回。 |
| 82–83 | 两项都合法时调用 `onSave.accept(name, score)`，把结果交回 `RankActivity` 去写库。 |
| 90–96 | `setSaving(isSaving)` 在后台写库时禁用返回键取消、保存/取消按钮和两个输入框，防止连点重复提交。 |
| 103–105 | `onDismiss()` 登记弹窗关闭后的回调，让页面清理 `entryDialog` 引用和待保存状态。 |
| 108–111 | `dismiss()` 关闭弹窗，保存成功后由页面调用。 |

---

## 5. RankAdapter.java

把 `List<RankEntry>` 渲染到 `ListView` 的每一行，单行布局在 [row_rank.xml](../../AircraftWar2026/app/src/main/res/layout/row_rank.xml)。实验五的云排行榜也直接复用这个适配器。 [RankAdapter.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/rank/RankAdapter.java)

### 1–92 行 · 数据源与稳定行 ID

| 行 | 这行在做什么 |
| --- | --- |
| 1、3–17 | 声明包名，引入布局填充器 `LayoutInflater`、`BaseAdapter`、日期与整数格式化器以及 `Consumer`。 |
| 23–29 | 继承 `BaseAdapter`；准备布局填充器、删除回调 `onDelete`、本地化数字和日期时间格式化器，以及当前展示列表 `records`（初始为空列表 `List.of()`）。 |
| 37–40 | 构造方法获取 `LayoutInflater` 并保存 `onDelete`（云榜传 `null` 表示不显示删除按钮）。 |
| 47–50 | `replaceRecords()` 替换内存列表并调 `notifyDataSetChanged()`，通知 `ListView` 按新数据重绘。 |
| 57–60 | `getCount()` 告诉 `ListView` 当前一共有几行。 |
| 68–71 | `getItem(position)` 返回第 `position` 行的 `RankEntry`。 |
| 79–82 | `getItemId(position)` 返回该条记录的数据库主键 `id()`。 |
| 89–92 | `hasStableIds()` 返回 `true`，告诉 `ListView` 每条记录的 ID 长期稳定对应同一条数据。 |

### 102–145 行 · 视图复用、第一名高亮与删除按钮绑定

| 行 | 这行在做什么 |
| --- | --- |
| 102–111 | `getView()` 在滚动展示某行时由 `ListView` 调用。若系统交来的旧行 `convertView` 为 `null`，才调用 `inflate(R.layout.row_rank, parent, false)` 新建行视图，并把 5 个子控件打包进 `RowViews` 存进 `row.setTag(...)`，后续复用直接取用、无需反复 `findViewById`。 |
| 113–115 | 取出缓存的 `RowViews`、当前行的 `entry` 和 `context`。 |
| 116–119 | 判断 `position == 0` 是否是第一名：第一名使用金色边框背景 `rank_leader` 和高亮名次色 `leader`，其余行用普通卡片 `panel` 和 `accent`；显示名次为 `position + 1`。每一行无论是否复用都会重新覆盖样式，避免滑出屏幕的第一名样式残留到别的行上。 |
| 120–122 | 填入玩家姓名、格式化后的记录时间和格式化后的分数。 |
| 123–129 | 若 `onDelete == null`（云榜只读模式），直接隐藏删除按钮；否则设置无障碍描述，并把点击事件重新绑定到当前这一行的 `entry`。 |
| 130–131 | 把填好数据的行视图 `row` 返回给 `ListView` 显示。 |
| 142–145 | 定义私有 `record RowViews`，集中保存一行的 5 个控件引用。 |

---

## 6. RankActivity.java

本地排行榜页面总控，负责三个难度标签切换、与 `RankEntryDialog` / `RankAdapter` 协作、在单线程后台队列执行 SQLite 读写并切回主线程刷新。布局在 [activity_rank.xml](../../AircraftWar2026/app/src/main/res/layout/activity_rank.xml)。 [RankActivity.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/RankActivity.java)

### 1–106 行 · 线程队列、跳转入口与页面初始化

| 行 | 这行在做什么 |
| --- | --- |
| 1、3–30 | 声明包名，引入页面、对话框、`SQLException`、主线程 `Handler`、`ExecutorService` 及函数式接口 `Consumer` / `Supplier`。 |
| 36–41 | 定义键名常量（`difficulty`、`score`、`round_id`）及无待保存分数标记 `NO_PENDING_SCORE = -1`。 |
| 44–45 | 创建进程级单线程队列 `DATABASE_QUEUE`（线程名 `AircraftWar-RankDB`）。即使排行榜页面被旋转重建，所有读写也仍排在同一条队列里按顺序执行，不会发生并发锁库。 |
| 47–59 | 声明主线程 `mainHandler`、难度按钮表 `filters`、DAO、适配器、状态文字、添加按钮、当前难度、待保存成绩与局编号、写库标记 `isWriting`、查询版本号 `queryVersion` 和当前弹窗引用。 |
| 68–70 | `createIntent()` 供主菜单打开排行榜，带入默认难度。 |
| 81–83 | `createResultIntent()` 供 `GameActivity` 结算跳转，额外带入本局得分和 `roundId`。 |
| 90–99 | `onCreate()` 加载 `activity_rank.xml`、适配安全区边距；优先从 `savedInstanceState`（否则从 `Intent`）恢复 `difficulty`、`pendingScore`、`pendingRoundId`，并通过 `SQLiteRankDao.getInstance(this)` 获取数据库对象。 |
| 101–106 | 绑定控件、触发首次查榜；如果带着待保存的结算成绩进入（`pendingScore >= 0 && pendingRoundId != null`），立刻弹出录入姓名框。 |

### 109–204 行 · 控件绑定、切换难度、查榜、录入与删除

| 行 | 这行在做什么 |
| --- | --- |
| 109–118 | `setupViews()` 绑定状态提示、底部「添加记录」按钮（手动录入时传入 `-1` 和新生成的 UUID）、返回按钮，以及 `ListView` 与 `RankAdapter`（把 `this::confirmDelete` 传给删除回调，并把 `status` 设为列表空视图）。 |
| 120–127 | 把三个难度按钮存入 `filters`，设置当前选中态，并为每个按钮注册 `selectDifficulty(mode)`。 |
| 134–141 | `selectDifficulty()` 在点击的不是当前难度且不在写库期间时，切换 `difficulty`、更新按钮选中样式并重新查榜。 |
| 144–158 | `loadRanking()` 先把 `queryVersion` 加 1 存入局部变量 `version`，切到“正在读取”并清空旧列表，再在后台调 `dao.list(requested)`。回调回主线程时，只有 `version == queryVersion` 才更新界面，防止快速从「普通」切到「困难」时，慢返回的普通榜把困难榜覆盖掉。 |
| 166–178 | `showEntryDialog()` 防止写库中或重复弹窗；弹窗校验通过后记录当前时间戳 `playedAt`，调 `saveChange()` 保存并重查榜单，成功后清空待保存状态并关闭弹窗。 |
| 179–186 | 注册弹窗关闭回调：无论点保存还是点取消，都清空 `entryDialog` 引用；若为结算弹窗，同时清空 `pendingScore` 避免重建时反复弹出。 |
| 193–204 | `confirmDelete()` 在非写库状态下弹出二次确认框；用户点「删除」后调 `saveChange(() -> dao.delete(entry.id()), () -> {})` 删库并重查。 |

### 212–309 行 · 合并写库重查、后台调度与状态保存

| 行 | 这行在做什么 |
| --- | --- |
| 212–226 | `saveChange()` 先调 `setWriting(true)` 锁定界面，然后在**同一次**后台任务里顺序执行 `change.run()`（写入或删除）和 `dao.list(requested)`（立刻查最新排名）；成功回到主线程解锁、刷新列表并跑收尾动作，失败则解锁并弹 `Toast` 提示。 |
| 233–240 | `setWriting()` 统一禁用或恢复添加按钮、三个难度标签以及打开着的录入弹窗。 |
| 247–250 | `showRecords()` 把空视图文案切回“暂无记录”，再把最新列表交给 `adapter.replaceRecords()`。 |
| 258–262 | `showStatus()` 更新空视图文字；查询失败时（`isRetry == true`）给提示文字挂上点击重试 `loadRanking()`。 |
| 272–282 | `runOnDatabase()` 把 `Supplier<T> task` 投递到 `DATABASE_QUEUE` 执行；成功拿到结果后经 `onActiveScreen()` 交给主线程的 `onSuccess`，捕获 `SQLException` 则打日志并走 `onError`。 |
| 289–295 | `onActiveScreen()` 用 `mainHandler.post()` 切回主线程，并检查 `!isDestroyed() && !isFinishing()` 确认页面还没关闭再修改控件。 |
| 302–309 | `onSaveInstanceState()` 在页面重建前保存当前难度与尚未提交的结算分数和局编号。 |

```java
runOnDatabase(() -> {
    change.run();
    return dao.list(requested);
}, records -> {
    setWriting(false);
    showRecords(records);
    onSuccess.run();
}, ...);
```

把修改和重查放进同一个 `DATABASE_QUEUE` 任务里，可以确保用户点保存或删除后看到的列表，一定严格反映刚刚完成的数据库变更。

---

## 运行与验证

1. 从主菜单打开本地排行榜，确认空榜提示；点「添加记录」在简单榜录入多条不同分数以及两条同名同分记录，核对降序排列、第一名高亮，并删除其中一条确认另一条仍在且名次自动重排。
2. 切到困难榜确认三档难度彼此独立；彻底杀死应用后重开，确认已保存记录仍在、已删除记录不会回来。
3. 打完一局游戏后点「记录成绩」，确认弹窗锁定了本局分数、只需输入姓名；先输入纯空格触发错误提示，再输入合法姓名保存。
4. 连接模拟器或真机运行 `./gradlew :app:connectedDebugAndroidTest`，`SQLiteRankDaoTest` 覆盖难度筛选、同分稳定排序、防重复存分、按行 ID 精确删除与重启持久化；本地单元测试 `./gradlew :app:testDebugUnitTest --offline` 也已通过。

## 小结

追踪一条 70 分的记录，能看清实验四的四个分层：`RankEntryDialog` 守住输入校验，`RankActivity` 用单线程队列 + 版本号协调异步读写，`SQLiteRankDao` 用 `round_id` 唯一约束和复合索引操作 `rank.db`，`RankAdapter` 用视图复用把结果渲染到屏幕上。

# 实验六 · 弹道与战斗特效

## 任务概述

替换英雄机与敌机的子弹贴图，以及回血、火力、超级火力、冻结和炸弹五种道具贴图。命中后仍存活的敌机会迸出火花，被击毁的敌机会播放火球爆炸。拾取炸弹时，从拾取位置画出扩散的冲击波，并在被炸毁的敌机处播放爆炸。

英雄弹使用蓝白长弹，敌机弹使用橙红短弹。五种道具分别用十字、箭头、闪电、雪花和引信表达用途。

## 关键概念

- **透明贴图**。PNG 可以用 Alpha 通道记录每个像素的透明程度。游戏把贴图叠在滚动背景上时，透明部分会露出底下的画面。
- **逻辑坐标与贴图像素**。贴图文件的大小决定图片包含多少细节。`Sprite` 的宽高用游戏场地的坐标表示，碰撞判断依据这个尺寸。例如英雄弹的新 PNG 是 40 × 100 像素，游戏里仍以 10 × 25 的逻辑宽高检测碰撞。
- **特效通知和动画**。规则代码只记录某帧发生了什么，以及它的位置。画面代码负责决定如何显示、持续多久。一次击毁只产生一次通知，动画会用多帧绘制同一效果。

## 实现概览

英雄弹击中敌机后，`GameSession` 先按已有规则扣血。如果敌机被击毁，记录敌机中心的位置并发出爆炸通知。如果敌机存活，记录子弹位置并发出命中通知。`GameRenderer` 画完飞机和子弹后，把通知交给 `CombatEffectsRenderer`。渲染器根据动画所处帧数调整大小与透明度，把效果叠加在战斗画面上。

拾取炸弹时走同一个流程。规则先产生冲击波通知，再逐架调用原有炸弹规则。阵亡、只是受伤和免疫三种结果各自对应不同的画面反馈。

## 关键代码

### 1. 怎样替换高清图并控制实际显示尺寸

下面是 `GameRenderer.drawSprite()`。传入画布、图片类型、对象中心坐标和显示倍率，方法用矩形指定画到哪里。 [GameRenderer.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/GameRenderer.java)

```java
private void drawSprite(Canvas canvas, Sprite sprite, int x, int y, float scale) {
    Bitmap bitmap = images.get(sprite);
    float halfWidth = sprite.width * scale / 2f;
    float halfHeight = sprite.height * scale / 2f;
    spriteBounds.set(x - halfWidth, y - halfHeight, x + halfWidth, y + halfHeight);
    canvas.drawBitmap(bitmap, null, spriteBounds, bitmapPaint);
}
```

- `images.get(sprite)` 用图像类型找到已载入内存的 `Bitmap`。同一个资源可以反复画，文件只在创建游戏画面时解码。
- `spriteBounds` 是一个矩形。`set()` 依次接受左、上、右、下边界，分别从中心坐标加减半宽和半高。传给 `drawBitmap()` 的第二个参数为 `null`，表示读取整张图片。
- 英雄弹的逻辑宽为 10，显示倍率为 1.24，所以实际会画成逻辑宽 12.4 的图形。碰撞仍读取 `Sprite` 的 10 × 25。子弹绘制前还会用速度向量计算角度，绘完恢复画布，随后绘制的对象继续使用原坐标系。 [Sprite.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/game/Sprite.java)

### 2. 击毁通知如何记录位置

`CombatEffect` 是 Java 的 record。圆括号声明了动画类型、位置和参考宽度，编译器会生成构造方法和 `x()` 等取值方法。`Kind` 是枚举，使调用方从命中、爆炸或冲击波中选一个确定的类型。 [CombatEffect.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/game/CombatEffect.java)

```java
private void emitEffect(CombatEffect.Kind kind, AbstractFlyingObject source) {
    frameEffects.add(new CombatEffect(kind, source.getLocationX(), source.getLocationY(),
            source.getSprite().width));
}
```

例如一颗伤害为 50 的英雄弹射中 30 生命的普通敌机。规则先标记子弹失效，再扣血。敌机失效后，会在它此刻的位置记录 `EXPLOSION`，并按已有规则加 10 分。通知中保存的是坐标值，所以即使敌机马上从列表里移除，画面仍能在刚才的位置展开爆炸。 [GameSession.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/game/GameSession.java)

### 3. 炸弹怎样为每一架受影响的敌机选择效果

`collectSupplies()` 识别到 `BOMB` 时调用下面的方法。`bomb` 是被玩家拾取的道具对象，扩散动画用它的中心作为起点。 [GameSession.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/game/GameSession.java)

```java
private void applyBomb(Supply bomb) {
    emitEffect(CombatEffect.Kind.BOMB_WAVE, bomb);
    for (AbstractEnemy enemy : enemies) {
        if (enemy.notValid()) {
            continue;
        }
        int previousHp = enemy.getHp();
        enemy.onBomb();
        if (enemy.notValid()) {
            emitEffect(CombatEffect.Kind.EXPLOSION, enemy);
        } else if (enemy.getHp() < previousHp) {
            emitEffect(CombatEffect.Kind.HIT, enemy);
        }
    }
    enemyBullets.forEach(AbstractFlyingObject::vanish);
}
```

1. 进入循环时，已经失效的敌机用 `continue` 跳过，避免它在同一帧被重复画出爆炸。
2. `enemy.onBomb()` 执行敌机类型自己的规则。普通敌机立即消失，就产生爆炸。若敌机生命从 90 降到 30，则只显示火花。如果首领免疫使血量没有变化，这一架就没有单独的受伤动画。
3. `AbstractFlyingObject::vanish` 是方法引用，表示对列表中的每一颗敌弹都调用 `vanish()`。随后的清理步骤会移除这些弹。冲击波是这次拾取产生的整体画面反馈。

### 4. 一次通知为什么能画多帧

`GameSession` 每步先清空上一帧的通知。渲染器收到新通知后，把它保存在自己的动画列表中。再用 `age` 表示动画已画过的帧数，用 `duration` 表示需要画几帧。 [CombatEffectsRenderer.java](../../AircraftWar2026/app/src/main/java/edu/hitsz/aircraftwar/CombatEffectsRenderer.java)

```java
Iterator<Animation> iterator = animations.iterator();
while (iterator.hasNext()) {
    Animation animation = iterator.next();
    int duration = duration(animation.effect.kind());
    float progress = (float) animation.age / duration;
    switch (animation.effect.kind()) {
        case HIT -> drawHit(canvas, animation.effect, progress);
        case EXPLOSION -> drawExplosion(canvas, animation.effect, progress);
        case BOMB_WAVE -> drawBombWave(canvas, animation.effect, progress);
    }
    if (++animation.age >= duration) {
        iterator.remove();
    }
}
```

- `(float)` 把年龄转成小数计算。爆炸共 12 帧，已经画过 3 帧时进度为 0.25，渲染器据此让火球变大、变淡。命中、爆炸和冲击波分别使用 5、12 和 14 帧，每步约 40 毫秒。
- `Iterator<Animation>` 是遍历动画列表的对象。每画完一帧用 `++animation.age` 更新动画年龄。到达总帧数后，用迭代器的 `remove()` 移除这一条，可以在遍历时安全地清理已完成的动画。

## 素材与生成提示词

最终的 8 个透明 PNG 均放在 [drawable-nodpi](../../AircraftWar2026/app/src/main/res/drawable-nodpi)。生成使用内置 ImageGen，传入透明背景选项。工具自动选择后端模型。生成结果裁切和缩放后保留 Alpha，再用于 Android 绘制。

| 用途 | 文件 |
| --- | --- |
| 英雄弹、敌机弹 | `bullet_hero.png`、`bullet_enemy.png` |
| 回血、火力、超级火力、冻结、炸弹 | `prop_blood.png`、`prop_bullet.png`、`prop_bullet_plus.png`、`prop_freeze.png`、`prop_bomb.png` |
| 爆炸火球 | `fx_explosion.png` |

两种子弹和五种道具使用下面的公共提示。生成每张图时，将对应的主题句接到公共提示后面。

```text
Use case: stylized-concept. Asset type: a single isolated transparent PNG sprite for a polished mobile top-down arcade aircraft shooter. Game lighting, crisp contour, painterly sci-fi arcade render with a strong graphic silhouette, large clean forms that read at 32–45 pixels when shrunk, dark ink-blue edge with a few bright specular highlights. Center exactly one object, filling roughly 70% of a square frame, ample true transparent margin, orthographic near top view, no cast shadow, no background scene or pedestal, no tile, no checkerboard, no text, no letters, no watermark. Keep any bloom closely attached.
```

| 文件 | 主题句 |
| --- | --- |
| `bullet_hero.png` | A single slim cyan and ice-white plasma bolt pointing straight UP, a crisp pointed nose at the top and short tapered sapphire blue tail downward. Tall 1:3 proportion, very sharp and bright center, one simple solid energy silhouette, readable at just 12 pixels across. |
| `bullet_enemy.png` | A single orange and vermilion energy dart pointing straight DOWN, white-hot golden inner core and short burnt-orange tail pointing up. More rounded shoulder and shorter 1:2 proportion than a laser, emphatic red edge, readable at just 12 pixels across. |
| `prop_blood.png` | A compact emerald and brushed silver medical capsule with one large luminous white medical plus symbol integrated into the front face. Strong rounded triangular-hexagonal body, green light piping and plain readable center symbol. |
| `prop_bullet.png` | A warm amber sci-fi ammo module, chunky dark metal hexagonal body with a single bold upward glowing golden chevron on the front face. One strong chevron, distinct amber-gold color, dark dimensional edges. |
| `prop_bullet_plus.png` | A violet energy overdrive module, chunky metallic diamond casing, with a single large bright pink-violet forked lightning bolt on the face. White-hot lavender core, unmistakable angular silhouette. |
| `prop_freeze.png` | A cyan cryogenic power-up, crystalline blue hexagon with a bold bright ice-white six-armed snowflake emblem in the center. Thick blue outlines, cool crystal edge catches, and a crisp simple central symbol. |
| `prop_bomb.png` | An orange-red compact spherical sci-fi bomb pickup with three sturdy dark metal casing segments and one bold vivid orange center ignition ring. A recognizable large round silhouette, red ceramic armor and a small short tungsten fuse cap, readable as an explosive power-up icon. |

爆炸贴图使用下面的独立提示。

```text
Use case: stylized-concept. Asset type: a single isolated transparent PNG VFX sprite for a top-down mobile arcade aircraft game. Precisely centered compact radial fireball explosion from a destroyed fictional aircraft, hot pale gold center, sculpted saturated amber flame lobes, a few tiny red-orange embers, short wisps of translucent charcoal smoke at the edge. Orthographic top-down impact, bright center high contrast, eye-catching at small size. No aircraft or other objects, no ground light, no background, no tile, no watermark, no text. Leave generous transparent margin to crop.
```

## 运行与验证

1. 用 Android Studio 打开 `AircraftWar2026`，在顶部选择 `app` 和 API 36 模拟器，点击绿色运行按钮。在主菜单点一个单机难度进入游戏。
2. 观察飞行中的蓝白英雄弹和橙红敌机弹。瞄准精英敌机，观察非致命命中时的火花，以及最后一枪击毁时原位置的火球和扩散圆环。普通敌机被一枪击毁时直接播放爆炸。
3. 让另一架敌机留在场上，再接住红色炸弹道具。冲击波会从拾取点扩散，敌弹消失，被炸毁的敌机各自爆炸。若场上没有敌机，只会看到拾取产生的冲击波。若敌机受伤后存活，可以看到该机的命中火花并继续攻击它。

在 Android 工程目录可以构建并运行单元测试与静态检查。`lintDebug` 会检查调试版本中的常见 Android 代码和资源问题。

```sh
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug :server:test
```

已通过上述 Gradle 检查。Android 的 10 项规则测试覆盖了非致命与致命命中的区别、炸弹对存活和被摧毁敌机的反馈，以及通知只保留一帧。在 API 36 模拟器中从主菜单进入了单局，并用确定性的战斗帧检查了新子弹、炸弹掉落图标、命中火花、爆炸和冲击波。同一模拟器上的 `:app:connectedDebugAndroidTest` 也通过了 3 项 SQLite 回归测试。

## 实现中遇到的问题

最初验证炸弹时，第一架精英敌机已经被击毁，但下一架敌机还没进场，拾取炸弹只能看到冲击波。测试改为等待炸弹和下一架敌机同时在场，再把英雄机移动到拾取位置。这样才能验证同一帧同时产生冲击波和敌机爆炸。

## 小结

- 替换透明 PNG 后，可以单独调整画面上的尺寸。碰撞判定仍使用游戏场地中的逻辑宽高。
- 游戏规则在命中或拾取时记录当时的位置，渲染器用多帧把这个位置上的效果画出来。
- 炸弹是否击毁每一架敌机仍由敌机自己的 `onBomb()` 规则决定。动画根据实际结果播放。

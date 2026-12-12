# 重组 / 布局 / 列表 / 状态读取

三阶段（Composition → Layout → Draw）与"能跳就跳"的原理：
<https://developer.android.com/develop/ui/compose/performance/phases>。
所有优化的目标都是一句话：**让该阶段被跳过的次数尽量多**。

官方总览：<https://developer.android.com/develop/ui/compose/performance>

## 1. 稳定性与 strong skipping

- 官方定义：类型稳定 = 不可变，或 Compose 能知道值有没有变。稳定参数用 `Object.equals()`
  比较，不稳定参数用实例相等（`===`）比较；相等就跳过。
  <https://developer.android.com/develop/ui/compose/performance/stability>
- **strong skipping 在 Kotlin 2.0.20 起默认开启**：所有可重启的 composable 都变成可跳过，
  且组合内 lambda 自动被 `remember`。本项目 Kotlin **2.4.21**，属于默认开启。
  <https://developer.android.com/develop/ui/compose/performance/stability/strongskipping>
- `List` / `Set` / `Map` **被视为不稳定**（底层可能可变的）。strong skipping 下仍按 `===` 跳过——
  所以"每次新建 list"才是问题，"list 不稳定"本身不是。
- **不要乱加 `@Immutable` / `@Stable`，也不要把 `List` 换成 `ImmutableList`**：官方明确警告
  这会让 Compose 每次重组都 `equals()` 整张表，可能比重组本身更贵；在 lazy 布局里尤其糟。

本项目：`ui/Common.kt` 的 `SegmentedListItem` 参数全是 `String` / `Int` / lambda，稳定；
`HomeScreen.InfoGroup(rows: () -> List<Pair<String,String>>)` 传的是 lambda 不是 list，
正好符合"延迟读取"的方向，别把它改成传 `List`。

## 2. 状态读取下沉到最小作用域（本次最大教训）

状态被读取的位置决定了**重组从哪个节点开始重跑**。在顶层读快速变化的状态 = 整棵树陪跑。

```kotlin
// ✗ 顶层读：currentPage 在拖过 50% 那一刻就变 → Scaffold（含 pager、底栏、三个页面）全进重组
val label = pages[pagerState.currentPage].label
MediumFlexibleTopAppBar(title = { Text(label) }, ...)

// ✓ 读在 lambda 里：只有 title 这一小块重组
MediumFlexibleTopAppBar(title = { Text(pages[pagerState.settledPage].label) }, ...)
```

官方同一招（Jetsnack 折叠工具栏）：把 `scroll.value` 由"参数"改成"lambda"，重组范围就从整页
缩到 `Title` 自己，见
<https://developer.android.com/develop/ui/compose/performance/bestpractices>（"Defer reads as long as possible"）。

`PagerState` 三个属性的语义官方写得很清楚（`layouts/pager`）：

| 属性 | 何时变 | 适合 |
|---|---|---|
| `currentPage` | 拖动过 ~50% 立刻变 | 页面指示器（本来就要实时） |
| `settledPage` | 所有动画结束才变 | **顶栏标题、要复位的东西** |
| `targetPage` | 抛出的目标页 | 预估/预加载 |

<https://developer.android.com/develop/ui/compose/layouts/pager>

> 注意：本项目 `LaunchedEffect(pagerState.settledPage, detail) { heightOffset = 0f }` 这个
> "复位"**必须保留**。实测去掉它 `p95 28ms / p99 133ms / slow UI thread 13`，比保留更差
> （复位过一次之后每帧读取的就是常量 0f 了）。

## 3. `derivedStateOf` 与"直接读"

- 只在**"输入高频变化、输出变化少"**时才值得派生：`derivedStateOf { firstVisibleItemIndex > 0 }`，
  这样滑 100 个 item 只触发 1 次重组。
  <https://developer.android.com/develop/ui/compose/performance/bestpractices>
- **Compose 1.13+ 用 `computedStateOf`**（不缓存结果、不写回，更省开箱成本）；本项目是
  **1.12.2**，还没有它，用 `derivedStateOf`。
- 别把被读的 state 当 `remember` 的 key，否则每次变化都重建 `DerivedState`，等于没派生。
- 平凡表达式（一次 `.size`、一次布尔判断）**直接读**即可，包 `derivedStateOf` 反而多一层开销。

## 4. `remember` 缓存跨边界调用

`remember` 缓存的是"贵且结果稳定"的东西：JNI、网络、SP 解码、正则、`SimpleDateFormat`、排序。
<https://developer.android.com/develop/ui/compose/performance/bestpractices>（"Use remember to minimize
expensive calculations"）

本项目正确示范（`AboutScreen.kt`）：

```kotlin
// 以前：每次重组都跨一次 JNI（zip 提取后的 native 调用）
// 现在：
val coreVersion = remember { NativeCore.version().ifEmpty { "未加载（${NativeCore.loadError()}）" } }
val supportedList = remember { NativeCore.safeSupportedList() }
```

`EnhanceScreen.kt` 的 `remember(prefs, reloadKey) { ModelPreferences.decode(prefs.all) }` 同理
（`prefs.all` 会复制整张表，不能每帧做）。

反面：官方同时提醒 **key 的比较成本可能高于计算本身**——别把大 list 当 key。

## 5. Lazy 列表

- 长列表 / 长度未知 → `LazyColumn`；`Column` + `verticalScroll` 会**组合并测量所有子项**，
  不管可不可见。<https://developer.android.com/develop/ui/compose/lists>
- `key`：唯一、稳定、能被 `Bundle` 保存（`Int`/`Long`/`String`），**不要用下标或 `hashCode()`**。
- `contentType`：异质列表必须给，让 Compose 只在同构 item 之间复用组合槽。
- 用 `itemsIndexed` 而不是在 item 里 `list.indexOf(item)`（后者是 O(N²)）。
- 小而定长的集合（1–10 项）**反而应该用 `Row`/`Column`**，lazy 的虚拟化与预取开销更大
  （这条出自 `performance/bestpractices`，不是 lists 页）。
- 不要在同方向可滚动的 `Column` 里嵌套无固定高度的 `LazyColumn`（会直接抛异常）。
- Compose 1.13 起有 `cacheWindow`（`LazyLayoutCacheWindow(aheadFraction=...)`）调预取；
  1.12 还是实验性的 state 版 `cacheWindow`/`PrefetchStrategy`。本项目 1.12.2，暂不依赖它。
- **只有 release + R8 才能真正测量 Lazy 滚动性能**（同页原话）。

本项目反例：`LogsScreen.kt` 的 `entries.reversed().forEachIndexed { LogRow(it) }` 装在
`SectionCard` 里，最多 150 条全量组合。正确结构是把整页换成 `LazyColumn`，把
"自动刷新/清空"当 `item {}`、把每条日志当 `items(entries, key = { it.seq })`。
现在不能直接换，因为外层套了 `verticalScroll`（同方向嵌套非法）——见 `checklist.md` 的迁移步骤。

## 6. Pager 的 `beyondViewportPageCount`

默认只组装当前页：**翻页时在滑动中途现场 compose**，快滑那一帧要 100ms+。
设 `beyondViewportPageCount = 1` 让相邻页预先组装好，代价是常驻内存。

```kotlin
HorizontalPager(
    state = pagerState,
    beyondViewportPageCount = 1,   // 本项目三页 → 三页常驻
) { page -> ... }
```

官方入口（同页示例里也用它做 snap distance 演示）：
<https://developer.android.com/develop/ui/compose/layouts/pager>。
实测效果：`p95 125ms → 44ms`，是本仓库**单条收益最大的改动**。

## 6b. `settledPage` / `currentPage` / `targetPage`：这是**时机**问题，不只是性能问题

三个状态说的不是一件事，选错的表现是「UI 慢半拍」，而不是掉帧：

| 状态 | 什么时候变 | 适合谁 |
|---|---|---|
| `settledPage` | 动画**停稳**在目标页之后 | 只在「确知已经落定」时才该发生的事：重置折叠高度、埋点上报 |
| `currentPage` | 越过一半的那一刻（拖拽中也会变） | 底栏选中态、需要跟手指同步的指示 |
| `targetPage` | 点按/滑动**决定去哪页**那一帧（点按是立刻） | 顶栏标题、面包屑这类「跟着用户意图走」的文案 |

本项目踩过两头：

- 顶栏标题原来读 `settledPage`（怕 `currentPage` 在拖拽中段变、顶栏要重排两种字号）。
  结果是**点底栏切页时标题晚 300–400ms 才换**，用户直接反馈「标题延迟一小段时间才更新」。
- 改成 `targetPage` 后：`input tap` 后 150ms 截屏，标题已经是目标页
  （`settledPage` 时此刻还是旧标题）；同时 release 实测没有变差——点底栏切页
  `p50 5 / p90 6 / p95 7ms`、janky 0.10%、missed vsync 0；快速甩页 `p90 5 / p95 6ms`、
  janky 0.00%。**中段重排两种字号的代价远小于「慢半拍」的体感代价。**

用法（读数写在 `title` 的 lambda 里，不进 Scaffold 的重组作用域）：

```kotlin
val titlePage = pagerState.targetPage.coerceIn(0, pages.lastIndex)
MediumFlexibleTopAppBar(title = { Text(pages[titlePage].label) }, ...)
```

`coerceIn` 是防御：`targetPage` 在极端时序下不该越界，但下标越界会直接崩，便宜就别省。


## 7. 折叠顶栏 + `nestedScroll` 的每帧成本

`MediumFlexibleTopAppBar` + `exitUntilCollapsedScrollBehavior` 在滚动时每帧改
`heightOffset` / `contentOffset` → 每帧重新测量顶栏（大字号/小字号两种标题布局）。
官方对折叠工具栏的立场是"这类效果的正确做法是把状态读取推到 Layout 阶段"
（Jetsnack 例子，同上 best practices 链接），而不是每帧走重组。

实测（debug，只去掉 `nestedScroll`、顶栏不折叠）：`p90 48ms → 21ms`。但**不要因此删掉折叠**——
它是有意的设计（M3 Expressive 大标题），而是：
- 顶栏标题读 `settledPage`（第 2 节）
- 滚动偏移只在需要时复位，不要每帧写
- 以后再加更重的页面时**重新测这条**

其它"每帧变的值"一律走 lambda 版 modifier，别进重组：

```kotlin
Modifier.offset { IntOffset(0, scrollState.value) }   // ✓ Layout 阶段读
Modifier.offset(y = scrollState.value.dp)             // ✗ 每帧重组
Modifier.graphicsLayer { alpha = progress }           // ✓ Draw 阶段读
Modifier.drawBehind { drawRect(color) }               // ✓ 只重画
```

`Modifier.graphicsLayer` 提供的是"图层隔离"：图层内的绘制指令可被渲染管线直接复用、不重跑应用代码；
lambda 版官方明确推荐用于动画/State。
<https://developer.android.com/develop/ui/compose/graphics/draw/modifiers>

> 注意 `alpha < 1f` 或设了 `RenderEffect` 时会自动开离屏缓冲（离屏纹理 = 额外的 GPU 内存与合成成本），
> 同一份文档里写了；列表里大面积半透明要留意。

## 8. `CompositionLocal` 的重组范围

- `compositionLocalOf`：值变化**只让读它的地方**重组。
- `staticCompositionLocalOf`：读取不被追踪，值变化会让**provide 的整个 content lambda 重组**；
  值基本不变时用它更省。
  <https://developer.android.com/develop/ui/compose/compositionlocal>
- 官方同时劝退滥用：`CompositionLocal` 让依赖隐式化。**别拿它传 ViewModel 或页面级状态**。
- 本项目用的是 `MaterialTheme.colorScheme/typography/shapes`（官方内部就是 CompositionLocal），
  这不是问题；问题是别新增 `LocalXxx` 把 `pagerState` 之类塞进去。

## 9. `SubcomposeLayout` / `BoxWithConstraints` 的代价

官方表述：`SubcomposeLayout`（以及建在它上面的 `BoxWithConstraints`）**把组合推迟到 measure 阶段**，
把单趟布局拆成多趟 subcompose；明确要求：
- 能用 `fillMaxWidth()` / `weight()` / `aspectRatio()` 解决的别用 `BoxWithConstraints`；
- **不要在 lazy item 里用**（每个被回收/预取的 item 都要多付一次 subcompose，直接加剧滚动 jank）；
- 需要按约束算尺寸时优先 `Modifier.layout {}` / `LayoutModifierNode`。

<https://developer.android.com/agents/skills/jetpack-compose/jetpack-compose-performance/references/layouts>

## 10. 布局树与其它相位陷阱（同一份官方页）

- **不要为背景/边框/padding/clickable 多包一层 `Box`**：每个布局节点都有测量+放置+快照开销。
- 不要为了画背景额外加 `Canvas` 节点，用 `Modifier.drawBehind` / `drawWithCache`。
- `onGloballyPositioned` 在滚动/动画中**每帧都可能回调**——它是丢帧的常见来源；
  只需要尺寸用 `onSizeChanged`，需要局部坐标用 `onPlaced`，需要窗口坐标用带节流的
  `onLayoutRectChanged`，可见性用 `onVisibilityChanged`。
- 布局阶段写 State（在 `onPlaced`/`onSizeChanged` 里写、又在组合里读）= backwards write，
  会首帧错尺寸 + 二次重组（闪一下），持续写就是无限重组。
- `IntrinsicSize` 会多跑一趟测量，只在"必须让兄弟等高"时用，别深层嵌套。

## 11. backwards write（无限重组）

官方示例：在组合体里读完 state 之后又写它，会自旋。
<https://developer.android.com/develop/ui/compose/performance/bestpractices>（"Avoid backwards writes"）
规则：**状态只在事件回调里写**（`onClick`、`LaunchedEffect`、`snapshotFlow` 的收集端），
不在组合体里写。`LogsScreen` 现在的写法（`LaunchedEffect` 里写 `entries/loading`）是对的，
别改成在组合体里判断再赋值。

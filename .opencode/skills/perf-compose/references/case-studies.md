# 本仓库实测案例（含真实数字）

设备：**Redmi M332BF / Android 17 / 1270×2772（3.25x）**。
方法：`debug.hwui.profile=true` → `dumpsys gfxinfo <pkg> reset` →
`adb shell input swipe …` → `dumpsys gfxinfo <pkg>`。
**所有数字都是同一条件下前后对比**，不是跨天跨版本的拼凑。

包名：`plus.xiaoi.module`。手势定义见 `measure.md` 第 2 节。

---

## 案例 1：横向 Pager 快速甩页（主线）

### 症状

左右快速甩动切页时明显掉帧，顶栏标题会"闪"一下，底栏选中态有时比手指慢半拍。

### 测量

4 次快滑（`input swipe 900 1400 200 1400 200`），初始版本：

| 版本 | p50 | p90 | p95 | janky | missed vsync |
|---|---|---|---|---|---|
| 修复前 | 18 | 53 | **125** | **80.7%** | **13** |

修复前的代码同时有三个问题：
1. 用 `displaySmall` 字号塞进 64dp 单行顶栏（超出了 M3 规范，也让顶栏在两种布局间跳）；
2. Pager 没有预组装（默认只组装当前页）；
3. 顶栏标题直接读 `pagerState.currentPage`，而且 `LaunchedEffect` 也跟着 `currentPage` 复位高度。

### 猜错 #1：以为"缩小重组范围"就能救

只把 `LaunchedEffect` 的 key 从 `currentPage` 改成 `settledPage`：

```
80.4% · p95 125ms   ← 几乎没动
```

**教训**：真正的成本不在"谁被标记为需要重组"，而在"滑动中途现场组合一整个页面"。
重组范围优化属于"省下几毫秒"，组装整页属于"省下几十毫秒"，量级差一个数量级。
**先找量级最大的那个，而不是最容易改的那个。**

### 猜错 #2：以为"折叠顶栏"是元凶，差点把它删掉

只去掉 `Modifier.nestedScroll(scrollBehavior.nestedScrollConnection)`（顶栏不再折叠）：

```
p90 48ms → 21ms        ← 确实有效，但不是全因
```

折叠顶栏每帧确实有成本（每帧改 `heightOffset` → 顶栏重新测量两种字号布局）。
但同时也验证了另一件事——**顶栏高度复位（`LaunchedEffect` 里把 `heightOffset` 归零）不能删**：

| 对照组 | p95 | p99 | slow UI thread |
|---|---|---|---|
| 保留复位（正确） | 17 | **101** | **6** |
| 去掉复位 | **28** | **133** | **13** |

去掉复位反而更差：不复位就会继承上一页的折叠高度，下一帧又得重新展开/收起一次。
**这条"看起来多余的副作用"其实是必需的。**

### 真正的瓶颈：预组装相邻页

```kotlin
HorizontalPager(state = pagerState, beyondViewportPageCount = 1) { page -> … }
```

```
p95 125ms → 44ms        ← 单条收益最大
```

原理：默认只组装当前页，快速甩页时在滑动的**中间帧**现场 compose 下一页；
预组装把这份工作提前到空闲时（官方 `layouts/pager` 的 "Load more pages offscreen"）。

### 收尾：标题跟 `settledPage` + JNI 结果 `remember`

```kotlin
MediumFlexibleTopAppBar(title = { Text(pages[pagerState.settledPage].label) }, …)
val coreVersion = remember { NativeCore.version() … }   // AboutScreen
```

```
p50 10 · p90 15 · p95 18 · janky 57.8%
```

标题改读 `settledPage` 后，滑动过程中顶栏不再为"大字号标题 + 小字号标题"两种排版反复测量；
`currentPage` 语义（拖过 50% 立刻变）只留给底栏选中态。

### 稳定态复测（6 次快滑）

```
p50 8 · p90 12 · p95 17 · p99 101 · janky 37% · missed vsync 0 · slow UI thread 6
```

`missed vsync` 从 13 降到 **0** 是质变：不再有整帧掉过 deadline。
p99 仍在 100ms 量级、`slow UI thread 6` 说明还有 6 帧 UI 线程超时——对应"甩动起步那一帧"，
可接受但未归零。

### release 包（同一段代码，同样 6 次快滑）

```
p50 5 · p90 7 · p95 9 · p99 46 · janky 5.57% · missed vsync 0
```

**debug 37% vs release 5.57%**。这就是为什么交付结论必须用 release。

---

## 案例 2：小位移拖动（不换页）

`input swipe 900 1400 760 1400 500`，debug：

```
janky 8.3% · p50 5ms
```

**结论**：拖拽跟手 + 布局本身很便宜。问题从来不是"pager 布局慢"。

## 案例 3：慢速整屏滑（700ms）

```
janky 28% · p95 17ms
```

速度不到"甩"的一半，丢帧率也不到一半（28% vs 80.7%）。
**丢帧率与手势速度成正比** → 瓶颈是"每多滚一像素就多欠一点组装工作"，
即现场 compose，而不是某种固定开销。

## 案例 4：页面内纵向滚动（顶栏折叠动画）

`input swipe 640 2000 640 900 600`：

```
janky 11.7% · p95 11ms
```

**结论**：单个页面自身不贵（11.7%），折叠顶栏的成本是"每帧有但不大"。
所以真正该砍的是跨页组装，不是顶栏。

## 案例 5：点底栏切页（`animateScrollToPage`）

```
janky 38% · p50 8ms · p95 18ms
```

比甩动好、比纵向滚动差：动画只有一页行程，但仍然要组装"目标页"。
`beyondViewportPageCount = 1` 之后这条也一起受益（目标页已组装）。

---

## 案例 6：日志页 `Column → LazyColumn`（性能债 #1）

### 症状

日志页最多显示 150 条，`Column(verticalScroll)` 会把全部条目一次性组合 + 测量，
条目越多组合树越大；即使只有 6 条也白付了整页测量的代价。

### 改法

整页换成 `LazyColumn`，一条日志一个 `SegmentedListItem`（`shapes = segmentedShapes(index, count)`），
`key = seq`；时间戳与级别在**拉取时**预格式化成不可变 `LogRow`；`AssistChip` → 官方 XS `Button`
（`ButtonDefaults.ExtraSmallContainerHeight` + `ExtraSmallContentPadding`）。

### 诚实交代

本机日志环只有 **6 条真实日志**，没能造出 150 条做前后对比（要造数据得改服务端日志环，
属于越界）。所以这条**没有数字**，只有结构正确性（组合量从 O(N) 降到 O(视口)）+ 真机目视确认。
下次真机上攒够日志后补测：滚动前后各一次 `dumpsys gfxinfo`，对比 `Number Slow UI thread`。

---

## 案例 7：Baseline Profile（性能债 #2）

### 做法

`:baselineprofile` 模块（`com.android.test`，`targetProjectPath = ":app"`）+
app 的 `benchmark` 变体（`initWith(release)`、非 debuggable、`isMinifyEnabled = false`、同签名）。
采集用例只覆盖两条热路径：冷启动进主页、一级页来回切两轮 + 纵向滚一次。

Gradle 的 `:app:generateBaselineProfile` 在 AGP 9 上跑不起来（变体属性错配），所以手动：

```
assembleBenchmark ×2 → adb install ×2 → am instrument -w <runner> → adb pull <profile>
```

产出：`app/src/main/baseline-prof.txt`，17196 条规则（本包 66 条），1.7 MB。

### A/B 实测（release，`cmd package compile -m speed-profile -f` 后各 3 次）

| 版本 | TotalTime（ms） | 中位 |
|---|---|---|
| 只有库自带 profile | 196 / 171 / 171 | **171** |
| 加上 app 自己的 profile | 137 / 138 / 145 | **138** |

**约 -19%**（官方说首次启动约 -30%，本机没那么多，别照抄官方数字）。

### 教训

- 采集产物必须落到 **`app/src/main/baseline-prof.txt`**（源码目录），构建时才会被编译进
  `assets/dexopt/baseline.prof`；只留在 build 输出里等于没加。
- 验证「到底有没有生效」看 APK：`baseline.prof` 从 11.1KB 涨到 14.2KB、多了 `baseline.profm`。
- 测试模块的 APK **默认未签名**，且 `signingConfigs` 必须写在 `buildTypes` 之前——
  这两个坑都不会在构建时报错，只在装机时炸。

---

## 案例 8：进入「设置」页卡顿（2026-12-12）

### 症状

点右上角齿轮进设置页，明显「顿一下」。

### 测量（进页面前 reset，进页面后读）

| 版本 | 帧数 | janky | p90 | p95 |
|---|---|---|---|---|
| debug | 34 | 35% | 117ms | 150ms |
| debug，**去掉转场动画**（对照） | **6** | — | — | 单帧 133ms |
| release，旧 profile（不含设置页） | 44 | 22.7% | 32ms | 40ms |
| release，**重采 profile（含设置页）** | 44 | 13.6% | **10ms** | **13ms** |

对照组是最有价值的一步：把 `AnimatedContent` 整个去掉后只剩 6 帧、其中 1 帧 133ms
→ **动画不是瓶颈**，贵的是「设置页首帧组合」本身。

### 改法

1. **进二级页时不再复位顶栏 `heightOffset`**：此时顶栏本来就换成了 small `TopAppBar`，
   在那一帧改高度会让 Scaffold 整棵树重排（与案例 1 的 p99 同源）。
2. `PackageManager` / JNI 查询从**组合期**移到 `LaunchedEffect + Dispatchers.IO`，
   页面先画出来再填数据。
3. baseline profile 增加「进设置 → 滚动 → 返回」旅程，本包规则 **66 → 505 条**，
   重采后 p95 从 40ms 降到 13ms。

### 教训

**先分离「动画」和「首帧组合」再优化**：把动画摘掉看帧数，就能判断钱花在渲染管线还是
首次组合上。这次两次猜测（改复位时机、搬 PackageManager）单独看都没把数字压下去，
真正的大头是 profile 没覆盖新页面。

---

## 案例 9：一级 ↔ 二级转场的几何与时长（2026-12-12）

### 症状

release 下不掉帧，但「进二级页」体感偏拖。

### 测量

- 用 `defaultSpatialSpec()`（Expressive 默认弹簧）时，一次转场 44 帧 @60Hz ≈ **0.73s**；
  M3 的 medium 时长档是 **250–400ms**。
- 几何用的是整屏 `fadeIn + scaleIn(0.94)`：位移语义缺失，而且整屏缩放会生成离屏层。

### 改法

shared axis X（新页 `slideInHorizontally { it/3 } + fadeIn`，旧页退 1/6 并淡出）+ **fast spec**
（`fastSpatialSpec` / `fastEffectsSpec`，约 150–250ms），去掉整屏 scale。

改后 release（120Hz）：进设置 84 帧、janky 4.8%、p95 9ms、missed vsync 0；
返回 80 帧、janky 10%、p95 20ms、missed vsync 0；切页 1.4%、p95 6ms。

### 教训

- **「慢」和「卡」要分开量**：这里没有掉帧（p95 9ms），问题只是曲线和时长选错。
- 帧数÷刷新率只能粗估时长：这台机器会在 60/120Hz 之间自己切换，必须同时读 `renderFrameRate`。

---

## 两次猜错，比结论更有用

| # | 我当时的假设 | 实测 | 为什么错 |
|---|---|---|---|
| 1 | "顶栏标题读了 `currentPage`，整棵树重组 → 改 `settledPage` 就好" | 80.7% → **80.4%**，p95 不变 | 重组范围是"毫秒级"优化；现场组装整页是"几十毫秒级"。**先量级后优化。** |
| 2 | "折叠顶栏 + `nestedScroll` 每帧花钱 → 去掉顶栏高度复位更省" | p95 17→**28**、p99 101→**133**、slow UI thread 6→**13** | 复位是"一次性把状态归位"，不复位会继承上一页的折叠高度，反而每帧多算一次。 |

---

## 沉淀下来的三条方法论

1. **debug 不能当用户体感**：同一段代码 debug `p95 17ms` / release `p95 9ms`，
   debug 绝对值普遍差 2–5 倍。任何"优化前后"必须在同一种构建类型里做；给用户看用 release。
2. **丢帧率 ∝ 手势速度**（8% → 28% → 80%），说明瓶颈是"滑动过程中现场组装下一页"，
   不是页面本身贵（纵向滚动只有 11.7%）。→ 优先级：预组装 > 减层级 > 缩重组范围。
3. **看起来多余的代码（高度复位）可能才是必要的**。删任何东西之前，先做对照实验。

---

## 案例 9：把 debug 包装到用户机上，用户说「又卡了」（2026-12-12）

### 症状

P2 迁移（配置落单文件）做完，为真机验收把 **debug APK** `install -r` 到用户机器上，
验完没换回来。用户上手第一句就是「切换页的时候又开始卡了」。

### 测量（同一台机、同一段手势、都是 120Hz）

| 构建 | 快速甩页 p50/p90/p95 | Janky（新口径） | legacy | missed vsync |
|---|---|---|---|---|
| debug（我刚装的） | 11 / 18 / 22ms | 0.63% | **62.26%** | 0 |
| release（同一份代码） | 5 / 8 / 11ms | 0.30% | **7.14%** | 0 |
| release·点底栏切页 | 5 / 6 / 6ms | 0.10% | 1.76% | 0 |

`Number Slow UI thread` 在 debug 是 2–6，release 是 0–1——差的确实是「我们自己这段代码跑得慢」，
而不是 GPU（GPU p95 两边都是 2ms）。

### 根因

不是代码回归，是**构建类型搞错了**：debug 无 R8、带调试信息、JIT 为主，
同一段 Compose 代码慢 2–3 倍。120Hz 屏一帧只有 8.3ms 预算，debug 的 p50 就已经超了。
（`Number High input latency` 在 debug 巨高也是同一个原因：每帧都顶满。）

### 教训

- **给用户看的东西只能是 release**。debug 装上去只为「验证逻辑跑通」，验完立刻换回 release，
  或者干脆确认用户此刻装的是哪个包再开始说话。
- 报告数字前先 `dumpsys package <pkg> | grep flags` 看有没有 `DEBUGGABLE`——
  这一步三秒钟，能省掉一整轮「是不是我改坏了」的自我怀疑。
- 版本号要跟着改：设备上留了一个「versionName 还是旧的、内容却是新的」的包，
  下次谁看到都对不上号。这次把 versionName 抬到 1.0.2 再装。
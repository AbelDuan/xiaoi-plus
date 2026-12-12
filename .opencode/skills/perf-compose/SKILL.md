---
name: Compose 性能优化（小爱plus 实测手册）
description: 本项目技术栈（Compose 1.12.2 / Material3 1.5.0 + Rust JNI 内核 + Xposed 模块）的性能排查与优化手册，含本机实测数字与可复制命令。写或改 app 界面、遇到卡顿/丢帧/jank/掉帧/滑动不跟手、重组（recomposition）过多、切页顿、启动慢、内存偏高，或要判断某次「优化前后」到底有没有效时加载：先按 references/measure.md 实测，再按判读表动手。
---

# Compose 性能（项目级 · 带实测）

**先测量，再改；同一构建类型前后对比；给用户看的结论用 release 包。**

同一段代码 debug `p95 17ms` / release `p95 9ms`，debug 绝对值普遍差 2–5 倍。
拿 debug 数字下结论一定错，理由与原始数据见 `references/case-studies.md`。

## 什么时候加载

- 新增/修改 `app/src/main/java/plus/xiaoi/module/ui/**`、`MainActivity.kt` 的布局结构
- 用户说「滑动卡 / 掉帧 / 切页顿一下 / 启动慢 / 内存高 / 发热」
- 要判断某个改动是否真的提升了性能（必须走 `references/measure.md`）
- 动 JNI 调用点：`NativeCore.version()`、`safeSupportedList()` 等在 Compose 里的读法

## 铁律

1. **先量再改**：没有 `dumpsys gfxinfo` 前后两组数字，不算完成；不许凭观感说「快了」。
2. **同一构建类型内前后对比**：debug 对 debug、release 对 release。跨类型比毫无意义。
3. **debug 只用于定位，不用于结论**。release 包才是用户体感。
4. **重组计数不是性能**：Layout Inspector 的 recomposition counts 只帮你找「谁在重组」，
   官方明确说它不是 benchmark 的替代品（`performance/tooling`）。
5. **状态读取下沉到最小作用域**：在顶层读 `pagerState.currentPage` 会让整棵树每帧重组。
6. **跨边界调用一律 `remember`**：JNI / 网络 / 正则 / `SimpleDateFormat` / SP 解码。
7. **长列表用 `LazyColumn`**，不要用 `Column` + `verticalScroll` 渲染 N 条。
8. **不在 Composition 里写状态**（backwards write，会无限重组）。
9. 优化只动 `app/`（Compose 设置页）。**不许**为了跑分改 `hook/`、`rust/`、`sdk-*` 的行为。

## 五分钟流程

| 步 | 做什么 | 命令/位置 |
|---|---|---|
| 1 | 开 HWUI profiling（不开时帧数恒为 0） | `adb -s 192.168.0.118:5555 shell setprop debug.hwui.profile true` |
| 2 | 重置 → 造手势 → 读数 | `dumpsys gfxinfo <pkg> reset` / `input swipe …` / `dumpsys gfxinfo <pkg>` |
| 3 | 三种手势分别测（结论完全不同） | 小位移 / 慢速整屏 / 快速甩动 |
| 4 | 只看这几个字段 | `Janky frames (legacy)`、50/90/95/99 percentile、`Number Missed Vsync`、`Number Slow UI thread` |
| 5 | 归因 | Perfetto/atrace（`gfx view input`）、Layout Inspector 重组计数、JankStats |
| 6 | 改完重测，两种构建都跑 | release 结论才算交付 |

## 本机基线（debug，除非注明）

| 场景 | 判读 |
|---|---|
| 小位移拖动（不换页） | `janky 8.3% · p50 5ms` → 拖拽与布局本身很便宜 |
| 慢速整屏滑 700ms | `janky 28% · p95 17ms` |
| 纵向滚动（顶栏折叠） | `janky 11.7% · p95 11ms` → 页面本身不贵 |
| 快速甩动切页（优化后） | `p50 8 / p90 12 / p95 17 · janky 37% · missed vsync 0` |
| 同一段代码 release | `p50 5 / p90 7 / p95 9 · janky 5.57%` |
| 点底栏切页 `animateScrollToPage` | `janky 38% · p95 18ms` |

> **丢帧率与手势速度成正比**（8% → 28% → 80%）：瓶颈是「滑动过程中现场组装下一页」，
> 不是页面本身贵。所以 `beyondViewportPageCount` 比「减少重组范围」有效得多。

## 文件索引

| 文件 | 内容 |
|---|---|
| `references/measure.md` | 怎么测：hwui.profile、gfxinfo 三件套、三种手势、字段判读、门槛、Perfetto/JankStats/Macrobenchmark |
| `references/compose.md` | 重组/稳定性/延迟读取/`remember`/Lazy/Pager/折叠顶栏/CompositionLocal/SubcomposeLayout |
| `references/android.md` | R8、Baseline Profile、JNI 开销与批量化、启动期禁忌、内存与三页常驻 |
| `references/case-studies.md` | 本仓库实测：症状→测量→根因→改法→数字，含两次猜错 |
| `references/checklist.md` | 提交前逐项检查 |

## 本仓库当前已知的性能债

**已还清**（2026-12-12）：

- ✅ 日志页 `LogsScreen` 已改 `LazyColumn`：一条日志一个 `SegmentedListItem`，
  `key = seq`，时间戳在拉取时预格式化；`AssistChip` 换成官方 XS `Button`。
- ✅ app 自己的 baseline profile 已接入：`:baselineprofile` 模块（`com.android.test`）+
  `benchmark` 变体，`app/src/main/baseline-prof.txt` 1.7 MB / 17196 条规则（其中本包 66 条）。
  实测冷启动 `am start -W` 中位数 **171ms → 138ms（约 -19%）**、进设置页 p95 **40 → 13ms**；
  跑法与踩坑见 `references/android.md` §2 与 `references/case-studies.md` 案例 7。

**还剩**：

1. `isMinifyEnabled = false`（反射与 JNI 名称发现依赖）。要开必须先做 `RegisterNatives`
   + keep 规则 + 真机验证，见 `references/android.md` §1。
2. 三页常驻（`beyondViewportPageCount = 1`）是拿内存换流畅；页面更重时需重新评估 0 / 1 两档。
3. 顶栏折叠 + `nestedScroll` 每帧有成本（去掉后 `p90 48→21ms`）；加更重的页面要重测。
4. baseline profile 只能靠手动 `am instrument` 采集（Gradle 的
   `:app:generateBaselineProfile` 在 AGP 9 下把变体错配成 `release`，跑不起来）。
   **新增页面或改动导航路径后要重采一遍**——这次进设置页卡顿就是因为 profile 里没有这一页（案例 8）。

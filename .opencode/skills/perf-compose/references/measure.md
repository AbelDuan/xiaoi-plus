# 怎么测（本机可复制手册）

设备：Redmi M332BF / Android 17 / 1270×2772（3.25x），adb over TCP `192.168.0.118:5555`。
**每条 adb 命令都要带 `-s 192.168.0.118:5555`**——同网段还有别的设备挂在 `adb devices` 里。

> 本文件所有命令都是**单行前台**写法。本机 shell 纪律：不要写多行脚本、不要用
> `$变量` 拼命令（后台 + 多行 + 嵌套引号会直接 `Shell.NotFoundError`），字面量写全。

## 0. 打开 HWUI profiling（必做）

```powershell
adb -s 192.168.0.118:5555 shell setprop debug.hwui.profile true
```

不开这个属性时，`dumpsys gfxinfo` 里的 `Total frames rendered` 恒为 `0`——**帧数 0 不是"很流畅"，是没在记录**。

测量完可以留着（进程重启后失效）；要关掉：

```powershell
adb -s 192.168.0.118:5555 shell setprop debug.hwui.profile false
```

## 1. 三件套：重置 → 操作 → 读

```powershell
# ① 重置计数器（只影响本包）
adb -s 192.168.0.118:5555 shell dumpsys gfxinfo plus.xiaoi.module reset

# ② 造手势（见第 2 节，一次只做一种）

# ③ 读
adb -s 192.168.0.118:5555 shell dumpsys gfxinfo plus.xiaoi.module
```

要更细的逐帧数据再用 `framestats`（输出很大，先重定向到文件再筛）：

```powershell
adb -s 192.168.0.118:5555 shell dumpsys gfxinfo plus.xiaoi.module framestats > tmp\gfx-framestats.txt
```

官方对 `gfxinfo` 的定义见 <https://developer.android.com/tools/dumpsys#ui>（「Test UI performance」
一节）；官方也把 `dumpsys gfxinfo` 列为**跨版本趋势对比用**的本地采集手段，并明确提醒
「不是所有 dumpsys 观察到的帧都真的影响用户」，见
<https://developer.android.com/topic/performance/appstartup/analysis-optimization>。

## 2. 必须分别测的三种手势

坐标按 1270×2772 写死（半屏高度 ≈ 1900→600）。**三种手势结论完全不同，混测必错。**

```powershell
# A. 小位移拖动：不换页、只是让 pager 跟手
adb -s 192.168.0.118:5555 shell input swipe 900 1400 760 1400 500

# B. 慢速整屏滑：700ms 从左滑到右
adb -s 192.168.0.118:5555 shell input swipe 1000 1400 200 1400 700

# C. 快速甩动：200ms / 700px，真实"甩页"
adb -s 192.168.0.118:5555 shell input swipe 900 1400 200 1400 200
```

实测对照（debug）：A `janky 8.3%`、B `28%`、C 优化前 `80.7%`。**只有 C 能暴露「现场组装下一页」**，
因为 A/B 速度不足以触发跨页 compose。C 一次不够，重复 4–6 次再读，单次样本噪声太大。

纵向滚 / 点底栏这类也要单独测一轮：

```powershell
adb -s 192.168.0.118:5555 shell input swipe 640 2000 640 900 600      # 纵向滚动（顶栏折叠动画）
adb -s 192.168.0.118:5555 shell input tap 212 2662                    # 点底栏「主页」tab（y≈2662，x：主页212/增强638/关于1064）
```

## 3. 看哪几个字段

| 字段 | 含义 | 怎么用 |
|---|---|---|
| `Total frames rendered` | 统计窗口内的帧数 | 是 0 → profiling 没开或跑错包 |
| `Janky frames (legacy)` | 旧口径的丢帧比例 | **跨版本比趋势**用；绝对值偏悲观，别当用户体感 |
| `Janky frames` | Android 12+ 新口径 | 与 legacy 同时存在时优先看它 |
| `50th / 90th / 95th / 99th percentile` | 帧耗时分布 | p90/p95 看常态，p99 看"偶发大卡" |
| `Number Missed Vsync` | 真的错过垂直同步的次数 | **不为 0 就是真掉帧** |
| `Number Slow UI thread` | UI 线程超时的帧数 | 越少越好，定位是「我们自己慢」还是 GPU |
| `Number Slow issue draw commands` | 绘制命令阶段超时 | 偏高 → 看层级/离屏层/裁剪 |

## 4. 判读门槛

- `p90 ≤ 16ms` 当目标（60Hz 一帧 16.67ms，官方 16.67ms 线见
  <https://developer.android.com/topic/performance/rendering/inspect-gpu-rendering>）。
  120Hz 屏应看 `≤ 8ms`。
- `Number Missed Vsync` 必须为 `0`；不为 0 说明有整帧没赶上，用户能看到顿。
- `Number Slow UI thread` 是"我们自己写慢了"的直接证据；如果它很低而 janky 很高，
  问题更可能在 GPU/图层合成。
- debug 包达标不算达标，**release 包再测一遍**。

## 5. 更深一层归因

**系统 trace（首选，能回答"到底哪一帧在干什么"）**

```powershell
adb -s 192.168.0.118:5555 shell atrace -t 5 -b 32768 gfx view input sched freq > tmp\trace.txt
```

或用 Perfetto 的 `frametimeline`（Android 12+，直接标出哪一帧超了 deadline）：
<https://perfetto.dev/docs/data-sources/frametimeline>。
应用侧自定义 trace 段见 <https://developer.android.com/topic/performance/tracing/custom-events>。

**JankStats（把"卡的时候我在干什么"一起记下来）**
`JankStats.createAndTrack(window, listener)` + `PerformanceMetricsState.putState("Pager","Dragging")`，
按 `frameDurationUiNanos` / `isJank` 聚合。Compose 里用 `snapshotFlow` 从 side effect 写状态，
不要在组合里写。文档：<https://developer.android.com/topic/performance/jankstats>

**Layout Inspector 重组计数**
只用来回答「谁在重组、重组了几次」；官方明确说它不是 benchmark 的替代品，且"跳过单个中间
composable 省下的时间远小于把快速变化的状态读取推迟到 Layout/Draw 阶段"，见
<https://developer.android.com/develop/ui/compose/performance/tooling>。

**Macrobenchmark（要可重复、进 CI 的数字时）**
`FrameTimingMetric` 测滚动/动画，`StartupTimingMetric` 测 TTID/TTFD；
需要 `com.android.test` 模块 + `profileable` target，**本项目目前没有这个模块**。
<https://developer.android.com/topic/performance/benchmarking/macrobenchmark-overview>

## 6. 别踩的坑

1. **profiling 本身有开销**：`debug.hwui.profile=true` 会额外记录每帧阶段，绝对值略高；
   但同一条件下前后对比仍然有效。
2. **debug 包带调试信息 + 无 R8**：官方说 Lazy 布局"只有在 release + R8 下才能可靠测量"，
   见 <https://developer.android.com/develop/ui/compose/lists>。本项目 debug 实测普遍差 2–5 倍。
3. **`screencap` / 录屏期间数字不作数**（编码抢 GPU/CPU）。
4. **单次样本不成立**：一次 `input swipe` 只产生几十帧，百分比抖动极大；重复 4–6 次。
5. **`reset` 只清本包**，别指望它清掉别的进程。
6. **刷新率会动态变**：这台机器（MP 屏）在 60Hz / 120Hz 之间自动切换，`dumpsys display | grep renderFrameRate`
   可能每次都不一样。帧数和百分位必须结合当前刷新率解读（120Hz 的预算只有 8.3ms，
   `Janky frames (legacy)` 的 16.6ms 阈值在 120Hz 下也不成立）。所以在报告里**永远带上刷新率**。
7. **改完代码要确认真的装上了**：debug 包与 release 包共用同一把钥匙（见 `app/build.gradle.kts`），
   `install -r` 可互相覆盖，切换构建类型不会清数据——但也意味着**很容易测到旧包**。
   养成先 `adb install -r` 再重置计数器的习惯。

# 启动 / R8 / Baseline Profile / JNI / 进程与内存

## 1. R8 与 minify

官方立场很直接：**release 一定要开优化**，收益是启动更快、内存更少、渲染更好、ANR 更少。
<https://developer.android.com/build/shrink-code>

本项目现状（`app/build.gradle.kts`）：

```kotlin
release {
    isMinifyEnabled = false   // 不混淆：模块要靠反射拿类名，混淆会连自己一起坑
}
```

**为什么现在关着**（这不是偷懒，是硬约束）：

| 依赖 | 混淆后会坏在哪 |
|---|---|
| libxposed 用 `Class.forName` 从 `META-INF/xposed/java_init.list` 加载入口类 | 类名被改成 `a.b.c`，框架找不到入口 |
| `NativeCore` 用 **JNI 名称发现**（`Java_plus_xiaoi_module_hook_NativeCore_nativeVersion`） | 方法/类名改名 → `UnsatisfiedLinkError: No implementation found` |
| hook 侧按槽位名 `Class.forName` 找小爱的混淆类 | 我们的 keep 规则写不全就会连自己的桥接类也搞丢 |
| `RemotePreferences` / `XposedService` 里的 key、常量字符串 | R8 可能内联/重排，跨进程协议对不上 |

**什么时候能开**（按顺序做，别一步到位）：

1. 先把 JNI 从"名称发现"改成 **`JNI_OnLoad` + `RegisterNatives` 显式注册**——官方推荐做法，
   名字写错了在加载时立刻报错，而不是第一次调用才崩；
   <https://developer.android.com/training/articles/perf-jni>（"Native libraries" 一节）。
2. 补 keep 规则：`plus.xiaoi.module.hook.**`（入口类、`NativeCore` 全部 `native` 方法）、
   `plus.xiaoi.module.core.**` 里被反射读的字段常量。
3. 用 `-printseeds` / R8 Configuration Analyzer 找过宽的 keep 规则；
   <https://developer.android.com/topic/performance/app-optimization/r8-configuration-analyzer>
4. **只在 release 开**，debug 保持关（否则调试体验崩掉），并且 release 装上真机跑一遍
   `cargo test` 覆盖不到的那几条链路：模块加载、能力桥 8771、写 relay 8772、日志页。

> AGP 版本注意：本项目 AGP **9.5.1**（≥9.3），新 DSL 是 `optimization { enable = true }` +
> `src/<variant>/keepRules/*.keep`；老的 `isMinifyEnabled` 仍可用，但 resource shrinking
> 默认跟着开，迁移时留意。

## 2. Baseline Profile

官方：Baseline Profile 把关键路径 AOT 编译，**首次启动约提速 30%**，并减少交互 jank。
<https://developer.android.com/topic/performance/baselineprofiles/overview>

本项目现状：

- **app 模块没有自己的 baseline profile**（`app/src/main` 下无 `baseline-prof.txt`，
  也没有 `baselineprofile` 模块）。
- 但 **Compose 库自带 profile**：`tmp/m3aar/baseline-prof.txt` 这类文件就是库随 AAR 发的，
  官方也说明 "Compose includes a default profile" 但仍建议做 app 自己的。
- 也没有 Macrobenchmark 模块（`com.android.test`），所以既没有 `FrameTimingMetric`
  也没有 `StartupTimingMetric` 的可重复数字。

要加的话最小路径（**本项目待办，不要顺手改构建**）：

1. 新建 `:baselineprofile` 模块（`com.android.test`），target 指向 `:app`。
2. 给 app 加 `profileable`（非 debuggable）变体，例如 `benchmark { initWith(release) }`。
3. 用 `BaselineProfileRule` 采集两条旅程：**冷启动进主页** + **快速左右甩页**。
   官方样例：<https://developer.android.com/topic/performance/baselineprofiles/overview#profile-generation-example>
4. 关键坑：**生成 profile 的变体必须 `isMinifyEnabled = false`**（否则规则与方法签名对不上），
   而**发布 APK 必须 `isMinifyEnabled = true`**，由 R8 负责把规则重写成混淆后的签名。
   同一份官方页写得很清楚，别搞反。

## 3. JNI 调用频率与批量化（本项目核心关切）

官方 JNI 指南的优先级排序：**① 最小化跨 JNI 层的数据搬运（marshalling）与其频率；
② 避免 Java↔native 之间的异步通信；③ 尽量减少触碰 JNI 的线程数。**
<https://developer.android.com/training/articles/perf-jni>

对本仓库的具体含义：

- 我们的 native 方法几乎全是 `String`/`boolean`/`int` 进出的**纯函数**
  （`nativeVersion`、`nativeSupportedList`、`nativeIsSupported`、`nativeClassFor`、
  `nativePromptMerge` …）。每次调用都有跨边界 + 字符串编解码成本，
  **所以问题不是"哪次调用慢"，而是"调了几次"**。
- 已经在做对的事：`AboutScreen` 把 `NativeCore.version()` / `safeSupportedList()` 放进
  `remember {}`，从"每次重组一次 JNI"变成"一个进程一次"。
- 规则：**Compose 里禁止裸调 native**。`LogRow` 级别的逐行渲染绝对不能在 item 里调 JNI；
  需要映射表就一次性取回来放 `remember`/状态里。
- 批量化的做法：如果要读 N 个槽位名，加一个 `nativeClassForAll(version): String`（一次返回
  逗号拼接结果）比自己循环调 N 次好，因为**一次跨界 + 一次字符串拷贝**胜过 N 次。
- `@FastNative` / `@CriticalNative` 可以进一步降低跨界开销（`@CriticalNative` 在 Android 12+
  的已编译调用里几乎等于一次普通 C 调用），但**只适用于不使用托管对象、且不长时间占用**的方法；
  使用它们**必须显式 `RegisterNatives`**，否则 8–11 上会崩。
  我们现在没有用，也没必要——当前调用频率已经靠 `remember` 降下来了。

## 4. 启动期

官方：主线程上的贵操作（文件 IO、网络）会直接推迟首帧，建议开 `StrictMode.ThreadPolicy` 抓。
<https://developer.android.com/topic/performance/appstartup/analysis-optimization>

本项目 `ModuleApplication.onCreate` 里有两件事：

```kotlin
NativeCore.load(applicationInfo.sourceDir, codeCacheDir)   // ① 可能要解压 .so
XposedServiceHelper.registerListener(this)                 // ② 绑框架服务
```

- ① 是最有可能的启动热点：`NativeCore.load` **先试 `System.loadLibrary`，失败后从自己的 APK
  里解出对应 ABI 的 `libxiaoi_jni.so` 写到 `codeCacheDir` 再 `System.load(绝对路径)`**。
  这是纯磁盘 IO（几 MB 写一遍），在首帧前的主线程上。**已有缓解**：目标文件存在且
  `size` 一致时直接复用，不重复解压——所以「第二次启动」明显比首次冷装快，属正常现象。
  要彻底解决就得移到后台线程/延迟初始化，但注意设置页要靠它做版本校验（`safeIsSupported`
  恒 false 会连保存都被拒绝），所以**不能简单删掉**，只能延后 + 用状态位兜住。
- ② `onServiceBind` 里 `ConfigRelay.ensureStarted(prefs)` 会起一个本地 `ServerSocket`（8772）。
  它跑在 `main.post` 上，属于"服务绑定后才发生"，不在首帧关键路径，可以接受；
  但如果哪天启动变慢，这里是第二个嫌疑点。
- 官方建议：能延后的初始化延后，能用 Jetpack App Startup 收拢的收拢；
  界面侧可用"条件组合"把首屏用不到的部分（空态、错误页、二级页）延后再组合。

## 5. 进程与内存

本项目在内存上的三个既定取舍：

1. **三页常驻**：`beyondViewportPageCount = 1` 让 3 个页面全部保持组合状态。这是**拿内存换流畅**
   （换来 `p95 125ms → 44ms`）。页面变重（图、长列表）时必须重新评估——把 3 改成 0/1
   再测一遍才是正确做法，而不是凭感觉。
2. **日志页最多 150 条**（`LOG_LIMIT = 150`，后面还有进程内 300 条环形缓冲），
   全是 `Text` 节点且**不用 lazy**，是这个 App 里最大的一块常驻组合树。
3. **设置页与模块同进程**：`ModuleApplication` 提到设置页运行在模块自己的进程里，
   要读版本表才能校验。所以**不要**为了省内存去 kill 进程或搞多进程——`prefs` 与
   `NativeCore` 都依赖同一进程里的状态。

测量命令：

```powershell
adb -s 192.168.0.118:5555 shell dumpsys meminfo plus.xiaoi.module
adb -s 192.168.0.118:5555 shell dumpsys procstats --hours 3
```

看 `TOTAL Pss` 与 `Private Dirty`（官方：绝大多数情况只看这两列），
以及 `Activities` / `AppContexts` 数量判断有没有泄漏。
<https://developer.android.com/tools/dumpsys#meminfo>

## 6. 线程纪律（与本仓库既有规则一致）

- 后台任务走 `AppExecutors`，禁止裸 `new Thread`（见根 `AGENTS.md`）。
- Compose 里发起 IO 用 `LaunchedEffect` + `withContext(Dispatchers.IO)`（`AboutScreen` 导出
  已经这么写），不要在主线程 `commit()` 之外再叠一轮同步 IO。
- `SharedPreferences` 写入用 `commit()` 会阻塞调用线程；本项目写配置本来就是"用户点一下"的
  低频事件，可以接受；**但不要放进每帧路径或循环里**。

## 7. 启动 / 包体相关命令

```powershell
# 冷启动耗时（粗略，正式数字用 Macrobenchmark）
adb -s 192.168.0.118:5555 shell am start -W -n plus.xiaoi.module/.MainActivity

# 构建产物里有没有 baseline profile（本机有 JDK 21，用 jar 列 zip 条目最稳）
jar tf app\build\outputs\apk\release\app-release.apk | Select-String baseline

# 体积对比（改 R8 前后）
Get-Item app\build\outputs\apk\release\app-release.apk | Select-Object Length
```

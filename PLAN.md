# PLAN — 未完成开发交接（下一版 1.0.6）

> 更新：2026-12-14 · 分支 `feat/sdk-xiaoi` · 基线提交 `d05bf43`（1.0.5 / SDK 0.6.0）
> 当前工作区**有未提交改动**（见 §2）。本轮开发在此**暂停**，后续请按本文接手。

## 1. 本轮目标（用户原话整理）

1. 主页重做：只保留三个板块 —— **系统信息及核心状态**、**GitHub 帮助**、**贡献人员**。
   - 删掉只读/完整档工具数字卡、工具清单、提示词遥测、Rust 内核行（旧代码残留/没价值）。
   - **Rust 内核版本移到「关于」页**（关于页是扩展信息的地方）。
2. 主页显示**调用量**：
   - 第三方模型调用量、官方模型调用量；
   - 先用本地调用量（token），数字太长按单位换算（K/M/B，**兆**即 M）。
3. 贡献人员：先只展示作者一个人（轩辕落雪），**GitHub 头像用本地缓存**；
   下面加「参与贡献」按钮 → 跳仓库首页；另加「问题反馈」→ 跳新建 Issue。
4. **一键切换「官方 ↔ 第三方模型」，不需要重启小爱**。
   - 含义：hook 成功安装后，即使切回官方模型，hook 仍在位；
     开关只影响「这次请求是否改写」，不改安装状态。
5. 后续（未做）：官方模型的真实调用量统计（当前只有账本差值估算）。

## 2. 已完成但**未提交**的改动（WIP）

`git status` 应看到以下文件（全部在 `feat/sdk-xiaoi` 工作区，未 commit）：

| 文件 | 内容 | 状态 |
|---|---|---|
| `app/.../ui/HomeScreen.kt` | 页面重写为三板块：`SystemSection`（状态横幅 + 当前模型/端点/能力桥 + `使用第三方模型`开关 + 调用量）+ `GithubSection` + `ContributorsSection`；删掉 StatTile/工具清单/提示词遥测/Rust 内核 | 能编译；**未真机看效果** |
| `app/.../ui/Links.kt`（新） | GitHub 跳转：`GITHUB_REPO` / `GITHUB_NEW_ISSUE`（issues/new）/ `GITHUB_PROFILE`，系统浏览器打开，失败静默 | 同上 |
| `app/.../ui/ContributorRow.kt`（新） | 贡献卡片一行：首字母圆标头像 + 名字 + 角色 + 可点 | ⚠️ 头像目前是**首字母圆标**，不是用户要的「GitHub 头像本地缓存」——见 §4 任务 B |
| `app/.../ui/Numbers.kt`（新） | `Numbers.tokens/calls/money`：K/M/B 单位换算（兆=M） | 同上 |
| `app/.../ui/AboutScreen.kt` | 版本组加回 `Rust 内核` 行（读 `XiaoiCore.version()`），现在 5 行：APK / SDK / Rust 内核 / 能力桥端口 / MCP 协议 | 能编译，未真机 |
| `app/.../ui/Common.kt` | `SegmentedRow` 由 `private` 改 `internal`（供 ContributorRow 用） | — |
| `app/.../MainActivity.kt` | `HomeScreen(... onMessage = toast)` 传 snackbar 回调 | — |
| `hook/.../XiaoiHookModule.java` | **热切换关键**：hook 安装条件从 `safeIsActive(enabled,…)` 改为「端点+模型+密钥齐全就不看 enabled」；`enabled=false` 也装 hook（日志说明）。新增 `LlmProbe.maybeRun(...)` | 能编译；**未真机验证** |
| `hook/.../HookInstaller.java` | ① `install()` 同样只看配置完整不看 enabled；② 新增 `enabled()` 动态读 `sConfig`，三个 getter 拦截改为 `safeOverride(enabled(), …)`、视觉 `safeSupportsVision(enabled())`、标识 `safeProviderId(enabled(), …)`；③ `promptEnabled()` 含 `enabled()`，prompt hook 安装只看 `promptText` 非空，拦截时判断 `promptEnabled()`；④ `UsageHook.install()` 接入 | 能编译；**未真机验证** |
| `hook/.../UsageHook.java`（新） | 本地 token 采集：挂 `qm.i#access$handleUsage(?, ?, JSONObject, Continuation)`（只读，`chain.proceed()` 原样放行），读 `usage` 记到 `UsageStore.record(SRC_LOCAL)`。签名是探针实测的：`public static final Object access$handleUsage(i, j, org.json.JSONObject, Continuation)` | **未真机验证** |
| `hook/.../LlmProbe.java`（新） | 一次性方法签名探针：在配置目录放 `probe-llm` 文件后重启小爱，把 `qm.i` / `qm.j` 的方法签名打到 `xiaoi+` 日志 | 已用过一次（结果见上）；**是临时诊断代码，可保留或删**（见 §4 任务 E） |

**已验证的只有**：
- `bash tests/run.sh` → 467 项全过（Contract 37 / ConfigPort 41 / Bridge 154 /
  ConfigStore 57 / MemoryDoc 32 / Usage 59 / SdkClient 87）+ 示例 `OK`
- `cargo test` → 40 项全过
- `./gradlew :app:assembleRelease` → BUILD SUCCESSFUL
- 但**所有 UI / hook 行为改动都没有上真机验证**。

## 3. 已验证的事实（可引用，不用重做）

- 关键发现：8.2.90 的 `qm.i` 里有 `access$handleUsage`，实测签名：
  `public static final Object access$handleUsage(i, j, JsonObject, Continuation)`；
  `qm.j` 也有 `access$handleUsage(j, j, ByteReadChannel, Function0, Continuation)`。
  `UsageHook` 用的是 `qm.i` 那个（带 `JSONObject` 参数）。
- 真机 `xiaoai_usage`（1.0.5 发布版）：
  - `upstream` 可用：`GET https://api.ttyai.cc/v1/usage` → `used=20.858412, remaining=4.141588, plan="Deepseek 官转Key"`；
  - 注意网关**对尾斜杠 404**，`UsageProbe` 已修（提交 `d05bf43`）；
  - `local` 之前为空（拦截挂点没接）——本次 `UsageHook` 就是补这个。
- 真机对话确实走 ttyai：一次对话后 `used 15.69197 → 15.711322`（+0.01935 元）。
- 配置存储：`/data/data/com.miui.voiceassist/files/xiaoi-plus/config.json`（0600/0700），
  当前 `baseUrl=https://api.ttyai.cc/v1`，`model=deepseek-v4.1-flash`，`enabled=true`。
- 测试设备状态：`192.168.0.118:5555`（adb over TCP，adbd 即 root）。
  **手机上最后装的是 debug 包**（为跑 `LlmProbe` 装过一次），**不是** 1.0.5 release；
  接手后先 `:app:assembleRelease` + `install -r`（用户在用手机时先别动，见 §6）。
- Key 在 KeePass：`/AI服务/蓝色大头鱼中转 API（ttyai.cc）`（用 keepass skill 读，别写进代码/文档）。

## 4. 待完成任务（按优先级）

### A. 【P0】真机验证「热切换」与「本地 token 计数」

目标：证明两件事，并在 `docs/release-1.0.6.md`（新建）里贴日志证据。

1. **安装**：`./gradlew :app:assembleRelease` → `install -r app/build/outputs/apk/release/app-release.apk`。
   重启小爱，确认日志：
   - 三个进程都有 `hook 已生效 3/3`（即使 `enabled=false`，只要配置完整也应装）；
   - 有 `用量采集已挂上（本地 token 计数生效）`（若显示「未挂上」→ 看 `qm.i` 方法是否改名）。
2. **热切换（不重启小爱）**：
   - 在主页拨 `使用第三方模型` 开关（或增强页切换）；
   - 立即发一条消息（ADB 键盘输入，见 §5），确认：
     - 关 → 走官方模型（回复来自小爱官方；ttyai 账本 `used` 不涨）；
     - 开 → 走 ttyai（日志出现 `生效 BASE_URL / API_KEY / MODEL`，账本 `used` 涨）；
     - 全程**没有重启小爱进程**（`pidof com.miui.voiceassist` 不变）。
   - 预期实现依据：`HookInstaller.enabled()` 每次请求读 `sConfig`，
     `XiaoiHookModule`/`HookInstaller` 只在配置完整时跳过安装、不看 `enabled`。
3. **本地 token 计数**：
   - 说一句话后调 `xiaoai_usage`（`refresh=false`），检查 `local[]` 非空，
     有 `promptTokens/completionTokens/reasoningTokens/cachedTokens/calls`；
   - 核对：`local` 的 prompt+completion 与中转站/响应体大致相符即可；
   - 若 `local` 仍为空：检查 `UsageHook.install` 是否返回 true；用 `LlmProbe` 再扫一次
     `qm.i`/`qm.j` 方法签名；考虑 fallback：挂 `qm.j#streamCompletion` 读流式 usage，
     或挂 `qm.i#streamCompletion`。**注意不要破坏 `ready`/`enabled` 语义。**
4. **UI 验证**：
   - 主页三板块顺序/内容；关于页 5 行版本；
   - 「使用第三方模型」开关切换后状态横幅文字正确（`模型重定向已生效` ↔ `已切回官方模型`）；
   - 调用量两张卡：第三方 = `N 次 · X tokens`（用 `Numbers.tokens`，兆显示 M）；
     官方 = 估算金额（`≈ x 元（估算）`）；
   - GitHub 帮助两行能跳浏览器；贡献人员卡片 + 「参与贡献」能跳 GitHub。

验收标准：以上每条都有日志或截图/录屏证据，写进 `docs/release-1.0.6.md`（真机证据）。

### B. 【P1】贡献卡片头像：GitHub 头像 + 本地缓存

用户原话：「贡献卡片可以先只显示我一个人，**链接 GitHub 头像使用本地缓存**」。
现在 `ContributorRow.kt` 用的是**首字母圆标**（本地绘制），**不符合要求**：

- 需要拉 `https://github.com/xuanyuanluoxue.png`（或 `avatars.githubusercontent.com`），
  下载一次后缓存到 `context.cacheDir/avatars/`，离线用缓存，失败回落首字母圆标；
- 项目目前**没有任何图片库**（AGENTS 约定：零第三方依赖 / 不在 app 引 Coil）。
  建议手写：`HttpURLConnection` 下载 → `BitmapFactory.decodeStream` → 写盘（`filesDir` 或 `cacheDir`），
  用 `remember` 异步加载；注意主线程不做 IO；
- 若认为不引库实现成本高，先和用户确认是否接受首字母圆标。

### C. 【P2】官方模型调用量（真统计）

目前官方模型只有 `officialDeltaEstimate`（账本差值，且非精确账单）。
用户说「后续：可以热切换官方模型…Hook 成功之后，官方的模型也会被本模块接管」。
- 若官方模型请求也经过 `qm.i#access$handleUsage`，可直接按「当前是否启用第三方」把
  `UsageRecord` 分成 `local`（三方）与 `official`；`UsageStore` 加来源；
- 需要验证官方模型响应里是否带 `usage`（不确定，需真机发一条官方对话并看日志/`xiaoai_usage`）；
- 若官方响应不带 `usage`，只能保留账本差值估算，并在文档里写清限制。

### D. 【P2】`xiaoai_status` / 文档口径跟随「热切换」

- `HostTools.status()` 里 `redirectActive = safeIsActive(c.enabled, …)` 仍正确；
  但 `note` 现在写死「模型重定向已安装」，与「已切回官方（hook 仍在）」不一致，建议改成：
  hook 在但 enabled=false → `"hook 已安装，当前走官方模型（可热切换）"`；
- `docs/bridge.md` / `docs/ui.md` 更新（见 §6）；
- `HookInstaller` 现在要求配置完整 = `baseUrl + model + apiKey` **三者齐**才装 hook
  （原来 `safeIsActive` 只要求 baseUrl+model）。请确认：对「本地无鉴权端点」是否会误伤？
  若需要，把 apiKey 从完整性判断里去掉（只要求 endpoint+model）。

### E. 【P3】清理临时诊断代码

- `LlmProbe.java` 是这次为探方法签名临时加的（触发：配置目录放 `probe-llm` 文件，
  onPackageReady 时打日志并删文件）。发布前决定：删掉，或保留（它只读、不联网、仅文件名触发）。
- `HomeScreen.kt` 里可能残留未用的私有函数/import（`InfoGroup`、`Icons.Filled.Person`、
  `LocalContext`、`rememberCoroutineScope` 等），编译不报错但没有用，清理一下。
- `UsageCard.kt` 里 `fmt()`/`money()` 可改用 `Numbers`（避免两套格式化）。
- 检查 `HomeScreen` 使用 `s.hooksOn && enabled` 判断生效；如果 `xiaoai_status` 改口径，注意别把
  `hooksOn`（= hook 活跃）与 `redirectActive`（= enabled 且有配置）混用。

### F. 【发布】1.0.6

- 版本：`app/build.gradle.kts` `versionName 1.0.5 → 1.0.6`、`versionCode 11 → 12`；
  SDK 版本 `gradle.properties sdkVersion 0.6.0`（本轮无 SDK API 变更，可不升；
  若改了 `sdk-*` 再升）。
- 产物：`artifacts/xiaoi-plus-1.0.6.apk` + `.sha256`；
- 新建 `docs/release-1.0.6.md`（含真机证据）；更新 `AGENTS.md`/`README.md` 测试数 467→新数；
- 提交并确认工作区干净。

## 5. 真机验证操作速查（注意键盘必须用 ADB 键盘）

- 输入法：`adb -s 192.168.0.118:5555 shell 'settings put secure default_input_method com.android.adbkeyboard/.AdbIME'`
  （需要输入中文时；用完可切回 `com.tencent.wetype/.plugin.hld.WxHldService`）
- 打开小爱聊天：`am start -n com.miui.voiceassist/com.xiaomi.voiceassistant.TabHostMainActivity`
- 点输入框（1280x2772，y≈2510）→ `am broadcast -a ADB_INPUT_TEXT --es msg "你好，说一句话"` →
  点发送（约 1110, 2470）
- 看 hook 日志：`adb logcat -d -s 'xiaoi+'`
  （注意 `logcat -c` 后 app 进程被重启会先刷 `模块已加载`；日志环有容量限制）
- 证书/令牌：桥令牌在 App 的 prefs（`xiaoi_model`），不要写进文档；中转 API key 在 KeePass。
- 端口转发：`adb forward tcp:18771 tcp:8771`，MCP 请求：
  `POST http://127.0.0.1:18771/mcp?profile=full`，`Authorization: Bearer <token>`，
  JSON-RPC `tools/call`：`xiaoai_usage` / `xiaoai_config` / `xiaoai_switch_model`（两步确认）。
- **用户明确要求：用户正在使用手机时不要动手机。** 要验证/安装前先确认。

## 6. 文档待更新清单（本轮已更新/待更新）

本轮已更新：
- `docs/ui.md`：主页三板块、关于页含 Rust 内核、二级页新增「用量」。
- `README.md`：界面表格（主页/关于）与测试数 467。
- `AGENTS.md`：测试数 467、docs 列表加 `PLAN.md`。
- `docs/ROADMAP.md`：顶部加 1.0.6 WIP 注记。

待下一版完成时更新：
- `docs/release-1.0.6.md`（新建）
- `docs/bridge.md`：`xiaoai_usage` 的 `local` 挂点改为「已接（UsageHook）」
- `docs/ui.md`：如果头像改为 GitHub 缓存，补一句数据来源与缓存位置

# PLAN — 未完成开发交接（下一版 1.0.6）

> 更新：2026-12-14 · 分支 `feat/sdk-xiaoi` · 基线 `d05bf43`（1.0.5 / SDK 0.6.0）
> **状态：开发已暂停。** 代码在 `48af37d` + 本轮未提交改动（见 §2）；**全部 UI / hook 行为仍未真机验证**。
> 接手顺序建议：先把本轮改动读一遍 → 按 §4A 上真机验证 → 修问题 → §4F 发布。

## 1. 本轮目标（用户原话整理）

1. 主页重做：只保留三个板块 —— **系统信息及核心状态**、**GitHub 帮助**、**贡献人员**。
   - 删掉只读/完整档工具数字卡、工具清单、提示词遥测、Rust 内核行（旧代码残留/没价值）。
   - **Rust 内核版本移到「关于」页**（关于页是扩展信息的地方）。
2. 主页显示**调用量**：第三方模型 / 官方模型；先用本地计数（token），大数换算 K/M/B（兆=M）。
3. 贡献人员：先只展示作者（轩辕落雪），**GitHub 头像用本地缓存**；
   加「参与贡献」→ 仓库首页；另加「问题反馈」→ 新建 Issue。
4. **一键切换「官方 ↔ 第三方模型」，不需要重启小爱**。
   - hook 安装后一直留在进程里；开关只决定「这次请求是否改写」。
5. 后续（用户提过，未做）：官方模型的**真实**调用量（现在已有按来源分桶的本地计数，
   但是否覆盖官方请求还需要真机确认）。

## 2. 代码现状

### 已提交（`48af37d`）
主页三板块、`Links` / `ContributorRow` / `Numbers`、关于页加回 Rust 内核、
`XiaoiHookModule` / `HookInstaller` 热切换改造、`UsageHook`（挂 `qm.i#access$handleUsage`）、
`LlmProbe`（一次性签名探针）。

### 本轮新增、**未提交**（`git status` 可查）

| 文件 | 内容 | 验证 |
|---|---|---|
| `app/.../ui/AvatarCache.kt`（新） | GitHub 头像下载 + 本地缓存：`cacheDir/avatars/<key>.png`，先读盘再联网，1MB 上限，先写 `.tmp` 再改名；失败返回 null | 编译通过，**未真机** |
| `app/.../ui/ContributorRow.kt` | 改为异步加载 `Links.GITHUB_AVATAR`（`https://github.com/xuanyuanluoxue.png?size=120`），有图用图、否则回落首字母圆标 | 同上 |
| `app/.../ui/Links.kt` | 新增 `GITHUB_AVATAR` 常量 | — |
| `app/.../ui/HomeScreen.kt` | 调用量分两张卡：第三方=`local`、官方=`official`；官方无本地计数时回落 `officialDeltaEstimate`；清理未用 import 与 `InfoGroup` | 同上 |
| `hook/.../HookInstaller.java` | `enabled()` 改为包内可见（给 `UsageHook` 用）；配置完整性判断**放宽为 endpoint+model**（不再强制 apiKey，避免误伤本地无鉴权端点） | 编译通过 |
| `hook/.../XiaoiHookModule.java` | 同上：完整性只看 endpoint+model；日志文案同步 | — |
| `hook/.../HostTools.java` | `xiaoai_status.note` 按状态给三种：已生效 / `hook 已安装，当前走官方模型（可热切换…）` / 未安装 | — |
| `hook/.../UsageHook.java` | 采集时按 `HookInstaller.enabled()` 分桶：启用→`local`（第三方），关闭→`official`（官方） | **未真机** |
| `hook/.../UsageStore.java` | `snapshot` 多返回 `official` 段；`note` 文案更新 | — |
| `app/.../ui/UsageCard.kt` | 新增「官方模型（本地计数）」卡；`fmt`/`money` 改用 `Numbers`（删除重复实现） | — |

### 已验证

- `bash tests/run.sh` → **467 条全过**（Contract 37 / ConfigPort 41 / Bridge 154 /
  ConfigStore 57 / MemoryDoc 32 / Usage 59 / SdkClient 87）+ 示例 `OK`
- `cargo test` → 40 条全过
- `./gradlew :app:assembleRelease` → BUILD SUCCESSFUL
- **没有真机验证**：所有 UI 改动、热切换、`UsageHook` 的 local/official 分桶。

## 3. 已验证的事实（可直接引用）

- 8.2.90 `qm.i` 有 `access$handleUsage`，实测签名：
  `public static final Object access$handleUsage(i, j, org.json.JSONObject, Continuation)`；
  `UsageHook` 挂的就是它（只读，`chain.proceed()` 原样放行）。
- `qm.j` 也有一个 `access$handleUsage(..., ByteReadChannel, Function0, Continuation)`，未使用。
- 1.0.5 真机 `xiaoai_usage`：`upstream` 可用（`used=20.858412 / remaining=4.141588 /
  plan=Deepseek 官转Key`）；网关对 `/v1/usage/` **尾斜杠 404**（已修，`d05bf43`）。
- 真机一次对话 `used 15.69197 → 15.711322`（+0.01935 元）→ 第三方确实生效。
- 配置：`/data/data/com.miui.voiceassist/files/xiaoi-plus/config.json`（0600/0700），
  当前 `baseUrl=https://api.ttyai.cc/v1`，`model=deepseek-v4.1-flash`，`enabled=true`。
- **设备当前离线**（`adb devices` 为空）；上次连上时手机装的是 debug 包（跑探针用），
  不是 1.0.5 release。
- Key 在 KeePass：`/AI服务/蓝色大头鱼中转 API（ttyai.cc）`（不要写入代码/文档）。

## 4. 待办（按优先级）

### A.【P0】真机验证（必须先做）

1. `./gradlew :app:assembleRelease` + `install -r app/build/outputs/apk/release/app-release.apk`。
2. 重启小爱后确认日志：
   - 三进程 `hook 已生效 3/3`（`enabled=false` 时也应安装：配置完整即可）；
   - `用量采集已挂上（本地 token 计数生效）`（若「未挂上」→ `UsageHook.install` 返回 false，
     检查 `qm.i` 是否改名；可放 `probe-llm` 文件重跑 `LlmProbe`）。
3. **热切换**：主页开关（或增强页）切换后**不重启小爱**立刻对话：
   - 关 → 官方模型（ttyai 账本 `used` 不涨）；
   - 开 → 第三方（日志 `生效 BASE_URL/API_KEY/MODEL`，账本 `used` 涨）；
   - `pidof com.miui.voiceassist` 全程不变。
4. **本地计数分桶**：
   - 第三方对话后 `xiaoai_usage.local[]` 非空；
   - 切到官方再说一句 → `official[]` 非空（若仍为空，说明官方请求不经过
     `qm.i#access$handleUsage`，则需要另找挂点，或明确告诉用户「官方只能估算」）。
5. **UI**：主页三板块、关于页 5 行、开关文案、调用量两张卡（K/M 显示）、
   GitHub 链接、贡献卡片头像（**首次需联网**，之后离线应仍显示）。

> 验收证据写进 `docs/release-1.0.6.md`（新建）。

### B.【P1】验收后收尾

- 如果官方 `official` 分桶为空且找不到挂点：`HomeScreen` 的官方卡回落
  `officialDeltaEstimate` 已实现，只需在文档里写清限制。
- `LlmProbe`：决定保留（只读、仅 `probe-llm` 文件触发）或删除；删除时同步去掉
  `XiaoiHookModule` 里的调用。
- 确认头像缓存的清理策略（当前靠系统清 cacheDir，无主动清理）。

### C.【发布】1.0.6

- `app/build.gradle.kts`：`versionName 1.0.5 → 1.0.6`、`versionCode 11 → 12`。
- SDK 版本：本轮**无 `sdk-*` API 变更**，`gradle.properties sdkVersion=0.6.0` 可不动。
- `artifacts/xiaoi-plus-1.0.6.apk` + `.sha256`；`docs/release-1.0.6.md`（含真机日志）。
- 文档：`AGENTS.md` / `README.md` 测试数（当前 467）、`docs/bridge.md` 把
  `xiaoai_usage` 的 `local` 标注为「已接（UsageHook）」，`docs/ui.md` 补头像缓存来源。
- 提交并确认工作区干净。

## 5. 真机验证速查

- **键盘必须用 ADB 键盘**：
  `adb -s 192.168.0.118:5555 shell 'settings put secure default_input_method com.android.adbkeyboard/.AdbIME'`
  （用完切回 `com.tencent.wetype/.plugin.hld.WxHldService`）
- 打开小爱聊天：`am start -n com.miui.voiceassist/com.xiaomi.voiceassistant.TabHostMainActivity`
- 输入框（1280x2772，y≈2510）→ `am broadcast -a ADB_INPUT_TEXT --es msg "..."` → 发送（≈1110,2470）
- 日志：`adb logcat -d -s 'xiaoi+'`
- 桥：`adb forward tcp:18771 tcp:8771`，`POST http://127.0.0.1:18771/mcp?profile=full`，
  `Authorization: Bearer <app prefs 里的 token>`；工具：`xiaoai_usage` /
  `xiaoai_config`（full 档带 `editable`）/ `xiaoai_switch_model`（两步确认）。
- **用户正在用手机时不要动。**

## 6. 文档状态

本轮已更新：
- `PLAN.md`（本文）：进度、已验证/未验证、待办。
- `docs/ui.md`：主页三板块、关于页 Rust 内核、二级页「用量」。
- `README.md` / `AGENTS.md`：测试数 467、docs 列表加 `PLAN.md`。
- `docs/ROADMAP.md`：顶部 1.0.6 WIP 注记。

发布前待更新：
- `docs/release-1.0.6.md`（新建，含真机证据）
- `docs/bridge.md`：`xiaoai_usage` 的 `local` 改为「已接（UsageHook）」并补 `official` 段
- `docs/ui.md`：头像来源（GitHub 头像，缓存 `cacheDir/avatars/`）
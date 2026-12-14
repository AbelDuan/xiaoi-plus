# 小爱plus

> 给小爱换个模型 —— 基于 **libxposed modern API 102** 的 LSPosed / Vector 模块。
> 产品名是 **小爱plus**；仓库目录沿用 `xiaoi-sdk`（历史原因），
> `sdk-protocol` / `sdk-client` 只是其中几个模块，不是产品名。

**当前发布：APK 1.0.7-20261214（versionCode 14）· SDK 0.6.0 · 内核 0.2.0**

> 产物：`artifacts/xiaoi-plus-1.0.7-20261214.apk`
> SHA-256 `F88CDBCBD3DBF8A962F3B9BBAB93BA6E027EBDA34ECBF7FCD2C8DE9E38084721`
> 关于页底部多了一个「支持」二级页（爱发电 + 微信收款码）；1.0.5-20261214 的本地 token 计数、
> MCP 9 个工具、预测性返回与下拉刷新都还在。
> 逐条证据见 [docs/release-1.0.7.md](docs/release-1.0.7.md) 与 [docs/v1.0.md](docs/v1.0.md)。

已适配小爱：`8.2.65.4714`、`8.2.70.8421`、`8.2.81.10409`、`8.2.90.11316`。

---

## 它能做什么

把「超级小爱」的对话请求指到你自己的 OpenAI 兼容端点，并把模块自身状态用
**同一套本机 HTTP 接口**暴露给界面、curl 与小爱自己。

| 能力 | 怎么开 | 实现 | 失败时 |
|---|---|---|---|
| 模型重定向 | 端点 / API Key / 模型 | hook 配置类的三个 getter（原子安装） | 不安装任何 hook |
| 图片理解 | `vision` | hook `getSupportsVision()` → `true` | 只关闭该能力 |
| 请求头标识 | `marker` | `getModelProviderId()` → `X-Model-Provider-Id: xiaoi-plus` | 只关闭该能力 |
| 提示词注入 | `promptText` / `promptMode` | 版本表里的多个提示词出口 + `AgentDefinition.systemPrompt` 字段注入 | 只关闭该能力 |
| 本地 token 计数 | 自动（hook 装上就有） | 拦下 LLM 客户端的 usage 处理入口，只读放行 | 只影响统计 |
| 官方 ↔ 第三方切换 | 主页开关 | hook 一直装着，`enabled` 只决定「这次是否改写」 | 保持当时那一路 |
| MCP | `bridge` + 令牌 | `127.0.0.1:8771` 上的 MCP 服务端，注册进小爱「个人 MCP 服务」 | MCP 不可用，重定向照常 |

提示词合并是**幂等**的（注入块带 `<!-- xiaoi-sdk:prompt v1 -->` 标记），
`append`（默认）追加到原生提示词末尾、`replace` 整段覆盖；
支持 `{{date}}` `{{time}}` `{{model}}` `{{device}}` 四个占位符，在注入那一刻渲染。

---

## 安装与启用

1. 安装 APK
2. 打开 **Vector 管理器** → 模块列表 → 「小爱plus」→ **启用模块**
3. 作用域里**勾选「超级小爱」**
4. 强制停止小爱并重新打开

`META-INF/xposed/module.prop` 里声明了 `staticScope=true`，但仍需管理器授权——
这是框架的安全设计，不能用脚本绕过。

> 实测踩坑：**装完新 APK 后等 5–6 秒再重启小爱**，Vector 可能还拿着旧的模块 APK 路径，
> 日志会出现 `内核=unavailable（无法创建目录 …）` / `NoSuchFileException …/base.apk`。
> 等几秒再重启一次即可（本机复现过两次）。

---

## 怎么确认它真的生效

```bash
adb -s <设备> logcat -d -s "xiaoi+:*"
```

三条进程（主进程 / `:core` / `:voice_trigger`）都会各装一次，预期输出：

```
模块已加载 api=102 framework=Vector 2.2 内核=ok v0.2.0 已适配=8.2.65.4714,…
目标版本 8.2.90.11316，开始安装
用量采集：已挂 i#access$handleUsage/4参
用量采集：已挂 i#i/3参
用量采集：已挂 i#q/3参
用量采集已挂上（本地 token 计数生效）
hook 已生效 3/3（配置类 sm.a，内核 0.2.0）+ 视觉=on 标识=on 提示词=off
```

**「生效」那几行只在小爱真的发起模型请求时出现**（`enabled=false` 时不会出现）：

```
生效 MODEL = DeepSeek-Flash
生效 BASE_URL = https://api.minimaxi.com      ← 只给 host，不给路径
生效 API_KEY = 已设置(125 字符)                ← 只给长度
模型标识已改走请求头 X-Model-Provider-Id=xiaoi-plus
视觉开关已改写 getSupportsVision=true
```

所以「装上了」和「生效了」是两件事：只有前面那批 = 配置完整但当前走官方模型。

---

## 已知行为（都是实测结论，不是推测）

| 现象 | 实测 | 说明 |
|---|---|---|
| 开关 **关** → 官方 | 立即生效，无 `生效` 日志，pid 不变 | 本机实测：关掉后下一条对话就走官方，全程未重启小爱 |
| 开关 **开** → 第三方 | 改配置后同一进程内**没**观察到 `生效` 日志；重启小爱后立刻生效 | 方向不对称，疑客户端缓存配置（见 docs/v1.0.md §4.3） |
| `local` 桶 | 有真数 | 上游必须返回 `usage`；本机用 MiniMax M Plan 端点（模型 id `DeepSeek-Flash`）验到 3 条 |
| `official` 桶 | 有真数，但语义待修正 | 本机记到的是路由/快速层模型 `qwen35_9B_fast-miclaw-pd`，不是「官方主模型」 |
| Root 检测 | KernelSU 设备显示「未授权 / 没有可用的 su」 | 「重启超级小爱」按钮因此不可用 |
| MCP 工具 | 只读档 6 个、完整档 9 个 | `tools/list` 真机返回 9 个（含 `xiaoai_test_model`） |

更多限制（只绑回环、小爱退出即消失、记忆写无锁…）见
[docs/bridge.md](docs/bridge.md) 的「已知限制」。

---

## 模块与分层

```
sdk-protocol   Java 8   契约常量 / ToolCatalog / TargetConfig / Json（Apache-2.0，零依赖）
sdk-client     Java 8   MCP 客户端 + HostTools（Apache-2.0，只依赖 sdk-protocol，零第三方依赖）
sdk-xiaoi      Java 8   小爱宿主适配：XiaoiConfig / ConfigStore / Owner / Negotiation / UsageLedger / UsageProbe
sdk-server     Java 8   MCP 服务端：HTTP + JSON-RPC 分发 + 工具注册表 + 写闸门
sdk-native     AAR       内核的 JNI 入口 XiaoiCore + 预编译 .so（3 个 ABI）
rust/xiaoi-core          版本映射表 + 改写决策 + 提示词合并（纯逻辑，cargo test）
rust/xiaoi-jni           JNI 桥 → libxiaoi_jni.so
hook           Java 17  libxposed 实现 + MCP 工具集（8771）+ 用量采集
app            Kotlin   设置界面（Material 3 Expressive）
tests          纯 JVM   467 条断言（无 JUnit）+ 可运行示例
```

依赖方向（`build.gradle.kts` 实测）：

```
sdk-protocol ← sdk-client ← sdk-xiaoi
sdk-protocol ← sdk-server
sdk-native（只带 .so 与 XiaoiCore，无模块依赖）
hook  → sdk-protocol(api) + sdk-client + sdk-native + sdk-server + sdk-xiaoi
app   → sdk-protocol + sdk-client + sdk-native + hook（仅为把模块入口打进同一个 APK，代码里不 import hook）
```

**核心逻辑在 Rust**：版本映射与改写决策用 `cargo test` 秒级验证，通过 JNI 暴露。
Java 只做框架强制要求的部分（`XposedModule` 子类、`hook().intercept()`）。

### 版本映射表

小爱每个版本都重新混淆，同一个类在不同版本里名字不同。名字集中在
`rust/xiaoi-core/src/version.rs`：**新增一个版本 = 加一条 `Profile`**，不改 Java。

```rust
Profile::new("8.2.90.11316", "模型重定向 / 视觉开关 / 请求头标识 / 系统提示词", [
    "sm.a",     // Config
    "sm.f",     // Vision
    "qm.i",     // RequestBuilder
    // …Facade / AgentDefinition / CliService
])
```

版本判定不靠版本号字符串，靠**类名指纹**（compileSdk 37 起
`ApplicationInfo` 已经没有 `versionName`）。

---

## MCP 服务端（8771）

模块在小爱进程内开 `127.0.0.1:8771`，把自己注册进小爱的「个人 MCP 服务」。

| 工具 | 档位 | 作用 |
|---|---|---|
| `xiaoai_status` | 只读 | 内核版本、hook 是否真生效、配置可否写、MCP 端口、已适配版本 |
| `xiaoai_config` | 只读 | 当前配置（端点只给 host，密钥只给长度；full 档额外带明文用于回填） |
| `xiaoai_logs` | 只读 | 进程内环形日志（最多 300 条，可按 `seq` 增量拉） |
| `xiaoai_stats` | 只读 | **MCP 工具**的调用统计（不是模型请求数） |
| `xiaoai_prompt` | 只读 | 提示词模式 / 正文 / 占位符 / 出口数 / 注入命中次数 |
| `xiaoai_usage` | 只读 | `local`（第三方，实采）/ `official`（另一路，实采）/ `upstream`（中转站账本）/ `officialDeltaEstimate`（估算） |
| `xiaoai_memory` | 完整 | 按 `##` 小节读写 `MEMORY.md` / `outline.md`（两步确认） |
| `xiaoai_test_model` | 完整 | 真发一次最小 chat 请求，回答「这套端点 / 密钥 / 模型现在能不能对话」；不写配置，会消耗一次极小额度 |
| `xiaoai_switch_model` | 完整 | 写配置并热更新；预览里的 API Key 只给长度 |

档位由 `?profile=` 决定，默认只读。写操作两步确认（令牌带参数指纹、一次性、60 秒）。
细节见 [docs/bridge.md](docs/bridge.md)。

---

## 界面

三页一级 + 七个二级。划分依据是「来这儿想干什么」：

| 页面 | 回答什么 | 写操作 |
|---|---|---|
| 主页 | 系统信息与核心状态（生效状态 / 当前模型 / 端点 / MCP / 开关 / 调用量）、帮助与反馈、贡献人员 | 只有「使用第三方模型」开关 |
| 增强 | 第三方大模型 / 记忆 / MCP / 用量；Skill 与更多 Agent 能力「规划中」 | 有（写前确认） |
| 关于 | APK / SDK / MCP 端口 / MCP 协议（四行）、已适配版本、导出、作者与许可、支持 | 无 |

二级页：第三方大模型、记忆、MCP、日志、用量、设置（右上角 ⚙）、支持（关于页底部）。
界面与外部客户端走**同一套 HTTP 接口**，所以「界面正常」本身就是 MCP 可用的一条证据；
不可用就显示原因，不显示假数据。详见 [docs/ui.md](docs/ui.md)。

---

## 构建与测试

```bash
./gradlew :app:assembleRelease     # → app/build/outputs/apk/release/app-release.apk
./gradlew :sdk-protocol:jar :sdk-client:jar    # 只出 SDK（不需要 NDK）

cargo test --manifest-path rust/Cargo.toml     # 40 项
bash tests/run.sh                              # 467 项 + 可运行示例
```

本版实测：`assembleRelease` BUILD SUCCESSFUL；`tests/run.sh` **467 通过 / 0 失败**
（Contract 37 / ConfigPort 41 / Bridge 154 / ConfigStore 57 / MemoryDoc 32 / Usage 59 / SdkClient 87）。

`tests/run.sh` 直接按源码编译 `sdk-protocol` + `sdk-client` + MCP 的纯逻辑 + 测试，
零依赖、无需 Gradle；它把 `hook/…/bridge/` 一起编进来，编译通过本身就证明这些类没有 android 引用。

| 依赖 | 用途 | 缺失时 |
|---|---|---|
| JDK 21 | 构建（目标字节码 17） | 编不过 |
| Rust stable + 3 个 Android target | 编译内核 | `:sdk-native:buildRust` 报错 |
| Android NDK 27.2 | 交叉编译链接器 | 同上 |
| mingw-w64 | Windows 上的 Rust 链接器 | 编不过 |

Rust 不在默认 PATH：用 `$env:USERPROFILE\.cargo\bin\cargo.exe`。装法见
[docs/rust-integration.md](docs/rust-integration.md)。

---

## 安全设计

| 机制 | 作用 |
|---|---|
| 端点预检 | 保存前探测端点，连不上给警示（但仍允许保存，内网端点与受限网关会误报） |
| 原子安装 | 三个 getter 必须全部装上才生效，否则回滚 |
| 附加能力降级 | 视觉 / 标识 / 提示词 / 用量任一失败只关闭该能力 |
| 凭据脱敏 | 日志只记长度；`xiaoai_config` 只给 host 与长度；`xiaoai_switch_model` 的预览与审计同样只给长度 |
| 版本绑定 | 配置记录目标版本；小爱升级后映射可能过期，默认拒绝而非硬套（可手动开「未适配版本手动安装」） |
| 通道开关不进通道 | `bridge` / `token` 存在 App 侧 prefs，从 MCP 里改一律拒绝 |
| MCP 鉴权 | Bearer 令牌，空令牌不启动；只绑 `127.0.0.1` |

---

## 还没做 / 没验证

- 开关「开」方向的热生效（见上表）与根因
- `official` 桶的语义（现在记到的是路由层模型）
- 头像缓存文件名对中文名会退化成 `____.png`（多贡献者会互相覆盖）——待修
- 用量落盘（现在只在内存，重启清零）
- 写操作类非幂等动作（通知 / 开应用 / 打电话）需要先补幂等键
- LSPosed 官方版验证（当前只有 Vector v2.2）

路线与依赖关系见 [docs/ROADMAP.md](docs/ROADMAP.md)。

---

## 文档

| 文档 | 内容 |
|---|---|
| [docs/v1.0.md](docs/v1.0.md) | **当前实现总览 + 真机证据 + 限制清单**（先看这份） |
| [docs/architecture.md](docs/architecture.md) | 模块分层、依赖方向、数据流、分层禁区 |
| [docs/bridge.md](docs/bridge.md) | MCP：档位、工具、写闸门、注册机制、限制 |
| [docs/ui.md](docs/ui.md) | 页面结构、数据来源、M3 Expressive 约束 |
| [docs/sdk.md](docs/sdk.md) | SDK 使用手册：坐标、API、错误码 |
| [docs/sdk-xiaoi.md](docs/sdk-xiaoi.md) | 配置与协商层设计 |
| [docs/sdk-integration.md](docs/sdk-integration.md) | 集成指南：拿哪些坐标、怎么起服务端 |
| [docs/rust-integration.md](docs/rust-integration.md) | 内核集成与 JNI 踩坑 |
| [docs/ROADMAP.md](docs/ROADMAP.md) | 路线图与已知风险 |
| [docs/release-1.0.7.md](docs/release-1.0.7.md) | 本版发布说明（去掉到不了付款页的 GitHub 赞助行） |
| [docs/release-1.0.6.md](docs/release-1.0.6.md) | 关于页「支持」二级页（已被 1.0.7 取代） |
| [docs/release-1.0.5.md](docs/release-1.0.5.md) | 更早：本地 token 计数、MCP 9 工具、动效与下拉刷新 |
| [docs/README.md](docs/README.md) | 文档索引（含各历史版本说明与早期验收记录） |

---

## 版本策略

- **对外版本只有 `sdkVersion`**（`SdkInfo.VERSION`，当前 0.6.0）：协议层 + 内核 +
  宿主适配层一起发版。界面「关于」页显示 APK / SDK / MCP 端口 / MCP 协议四行，只有 SDK 是引擎版本。
- **APK 是壳**：`versionName` / `versionCode` 在 `app/build.gradle.kts`，与 SDK 独立演进。
  本版 `1.0.5-20261214` / `12`。
- 版本号只改 `gradle.properties` 的 `sdkVersion`（SDK）与 `app/build.gradle.kts`（APK）。

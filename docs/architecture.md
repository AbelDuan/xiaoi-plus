# 分层架构

> 产品：**小爱plus**（仓库目录 `xiaoi-sdk` 是历史命名，`sdk-*` 只是其中的协议组件）
> 2026-12-11 · 对应 `1.0.0`
> 代码总量：Java/Kotlin 6661 行 + Rust 986 行

分层的目的不是「看起来整齐」，而是**让变化落在该落的地方**：小爱升级改的是混淆名，
改 `L1` 的映射表；协议演进改的是 `L0`；换 UI 只动 `L6`。任何一层出问题，不该牵连别的层。

```
┌──────────────────────────────────────────────────────────────┐
│  L6 表现层        Compose 设置页（Compose 是硬约束，改不了）      │
├──────────────────────────────────────────────────────────────┤
│  L5 编排层        生命周期：什么时候装 hook、什么时候起桥         │
├──────────────────────────────────────────────────────────────┤
│  L3 传输层        HTTP + JSON-RPC 分发（纯 JVM，可单测）         │
│  L4 治理层        档位 / 确认令牌 / 审计 / 上限（纯 JVM，可单测）  │
├──────────────────────────────────────────────────────────────┤
│  L2 翻译层        小爱内部 API ←→ 我们的稳定语义（Android 绑定）  │
├──────────────────────────────────────────────────────────────┤
│  L1 内核层        版本映射 + 改写决策 + 提示词（Rust，纯函数）     │
│  L0 契约层        协议 / 配置 / 错误码 / JSON（可独立发布的 SDK）  │
└──────────────────────────────────────────────────────────────┘
```

依赖方向**只能向下**：L6 可以用 L5/L3，L2 只能用 L1/L0。反向依赖视为设计错误。

## 版本：对外只有一个（SDK 版本）

**SDK 就是引擎，不是「一堆工具类」。** 协议（L0）、内核（L1）、传输与治理（L3/L4）
一起发一个版本号，就是 `gradle.properties` 的 `sdkVersion`（`SdkInfo.VERSION`）；
Rust crate 自己的 `version`（当前 0.2.0）只是构建产物内部的实现细节，**不作为对外版本**。
所以界面只显示「SDK 版本」一行，别再单列「Rust 内核版本」——那会让用户以为有两个东西要升级。

- 想确认内核到底在不在：看「已适配的小爱版本」列表能不能读出来，或导出报告里的
  `coreVersion` / `coreError`（诊断信息，不进界面主字段）。
- 服务端（`xiaoai_status`）仍会如实返回 `coreVersion`，那是给排障用的，不是版本号。

**APP 是壳**：界面只做交互与展示，配置与工具调用全部经由 SDK
（`BridgeRepo` → `sdk-client.HostTools` / `McpClient`），不自己拼 HTTP、不自己解析 JSON。

> **0.4.0 已收口**：内核搬进 `sdk-native`（AAR，包 `plus.xiaoi.sdk.kernel`，
> 类 `XiaoiCore`，自带 3 个 ABI 的 `libxiaoi_jni.so`）。`app` 里已经没有任何
> `plus.xiaoi.module.hook.*` 引用——壳与宿主实现彻底分开；`app` 仍然依赖 `:hook`，
> 但那只是为了把这个 Xposed 模块的入口打进同一个 APK，代码里不 import 它。

---

## L0 契约层（SDK，可独立发布）

| 项 | 内容 |
|---|---|
| 职责 | 定义「什么是不变的」：端口、上限、错误码、配置结构、MCP 报文 |
| 关键类 | `Contract`（40+ 常量）· `ErrorCatalog`（8 个稳定错误码）· `Json` · `ConfigProvider` / `TargetConfig` / `ModelPreferences` · `McpClient` / `BridgeClient` / `HttpTransport` |
| 输入 → 输出 | 字符串 / Map → 字符串 / Map；**无 I/O、无 Android、无第三方依赖** |
| 状态 | ✅ 683 行，字节码 Java 8，桌面与 Android 通用 |
| 能单测吗 | ✅ 全部（`tests/run.sh` 用空 classpath 单编它，编译通过即证明零依赖） |
| 变化原因 | 协议版本升级、对外 API 调整 |

## L1 内核层（Rust，纯决策）

| 项 | 内容 |
|---|---|
| 职责 | 「什么版本对应什么混淆名」「该不该改写」「提示词怎么合并、占位符怎么渲染」 |
| 关键类 | `version.rs`（版本映射表 + 提示词出口表，当前 4 个小爱版本）· `policy.rs` · `prompt.rs`（merge + render）· `xiaoi-jni/lib.rs`（JNI 边界，符号前缀 `Java_plus_xiaoi_sdk_kernel_XiaoiCore_`）· 发布为 `sdk-native` AAR |
| 输入 → 输出 | 版本名 / 布尔 / 字符串 → 类名 / 布尔 / 改写值 / 新字符串 |
| 状态 | ✅ 986 行，40 项 cargo test |
| 能单测吗 | ✅ 纯函数，秒级验证 |
| 变化原因 | 小爱发版（**只有这一层该改**） |

> 为什么是 Rust：映射表和改写规则是踩坑踩出来的知识资产，用能秒级 `cargo test`
> 的语言承载，比每次装 APK 上真机试可靠得多。

## L2 翻译层（宿主 API ←→ 我们的语义）★ 核心

这一层回答一个问题：**小爱那些混淆名、AIDL、私有文件，怎么变成「状态 / 配置 / 记忆 / 指令」这种稳定概念。**

| 子项 | 翻译什么 | 关键类 | 状态 |
|---|---|---|---|
| hook 安装 | 映射表 → 真实 `hook()` 调用 | `HookInstaller`（438 行） | ✅ 3 getter 原子安装 + 视觉/标识/提示词独立降级 |
| JNI 边界 | Java 调用 → Rust 决策 | `XiaoiCore`（`sdk-native`，344 行） | ✅ AAR 自带 .so、失败安全降级 |
| 数据整理 | 配置/日志/统计 → 工具 JSON | `HostTools`（222 行） | ✅ 含脱敏（host / 长度） |
| 配置写入 | 单文件 `config.json` | `ConfigStore`（SDK，原子写/备份/迁移）+ `ConfigFile`（宿主胶水）+ `ConfigPort`（可写性自检） | ✅ 直接落盘，写后热更新 |
| 记忆文件 | `files/memory/*.md` | `MemoryFiles`（110 行） | ✅ 原子写 |
| 服务注册 | 我们的端口 → 小爱 `mcp_servers.json` | `McpServerConfig`（147 行） | ✅ 只动自己那一条 |
| 通道开关 | `bridge` / `token` 存 App 侧 prefs | `ConfigChannel`（覆盖规则） | ✅ 通道的开关不放在通道后面（relay 已删） |
| 指令通道 | `CliCommandService` AIDL | — | ⏳ 未做（`submit` / `cli` / `nlp` / `todo`） |
| 设备动作 | facade / island / AppTool | — | ⏳ 未做（`notify` / `ask` / `action`） |

**设计要点：这一层刻意做薄。** 所有能脱离 Android 的判断都下沉了——
记忆的 Markdown 解析在 L3（`MemoryDoc`），配置合并规则在 L3（`InboundRegistration`），
档位与写闸门在 L4。翻译层只留「必须碰 Android 的那一下」。

## L3 传输层（纯 JVM）

| 项 | 内容 |
|---|---|
| 职责 | 收字节、验令牌、路由、分发 JSON-RPC、回字节 |
| 关键类 | `HttpServer`（监听/线程/超时）· `HttpIo`（HTTP 解析与回包）· `BridgeServer`（路由）· `McpBridge`（方法分发 + 工具注册表）· `ToolRegistry` / `McpTool` / `Host`（宿主接口）· `LogRing` + `BridgeLog` —— 前四者与注册表发布为 `sdk-server` |
| 输入 → 输出 | `String body + profile` → `String response`；HTTP 层：`Socket` → `Socket` |
| 状态 | ✅ 只绑 `127.0.0.1`，`Connection: close`，无 SSE/keep-alive |
| 能单测吗 | ✅ **含真实 socket**（`BridgeTest` 跑 `ServerSocket` + `HttpURLConnection`） |

## L4 治理层（纯 JVM）

| 项 | 内容 |
|---|---|
| 职责 | 谁能调什么、写操作怎么确认、写了留什么痕、数值上限 |
| 关键类 | `ToolProfile`（档位）· `WriteGate`（参数指纹 + 一次性令牌 + 60s TTL + 审计，随 `sdk-server` 发布）· `ConfigWrite`（可写键白名单与取值校验）· `StatsCounter` · `MemoryDoc` · `InboundRegistration` |
| 状态 | ✅ 只读档 5 工具 / 完整档 7 工具；写操作两步确认 |
| 能单测吗 | ✅ 全部（`BridgeTest` 113 + `MemoryDocTest` 32） |
| 已知缺口 | 幂等键未实现（当前无幂等动作）；记忆写无文件锁（last-write-wins） |

## L5 编排层

| 项 | 内容 |
|---|---|
| 职责 | libxposed 生命周期 → 装 hook / 起桥 / 注册；失败时怎么退 |
| 关键类 | `XiaoiHookModule`（入口）· `Bridge`（起停/注册/重试 5×2s） |
| 状态 | ✅ 只在小爱主进程起桥；令牌变了重启；桥与重定向解耦 |
| 能单测吗 | ❌ 需要真机（进程生命周期就是在测它） |

## L6 表现层

| 项 | 内容 |
|---|---|
| 职责 | 五页仪表盘：概览 / 配置 / 能力桥 / 日志 / 关于 |
| 关键类 | `MainActivity`（外壳 + NavigationBar）· `ui/OverviewScreen` `ui/ConfigScreen` `ui/BridgeScreen` `ui/LogsScreen` `ui/AboutScreen` · `ui/BridgeRepo`（唯一数据入口）· `ui/Common`（语义色积木）· `XiaoiTheme`（M3 Expressive）· `ModuleApplication` · `DebugConfigReceiver`（debug 构建，走同一写入入口） |
| 状态 | ✅ 五页，Material 3 Expressive + 动态取色 + 边缘到边；数据全部来自能力桥（SDK 客户端） |
| 约束 | Compose 必须是 Kotlin；平台/hook 层禁 Compose |

## L7 验证层

| 形式 | 覆盖 |
|---|---|
| `cargo test`（40） | 映射表、策略边界、提示词合并与占位符 |
| `bash tests/run.sh`（394） | 契约、配置解码、能力桥（含真实 socket）、配置文件与协商、记忆文档 |
| `docs/*-verification.md` | 真机证据：日志行、命令输出、md5 |
| 真机脚本 | `adb` + `adb forward` + ADBKeyboard 注入中文 |

---

## 能力矩阵：重构前 20 个工具现在到哪了

| 工具 | 依赖层 | 状态 |
|---|---|---|
| `xiaoai_status` | L2 数据整理 | ✅ |
| `xiaoai_config` | L2 数据整理 | ✅ |
| `xiaoai_logs` | L3 观测 | ✅ |
| `xiaoai_stats` | L4 计量 | ✅ |
| `xiaoai_prompt` | L2 数据整理 | ✅ 读 / ❌ 写（prefs 只读） |
| `xiaoai_memory` | L2 文件 + L4 写闸门 | ✅ 本地读写 / ❌ 官方记忆库 |
| `xiaoai_switch_model` | L2 配置写 → 文件 | ✅ 写后热更新，无需重启 |
| `xiaoai_island` | L2 设备动作翻译 | ⏳ 未做 |
| `xiaoai_nlp` | L2 指令翻译 | ⏳ 未做 |
| `xiaoai_submit` | L2 指令翻译（CLI） | ⏳ 未做 |
| `xiaoai_cli` | L2 指令翻译（CLI） | ⏳ 未做 |
| `xiaoai_todo_create` | L2 AppTool 翻译 | ⏳ 未做 |
| `xiaoai_apptools` / `xiaoai_apptool` | L2 AppTool 翻译 | ⏳ 未做 |
| 设备动作 6 个（capabilities/action/confirm/audit/notify/ask） | L2 动作翻译 + L4 幂等 | ⏳ 未做 |

**7 / 20 已通，12 个在翻译层待补（CLI 与动作通道）。**

---

## 一张图看一次请求

```
外部客户端 / 小爱
      │  HTTP + Bearer
      ▼
L3 BridgeServer ── 验令牌、限长、路由 ──┐
      │                                │
      ▼                                │
L4 ToolProfile（URL 决定档位）           │  只读档：5 个工具
      │                                │  完整档：+ 记忆
      ▼                                │
L3 McpBridge ── JSON-RPC 分发、参数校验 ─┘
      │
      ├── 只读工具 ──────────────────► L2 HostTools ─► 配置 / 日志 / 统计 / 提示词
      │
      └── 写工具 ─► L4 WriteGate ──┬──► L2 MemoryFiles ─► 小爱 files/memory/*.md
                     （令牌 + 审计）  │        （原子写）
                                      └──► L2 ConfigWrite ──► ConfigStore ──► 小爱 files/xiaoi-plus/config.json
```

---

## 改动时该看哪儿

| 你要改的 | 动的层 | 必须同步 |
|---|---|---|
| 新增一个小爱版本 | L1 `version.rs` | `cargo test`、`docs/ROADMAP.md` |
| 换一个工具的参数 | L3 `McpBridge` schema | `BridgeTest` 断言 |
| 新增一个工具 | L2（取数据）+ L3（声明）+ L4（若可写） | 三处一起，缺一处就是半成品 |
| 新增一个可写键 | L4 `ConfigWrite` 白名单 + `ConfigFile.apply` + `XiaoiConfig` 字段 | 三处一起，否则工具放行但落不下 |
| 小爱的 MCP 配置格式变了 | L3 `InboundRegistration` | 只动这一处，别碰 L2 |
| 协议版本升级 | L0 `Contract` | 测试里钉住的常量 |
| 界面改版 | L6 | 不碰 L2 以下 |

**反过来：如果一个改动需要同时改三层以上，先问是不是分层切错了。**

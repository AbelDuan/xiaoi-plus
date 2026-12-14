# sdk-xiaoi：把小爱能力做成可集成的 SDK

> 2026-12-12 设计 · 2026-12-14 更新 · **已实施**（P2–P5 落在 0.5.0，0.6.0 补用量账本）
>
> 一句话：**别人 `implementation` 一个库，就能在自己的 Xposed 模块里获得小爱能力**
> （切模型、视觉、标识、提示词、记忆、MCP）；配置由 SDK 自己管理；
> 多个模块同时集成时自动协商出一个「提供者」，其余退化为客户端。

## 1. 目标与非目标

**目标**

- 集成方只写一行 `XiaoiPlus.install(this)`，作用域勾选「超级小爱」即可用。
- 配置是**一个文件**（像 opencode 的 `opencode.json`），由 SDK 读写、原子落盘、可导出可备份。
- 崩溃只影响小爱进程；不影响集成方模块，也不影响系统其他服务。
- 本项目自己的 APK 退化为**客户端壳**：只做界面，能力全部来自 SDK。

**非目标**

- 不做「通用 Xposed 框架」：SDK 只服务小爱（`com.miui.voiceassist`）。
- 不替代 libxposed：模块入口仍是集成方自己的 `XposedModule` 子类。
- 不承诺跨小爱大版本：映射表升级需要升 SDK（见 §7）。

## 2. 模块划分

| 模块 | 产物 | 许可 | 内容 |
|---|---|---|---|
| `sdk-protocol` | jar | Apache-2.0 | 契约常量、`ToolCatalog`、`ErrorCatalog`、`Json`、`SdkInfo` |
| `sdk-client` | jar | Apache-2.0 | `McpClient` / `HostTools` / `ClientConfig`（**客户端壳唯一的依赖**） |
| `sdk-server` | jar | Apache-2.0 | MCP 服务端：`HttpServer`/`HttpIo`/`McpBridge`（工具注册表）/`ToolProfile`/`WriteGate`/`LogRing`/`StatsCounter` |
| `sdk-native` | aar | Apache-2.0 | `libxiaoi_jni.so`：版本表、改写决策、提示词合并、记忆文档解析 |
| `sdk-xiaoi` | aar | Apache-2.0 | 小爱 hook 实现、`XiaoiPlus` API、`ConfigStore`、安装协商 |
| `hook` / `app` | apk | GPL-3.0 | 本项目模块与设置页，作为 `sdk-xiaoi` 的**第一个宿主** |

依赖方向：`sdk-xiaoi → sdk-server → sdk-protocol`、`sdk-xiaoi → sdk-native`、
`app → sdk-client`（壳）、`hook → sdk-xiaoi`。

## 3. 配置文件（SDK 管理）

**位置**（按优先级取第一个可写）：

1. `<小爱 filesDir>/xiaoi-plus/config.json` —— hook（小爱 uid）可读写，这是主位置
2. 迁移期回退：旧 `XposedService` prefs（`xiaoi_model`），只读

我们的 App 是另一个 uid，读不到小爱的 filesDir → **App 一律通过 MCP 服务端（8771）读写**，
这正是「客户端只是壳」的落地方式。

**格式**（JSON，带 `version` 便于迁移）：

```jsonc
{
  "version": 1,
  "model": {
    "enabled": true,
    "baseUrl": "https://api.deepseek.com/v1",
    "apiKey": "sk-…",           // 0600 文件；导出时脱敏
    "model": "deepseek-chat",
    "marker": false,            // X-Model-Provider-Id 标识
    "vision": true,
    "forceUnsupported": false   // 未适配版本手动安装
  },
  "prompt": { "mode": "append", "text": "" },   // append | replace；占位符 {{date}} …
  "bridge": { "enabled": true, "token": "…" },
  "updatedAt": 1765500000000
}
```

**写入规则**

- 原子写：`config.json.tmp-xiaoi` → `fsync` → `rename`；任何一步失败保留旧文件。
- 备份：每次成功写入前把旧文件复制为 `config.json.bak`（保留最近 1 份）——顺手给「撤销」留口子。
- 权限：`0600`；目录 `0700`。
- 热更新：写完即生效（`HookInstaller.setConfig`），不需要重启小爱。
- 多进程：小爱有多个进程（主进程 / `:voice_trigger` 等）都会加载模块；**只有主进程负责启动 MCP 服务与写文件**，
  其余进程只读 + 跟随（文件变更用 mtime 轮询，1s 一次，成本可忽略）。

**`bridge` 段的例外（0.3.1 起的小爱宿主）**

`schema` 里保留了 `bridge` 段（第三方宿主可以照用），但小爱宿主**不把它当真相**：

- MCP 是设置页唯一的写入通道；把「MCP 开不开」放进只能经 MCP 写的文件里，第一次关掉就锁死自己；
- 所以 `bridge` / `token` 存在 App 侧 `SharedPreferences`（hook 侧 `RemotePreferences` 只读读取），
  读配置时由 `ConfigChannel.overlay()` 覆盖文件值；
- `ConfigWrite` 直接拒收这两个键——从通道里改通道自身，一律不允许。

## 4. 重复安装：自动协商

LSPosed 会让每个模块各自加载进小爱进程，各装一份 hook 就是双拦截。协商规则：

```
install(module):
  1) 若 127.0.0.1:8771 可连通 → 角色=CLIENT（不装 hook，API 走 HTTP）
  2) 否则尝试 System.setProperty("xiaoiplus.owner", 自己包名)
       - 成功 → 角色=PROVIDER：装 hook（原子）+ 启动 MCP 服务（仅主进程）
       - 失败 → 角色=CLIENT
  3) 非主进程一律 CLIENT（避免多进程各起一个 MCP）
```

- `System.setProperty` 是**进程级**状态，跨 classloader 可见，正好用来做「进程内单例」。
- 提供者退出（进程死）后属性随进程消失，下次自然重新协商。
- `XiaoiPlus.role()` 可查询；CLIENT 模式下所有写 API 通过 8771 的 `full` 档执行，语义一致。

## 5. 对外 API

```java
XiaoiPlus.install(XposedModule module)         // 装 hook / 协商角色；不抛异常
XiaoiPlus.role()            // PROVIDER | CLIENT | UNSUPPORTED | DISABLED | FAILED
XiaoiPlus.supportedVersions()                 // "8.2.65,8.2.70,8.2.81,8.2.90"
XiaoiPlus.versionName()                       // 当前小爱版本

XiaoiPlus.config()                            // 只读快照（密钥脱敏）
XiaoiPlus.switchModel(model, baseUrl, apiKey) // 写配置 + 热更新
XiaoiPlus.setEnabled(bool) / setMarker(bool) / setVision(bool)
XiaoiPlus.setPrompt(text, mode)
XiaoiPlus.memory(file) / memorySection(file, section) / memoryAppend(...) / memoryReplace(...)
XiaoiPlus.bridge(token)                       // 在 PROVIDER 模式下手动启动 MCP 服务
XiaoiPlus.observe(listener)                   // 配置变化回调
```

规则：**全部返回 `Result`/不可变快照，不抛异常**；`UNSUPPORTED`（版本不在表里且未开手动安装）
一律 no-op 并记日志——安全停摆优于乱 hook。

## 6. Rust / Java 分工

| 能力 | 语言 | 理由 |
|---|---|---|
| 版本映射表、改写决策、提示词合并/渲染 | **Rust**（已在内核） | 纯逻辑、`cargo test`、跨版本频繁追加 |
| 记忆文档解析（小节切分 / 追加 / 替换） | **Rust**（从 Java `MemoryDoc` 迁） | 纯字符串处理，32 条既有断言可移植 |
| 配置解码与校验（schema / 迁移） | **Rust** | 纯逻辑，一处实现两端共用 |
| 工具参数校验、档位/预算判断 | **Rust** | 纯函数 |
| HTTP 监听、线程、文件 IO、原子 rename | **Java** | 需要 Android/JDK API；也想保住崩溃可诊断（Java 栈） |
| JSON 语法解析 | **Java**（现有 `Json`） | 见下方取舍 |
| hook 安装、`Class.forName`、槽位反射 | **Java** | libxposed 只认 Java |
| Compose 界面 | **Kotlin** | — |

**已知取舍（要你确认）**：JSON 解析留在 Java。搬到 Rust 需要 `serde_json`（约 +300 KB/ABI）
或重写解析器，而它只在启动/写入时跑，不是热路径；Rust 侧负责「语义」，Java 负责「字节与语法」。
如果你希望连 JSON 也归 Rust，我可以在 `sdk-native` 里加一个最小解析器（约 400 行，无依赖）。

`libxiaoi_jni.so` 现状 **0.27 MB/ABI**（4 个 ABI → 约 1 MB 打底）。集成方会一起带上，
这是「能用 Rust 就用 Rust」的直接代价，写进 README 让集成方知情。

## 7. 兼容与版本绑定

- **小爱升级 → 必须升 SDK**：映射表在 `sdk-native` 里，`install()` 会校验版本，
  不支持则 `UNSUPPORTED` + no-op。
- SDK 版本 ↔ 支持的小爱版本对照表写进 README 与 `SdkInfo`。
- 配置文件 `version` 字段只增不改语义；新字段必须有默认值（旧文件可直接读）。

## 8. 实施步骤

> 进度：**P1 已完成**（`sdk-xiaoi` 模块：`XiaoiConfig` / `ConfigStore` / `Owner` / `Negotiation`，45 条纯 JVM 断言）。
> **P2 第一步已完成**（`feat/sdk-xiaoi`）：配置读写已切到 `config.json`，8772 relay 三个类
> （`PrefsRelay` / `RelayServer` / `ConfigRelay`）已删除；`ConfigWrite` 白名单按信任级别分档。
> 一个关键结论：**通道自己的开关不能放在通道后面**——`bridge` / `token` 留在 App 侧 prefs，
> 由 `ConfigChannel.overlay` 在读的时候覆盖文件值，从 MCP 里写这两个键一律拒绝。
> **P2 / P3 / P4 / P5 已完成**（0.5.0）：
> - P4（0.4.0）：内核抽成 `sdk-native`（AAR，`plus.xiaoi.sdk.kernel.XiaoiCore`），
>   JNI 符号前缀随之改为 `Java_plus_xiaoi_sdk_kernel_XiaoiCore_`；`app` 里不再有任何 `hook` 层引用。
> - P3（0.5.0）：协议层抽成 `sdk-server`，`McpBridge` 改工具注册表（宿主登记 `McpTool`），
>   小爱的七个工具搬到 `XiaoiToolSet`，150 条协议断言原样通过——行为没变，只是搬了家。
> - P2（0.5.0）：`XiaoiPlus` 收口协商输入并接进 `onPackageReady`。关键修正：**hook 是每进程判断，
>   MCP 才是全局一个**——旧规则「8771 可连 → CLIENT」会让非主进程不装 hook，已删。
> - P5（0.5.0）：`docs/sdk-integration.md` + `examples/sdk-demo`（可运行、进 CI）。
>
> 剩下的只有「第二家宿主」的验证：协商在多模块并存时才真正被检验，本项目只有一个模块。

| 阶段 | 内容 | 交付物 |
|---|---|---|
| **P1** | `ConfigStore`：JSON 配置文件（原子写 / 0600 / `.bak` / 从旧 prefs 迁移 / 热更新），替换 relay 写路径 | `sdk-xiaoi` 雏形 + 单元测试 |
| P2 | 安装协商：`System.setProperty` + 端口探测 + 主进程判定 | `XiaoiPlus`（✅ 0.5.0） |
| P3 | 抽出 `sdk-server` + `McpBridge` 改工具注册表 | ✅ 0.5.0（150 条协议断言原样通过） |
| P4 | 抽出 `sdk-native` / `sdk-xiaoi`，`hook` 变薄，`app` 只留 UI | 模块重排（`sdk-native` ✅ 0.4.0） |
| P5 | 示例模块 + 文档 + 版本对照表 | ✅ `docs/sdk-integration.md` + `examples/sdk-demo` |

## 9. 风险

1. **配置文件里存 API Key**：目录权限 0700/0600；导出默认脱敏；日志永不打印。
2. **hook 崩在小爱进程**：SDK 内部全部 try/catch + 失败回滚；`onPackageLoaded` 里不做事（只登记）。
3. **多模块协商失败**（例如两个都抢不到锁）：退化为 CLIENT；连不上 MCP 就只读、不写。
4. **SDK 体积**：`.so` 约 1 MB（4 ABI）；如果集成方只要客户端，可以只依赖 `sdk-client`。
5. **API 兼容**：0.x 期间每次 minor 都可能改 API；1.0 才冻结。

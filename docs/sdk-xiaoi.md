# sdk-xiaoi：把配置与「谁来做主」做成可集成的 SDK 层

> 2026-12-12 设计 · 2026-12-14 更新 · **已实施**（P2–P5 落在 0.5.0，0.6.0 补用量账本）。
>
> 一句话：**别人 `implementation` 一个库，就能在自己的 Xposed 模块里复用「小爱能力」的
> 存储与协商**——配置是单文件、由 SDK 读写、原子落盘；多个模块同时集成时自动协商出一个
> 「提供者」，其余退化为客户端。

## 1. 目标与非目标

**目标**

- 集成方写一个 `XposedModule` 子类，用 `Owner` / `Negotiation` / `ConfigStore` 把决策拼起来即可用
  （**没有一键门面**，见 §5）；作用域勾选「超级小爱」。
- 配置是**一个文件**（像 opencode 的 `opencode.json`），由 SDK 读写、原子落盘、可导出可备份。
- 崩溃只影响小爱进程；不影响集成方模块，也不影响系统其他服务。
- 本项目自己的 APK 退化为**客户端壳**：只做界面，能力全部来自 SDK / MCP。

**非目标**

- 不做「通用 Xposed 框架」：SDK 只服务小爱（`com.miui.voiceassist`）。
- 不替代 libxposed：模块入口仍是集成方自己的 `XposedModule` 子类。
- 不承诺跨小爱大版本：映射表升级需要升 SDK（见 §7）。

## 2. 模块划分

| 模块 | 产物 | 许可 | 内容 |
|---|---|---|---|
| `sdk-protocol` | jar | Apache-2.0 | 契约常量、`ToolCatalog`、`ErrorCatalog`、`Json`、`SdkInfo`、`UsageRecord` |
| `sdk-client` | jar | Apache-2.0 | `McpClient` / `BridgeClient` / `HostTools` / `ClientConfig`（**客户端壳唯一的依赖**） |
| `sdk-server` | jar | Apache-2.0 | MCP 服务端：`HttpServer` / `HttpIo` / `McpBridge`（工具注册表）/ `ToolProfile` / `WriteGate` / `LogRing` / `StatsCounter` |
| `sdk-xiaoi` | jar（纯 JVM） | Apache-2.0 | `XiaoiConfig` / `ConfigStore` / `Owner` / `Negotiation` / `UsageLedger` / `UsageProbe` |
| `sdk-native` | aar | Apache-2.0 | `XiaoiCore` + `libxiaoi_jni.so`：版本表、改写决策、提示词合并 |
| `hook` / `app` | apk | GPL-3.0 | 本项目模块与设置页，作为这一层的**第一个宿主** |

> 注意：**hook 实现（`XposedModule` / `intercept` / 反射槽位）不在 `sdk-xiaoi` 里**，
> 它依赖 libxposed，只能留在 GPL 的 `:hook`。`sdk-xiaoi` 只放「纯 JVM 的配置与协商」，
> 这样它才能 Apache-2.0 发布、才能在桌面上跑单测。

依赖方向：`sdk-client → sdk-protocol`、`sdk-server → sdk-protocol`、
`sdk-xiaoi → sdk-protocol (+ sdk-client)`、`hook → 全部 SDK 模块`、`app → sdk-client`（壳）。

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
- 备份：每次成功写入前把旧文件复制为 `config.json.bak`（保留最近 1 份），顺手给「撤销」留口子。
- 权限：`0600`；目录 `0700`。
- 热更新：写完即生效（推给 `HookInstaller`），不需要重启小爱——**但只对「关」方向可靠**，
  见 [v1.0.md](v1.0.md) §4.3。
- 多进程：小爱有多个进程（主进程 / `:core` / `:voice_trigger`）都会加载模块；
  **只有主进程负责启动 MCP 服务与写文件**，其余进程只读 + 跟随。

**`bridge` 段的例外（小爱宿主）**

schema 里保留了 `bridge` 段（第三方宿主可以照用），但小爱宿主**不把它当真相**：

- MCP 是设置页唯一的写入通道；把「MCP 开不开」放进只能经 MCP 写的文件里，第一次关掉就锁死自己；
- 所以 `bridge` / `token` 存在 App 侧 `SharedPreferences`（hook 侧 `RemotePreferences` 只读读取），
  读配置时由 `ConfigChannel.overlay()` 覆盖文件值；
- `ConfigWrite` 直接拒收这两个键——从通道里改通道自身，一律不允许。

## 4. 重复安装：自动协商

LSPosed 会让每个模块各自加载进小爱进程，各装一份 hook 就是双拦截。协商规则（0.5.0 起）：

```
XiaoiPlus.negotiate(module, cfg, supported):        // hook 内部决策点（包内可见）
  1) 取输入：Bridge.isMainProcess()、portTaken(8771)
     bridge = startsBridge(bridgeConfigured, main, portTaken)
  2) role = decide(supported, cfg.enabled, true)      // 先看「本来该不该装」
     if (role == PROVIDER)                            // 只有会装的进程才去抢 owner
         role = decide(supported, cfg.enabled, Owner.claim(Contract.MODULE_PACKAGE))
  3) 返回 { role, installsHook(role), bridge, reason }  // reason 进日志，真机排查靠它
```

- **旧规则里的「8771 可连 → CLIENT」已删除**：hook 是每进程的判断，MCP 才是全局一个；
  真机上三个进程都装了 hook 才是正常状态。
- `System.setProperty` 是**进程级**状态，跨 classloader 可见，正好用来做「进程内单例」。
- 提供者退出（进程死）后属性随进程消失，下次自然重新协商。
- **顺序不能反**：先协商、后启动 MCP。反过来的话自己刚起的端口会被判成「已有人提供」，
  hook 永远装不上（本项目真机踩过）。
- 角色是 `Negotiation.Role` 的纯逻辑结果，集成方自己取来记日志；
  CLIENT 模式下所有写操作应通过 8771 的 `full` 档执行，语义与 PROVIDER 一致。

## 5. 对外 API：没有总门面，只有三个类

**当前没有 `XiaoiPlus.install(module)` 这种一键门面**（早期设计稿里有，实现时没收口）。
集成方自己写 `XposedModule` 子类，用 `sdk-xiaoi` 的三样东西把决策拼起来：

| 类型 | 公开 API | 作用 |
|---|---|---|
| `Owner` | `claim(pkg)` / `current()` / `PROPERTY` | 用 `System.setProperty("xiaoiplus.owner", …)` 抢进程内唯一位置 |
| `Negotiation` | `decide(supported, enabled, ownerClaimed)` / `installsHook(role)` / `startsBridge(bridgeConfigured, main, portTaken)` | 纯逻辑规则，可在桌面单测 |
| `Role`（枚举） | `PROVIDER` / `CLIENT` / `UNSUPPORTED` / `DISABLED` | 角色 |
| `ConfigStore` / `XiaoiConfig` | 读 / 写 / 迁移 / 热更新钩子 | 单文件配置 |
| `UsageLedger` / `UsageProbe` | 记账与拉上游账本 | 用量 |

hook 里那个 `XiaoiPlus`（`plus.xiaoi.module.hook`）只是**包内决策点**：
`static Result negotiate(module, cfg, supported)` 与 `static boolean portTaken(port)`，
不对 SDK 使用者暴露，也不该被当成 API——它属于 GPL 的宿主实现。

规则：`UNSUPPORTED`（版本不在表里且未开手动安装）/ `DISABLED`（用户关了）一律 no-op 并记日志
——安全停摆优于乱 hook。

## 6. Rust / Java 分工

| 能力 | 语言 | 理由 |
|---|---|---|
| 版本映射表、改写决策、提示词合并 / 渲染 | **Rust**（`rust/xiaoi-core`） | 纯逻辑、`cargo test`、跨版本频繁追加 |
| 配置解码与校验（schema / 迁移） | **Rust 优先**，当前在 Java | 纯逻辑；现有 Java 实现已由 `ConfigStoreTest` 57 条钉住，迁移要等有明确收益 |
| 记忆文档解析（小节切分 / 追加 / 替换） | Java（`MemoryDoc`） | 纯字符串处理；32 条断言已覆盖，Rust 化列入候选 |
| 工具参数校验、档位 / 预算判断 | Java（`ToolCatalog` + 工具实现） | 与 schema 定义同处，改一处即生效 |
| HTTP 监听、线程、文件 IO、原子 rename | **Java** | 需要 Android / JDK API，且崩溃栈可读 |
| JSON 语法解析 | **Java**（`plus.xiaoi.module.Json`） | 零依赖；只在启动 / 写入时跑，不是热路径 |
| hook 安装、`Class.forName`、槽位反射 | **Java** | libxposed 只认 Java |
| Compose 界面 | **Kotlin** | — |

Rust 侧负责「语义」，Java 负责「字节与语法」。`libxiaoi_jni.so` 约 **0.27 MB/ABI**，
3 个 ABI 合计约 0.8 MB，集成方会一起带上——这是「纯逻辑用 Rust」的直接代价，写进
[sdk.md](sdk.md) 让集成方知情。

## 7. 兼容与版本绑定

- **小爱升级 → 必须升 SDK**：映射表在 `sdk-native` 里，`install()` 会校验版本，
  不支持则 `UNSUPPORTED` + no-op（可手动开「未适配版本手动安装」用最新映射兜底）。
- 版本适配按**类名指纹**判定，不靠版本号字符串：compileSdk 37 起
  `ApplicationInfo` 没有 `versionName`（见 [v0.5](v0.5-verification.md) §4.2）。
- 配置文件 `version` 字段只增不改语义；新字段必须有默认值（旧文件可直接读）。

## 8. 实施进度

| 阶段 | 内容 | 状态 |
|---|---|---|
| P1 | `ConfigStore`：JSON 配置文件（原子写 / 0600 / `.bak` / 从旧 prefs 迁移 / 热更新），替换 relay 写路径 | ✅ 0.3.1（8772 relay 三个类已删） |
| P2 | 安装协商：`System.setProperty` + `Owner.claim` + 主进程判定 | ✅ 0.5.0（规则修正见 §4） |
| P3 | 抽出 `sdk-server` + `McpBridge` 改工具注册表 | ✅ 0.5.0（150 条协议断言原样通过） |
| P4 | 内核抽成 `sdk-native`（AAR），`app` 只留 UI | ✅ 0.4.0 |
| P5 | 示例模块 + 文档 + 版本对照表 | ✅ 0.5.0（`docs/sdk-integration.md` + `examples/sdk-demo`） |
| P6 | 用量账本与账本探针 | ✅ 0.6.0（`UsageLedger` / `UsageProbe`；本地计数挂点见 [v1.0.md](v1.0.md)） |

剩下的只有「第二家宿主」的验证：协商在多模块并存时才真正被检验，本项目只有一个模块。

## 9. 风险

1. **配置文件里存 API Key**：目录权限 0700/0600；导出默认脱敏；日志永不打印。
2. **hook 崩在小爱进程**：SDK 内部全部 try/catch + 失败回滚；`onPackageLoaded` 里不做事（只登记）。
3. **多模块协商失败**（两个都抢不到锁）：退化为 CLIENT；连不上 MCP 就只读、不写。
4. **SDK 体积**：`.so` 约 0.8 MB（3 ABI）；只要客户端可只依赖 `sdk-client`。
5. **API 兼容**：0.x 期间每次 minor 都可能改 API；1.0 才冻结。

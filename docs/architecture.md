# 架构

> 改代码前先看这份。只写**现在的**分层与不变量；版本沿革见 git log 与 `docs/release-1.0.x.md`。

## 1. 三条不变量

1. **版本只有一个**：对外版本是 `sdkVersion`（`SdkInfo.VERSION`，当前 0.6.0）。协议层 + 内核 +
   宿主适配层一起发版；APK 的 `versionName` 是壳的版本，独立演进。
2. **配置只有一个真相**：`<小爱 filesDir>/xiaoi-plus/config.json`。hook 与小爱同 uid，直接读写。
   例外只有 `bridge` / `token` 两个键（存在 App 侧 prefs）——通道的开关不能放在通道后面。
3. **APP 是壳**：界面只做交互与展示，配置与工具调用全部经 `BridgeRepo` → `sdk-client`。
   app 里不拼 HTTP、不解析 JSON、不 import `plus.xiaoi.module.hook.*`。

## 2. 模块与依赖

```
                ┌──────────────┐
                │ sdk-protocol │  契约：TargetConfig / Json / Contract / UsageRecord
                └──┬────────┬──┘
        ┌──────────┘        └───────────┐
┌───────▼───────┐   ┌──────────────┐  ┌─▼─────────────┐
│  sdk-client   │   │  sdk-server  │  │  sdk-native   │  XiaoiCore（JNI）+ .so
│  MCP 客户端    │   │  MCP 服务端   │  │  （AAR）       │
└───────┬───────┘   └──────────────┘  └─┬─────────────┘
        │                               │
┌───────▼───────┐                       │
│  sdk-xiaoi    │  XiaoiConfig / ConfigStore / Owner / Negotiation
│               │  UsageLedger / UsageProbe
└───────┬───────┘                       │
        └───────────────┬───────────────┘
                ┌───────▼───────┐
                │     hook      │  libxposed 实现 + MCP + 用量采集
                └───────┬───────┘
                ┌───────▼───────┐
                │      app      │  设置界面（依赖 hook 只为打包入口）
                └───────────────┘
```

| 模块 | 语言 / 字节码 | 许可证 | 职责 | 禁止 |
|---|---|---|---|---|
| `sdk-protocol` | Java 8 | Apache-2.0 | 协议契约、`TargetConfig`、`ModelPreferences`、`Json`、`Contract`、`UsageRecord` | 任何第三方依赖、Android |
| `sdk-client` | Java 8 | Apache-2.0 | `McpClient` / `HttpTransport` / `BridgeClient` / `HostTools` | 第三方依赖 |
| `sdk-xiaoi` | Java 8 | Apache-2.0 | 单文件配置、安装协商、用量账本与账本探针 | Android / Xposed |
| `sdk-server` | Java 8 | Apache-2.0 | HTTP + JSON-RPC 分发、`ToolRegistry`、`WriteGate` | 认识任何小爱工具名 |
| `sdk-native` | AAR | Apache-2.0 | `XiaoiCore`（JNI）+ 3 个 ABI 的 `.so` | 业务逻辑 |
| `rust/xiaoi-core` | Rust | Apache-2.0 | 版本映射、改写决策、提示词合并与渲染 | I/O、Android |
| `rust/xiaoi-jni` | Rust cdylib | Apache-2.0 | JNI 导出符号 | 业务逻辑 |
| `hook` | Java 17 | GPL-3.0 | `XposedModule` 入口、`HookInstaller`、MCP 工具集、`UsageHook` | 依赖 app |
| `app` | Kotlin / Compose | GPL-3.0 | 三页一级 + 六个二级页 | 拼 HTTP、解析 JSON、import hook |

依赖方向（`build.gradle.kts` 实测）：

```
sdk-client  : api(sdk-protocol)
sdk-server  : api(sdk-protocol)
sdk-xiaoi   : api(sdk-protocol) + implementation(sdk-client)
hook        : api(sdk-protocol) + implementation(sdk-client, sdk-native, sdk-server, sdk-xiaoi)
app         : implementation(sdk-protocol, sdk-client, sdk-native, hook) + Compose
```

> `app` 依赖 `hook` **只为打包**：Xposed 入口必须是 APK 里的类
> （`META-INF/xposed/java_init.list`），代码里不 import 它。

## 3. 运行时视图

```
小爱（com.miui.voiceassist，3 个进程各装一次 hook）
├─ onModuleLoaded  → 从模块 APK 里提 .so 再按绝对路径加载
├─ onPackageReady  → 读 config.json → 协商 → 启动 MCP 服务 → 装 hook
│   ├─ HookInstaller  三个 getter + 视觉 + 标识 + 提示词出口（原子安装 / 独立降级）
│   ├─ UsageHook      读上游 usage（只读放行）
│   └─ Bridge         127.0.0.1:8771 的 MCP 服务端（仅主进程）
└─ 小爱自己的 LLM 客户端 → 被改写的 URL / KEY / MODEL

App（plus.xiaoi.module）
├─ Compose 三页 + 六个二级页
├─ BridgeRepo → sdk-client → HTTP(8771)
└─ 只存 bridge / token 两个 prefs 键

外部（桌面 curl、adb forward）
└─ 同一个 8771，同一套工具
```

## 4. 两条主数据流

### 4.1 一次对话

```
小爱构建请求 → sm.a#getBaseUrl / getApiKey / getModel
                │ 每次取值都读当前配置：HookInstaller.enabled() + valueFor(slot)
                ├─ enabled=false → null → 原样放行（官方模型）
                └─ enabled=true  → 我们的值 → 请求发到第三方
上送 → 响应 SSE 每行 → qm.i.n 解析成 JsonObject
                     ├─ qm.i.o  处理 choices
                     └─ qm.i.q  读 usage → UsageHook.capture → UsageStore.record
```

> 注意：`enabled` 只在**构建请求那一刻**读。本机实测「关」立即生效，「开」在同一进程内
> 没有观察到生效（重启小爱后生效）——细节见 `docs/v1.0.md`。

### 4.2 一次配置写

```
界面 / curl → 8771（小爱进程）→ ConfigWrite 校验（白名单 + 档位）
            → ConfigStore.write(config.json) → HookInstaller.setConfig()
            → 下一条请求用新值（不需要重启小爱）
```

白名单按信任级别分三档：`model` / `marker` / `prompt_*` 任何持令牌方；
`base_url` / `api_key` / `enabled` / `vision` / `force_unsupported` 只有本机完整档；
`bridge` / `token` 一律拒绝。

## 5. JNI 契约

Java 的 `native` 方法名必须与 Rust 导出符号逐字符一致：

```
plus.xiaoi.sdk.kernel.XiaoiCore.nativeVersion()
↔ Java_plus_xiaoi_sdk_kernel_XiaoiCore_nativeVersion
```

- 包名不能叫 `...sdk.native`（`native` 是关键字），实际是 `plus.xiaoi.sdk.kernel`
- 任何 native 调用失败都要**安全降级**（`XiaoiCore.available()==false` → 不装 hook），不能崩宿主
- 改 `.so` 相关配置后必须让 `:sdk-native:buildRust` 重跑，否则缓存会跳过

## 6. 能力矩阵

| 小爱版本 | 配置类 | 视觉 | 标识 | 提示词 | 用量采集 | 证据 |
|---|---|---|---|---|---|---|
| 8.2.65.4714 | `sm.a` | ✅ | ✅ | ✅ | 未单独验证 | v0.2–v0.4 |
| 8.2.70.8421 | `sm.a` | ✅ | ✅ | ✅ | 未单独验证 | v0.4 |
| 8.2.81.10409 | `sm.a` | ✅ | ✅ | ✅ | 未单独验证 | v0.4 |
| 8.2.90.11316 | `sm.a` | ✅ | ✅ | ✅ | ✅（`qm.i.q`） | v1.0.md |

「✅」= 真机看到日志或数据。用量采集是 1.0.6 才挂上的，老版本是否同构未验证。

## 7. 扩展点

| 要加什么 | 改哪里 | 别忘 |
|---|---|---|
| 新的小爱版本 | `rust/xiaoi-core/src/version.rs` 加 `Profile` | `cargo test`；`verified` 只写有证据的能力 |
| 新的 MCP 工具 | `hook/…/bridge/XiaoiToolSet.java` | 协议层不认工具名；写操作走 `WriteGate` |
| 新的配置键 | `sdk-xiaoi`（字段）+ `ConfigWrite`（白名单）+ `XiaoiConfig` | 敏感键要标档位 |
| 新的界面页 | `app/…/ui/`（一级改 `Dest`，二级改 `Detail`） | 只用官方组件；数据走 MCP |
| 新的协议能力 | `sdk-protocol` 的 `Contract` | SDK 保持 Java 8 + 零依赖 |

## 8. 分层禁区

- `sdk-*` 不得出现 `android.` / `io.github.libxposed`
- `sdk-protocol` 不得出现任何第三方 import
- `hook` 之外不得 import `plus.xiaoi.module.hook.*`
- hook 层禁 Compose / Material / `ui`
- 后台任务走 `AppExecutors`（app），禁止裸 `new Thread`
- 资源走 `R.*`，禁止 `getIdentifier`

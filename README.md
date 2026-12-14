# 小爱plus

> 给小爱换个模型 —— 用 **libxposed modern API (102)** 重写的版本。
> 旧版（legacy API）见 [xiaoi-plus](https://github.com/xuanyuanluoxue/xiaoi-plus)。
>
> 产品名是 **小爱plus**；仓库目录沿用 `xiaoi-sdk`（历史原因），
> `sdk-protocol` / `sdk-client` 只是其中两个模块，不是产品名。

**当前状态：APK 1.0** —— 模型重定向 + 图片理解 + 请求头标识 + 提示词注入（含占位符）
\+ 能力桥（8771 只读 MCP，7 个工具）+ 单文件配置（`config.json`）+ 五页 Material 3 界面。
小爱真机验证包括：hook 实际改写、提示词注入命中、小爱主动调用我们的工具、
热切换模型无需重启；已适配到 8.2.90.11316，并支持「未适配版本手动安装」。
证据见 `docs/v0.1`–`v0.4-verification.md` 与 `docs/release-1.0.1.md`。

---

## 这个项目是什么

**小爱plus** 是一个 LSPosed / Vector 模块，把小米「超级小爱」的主对话请求指到
你自己的 OpenAI 兼容端点（BYOK），并把模块自身状态通过能力桥暴露出来。
**SDK 就是引擎**：协议层 + Rust 内核 + 宿主适配层一起发一个版本号（`SdkInfo.VERSION`），
APK 只是壳、只与 SDK 交互，版本号与 SDK 独立演进：

代码分两层：

| 层 | 许可证 | 说明 |
|---|---|---|
| `rust/xiaoi-core` `rust/xiaoi-jni` | **Apache-2.0** | 版本映射与决策，纯逻辑，无 Android 依赖 |
| `:sdk-protocol` `:sdk-client` `:sdk-xiaoi` `:sdk-server` `:sdk-native` | **Apache-2.0** | 引擎：协议 + 客户端 + 宿主适配 + MCP 服务端 + Rust 内核（AAR 自带 .so），可按坐标独立发布 |
| `:hook` `:app` | **GPL-3.0** | Xposed 实现与设置界面 |

---

## 为什么用 modern API

| 项 | legacy (`de.robv.android.xposed`) | modern (`io.github.libxposed.api`) |
|---|---|---|
| hook 写法 | `new XC_MethodHook() { afterHookedMethod }` | `hook(m).intercept(chain -> v)` |
| 异常处理 | 每个 hook 手写 try/catch | `setExceptionMode(PROTECTIVE)` |
| 配置共享 | `XSharedPreferences`（绑包名） | `RemotePreferences`（有变更监听） |
| 热重载 | ❌ | ✅ API 102 |
| 资源 hook | ✅ | ❌ 已移除 |

**注意 API 102 的破坏性变更**：声明 `targetApiVersion=102` 后，
模块**不能再调用** `de.robv.android.xposed.*`。这是迁移必须一次到位的原因。

---

## 模块结构

```
sdk-protocol        Java 8    协议契约、ConfigProvider、TargetConfig、JSON
sdk-client          Java 8    MCP 客户端，零第三方依赖
rust/xiaoi-core     Rust      版本映射表 + 改写决策 + 提示词合并（纯逻辑，进 .so）
rust/xiaoi-jni      Rust      JNI 桥 → libxiaoi_jni.so
hook                Java 17   libxposed 实现 + 能力桥（8771）；内核调用走 sdk-native
app                 Kotlin    设置页（Material 3 Expressive）
tests               纯 JVM    Java 侧断言
```

**核心逻辑在 Rust**：版本映射与改写决策用 `cargo test` 秒级验证，通过 JNI
暴露给 Java。Java 只做框架强制要求的部分（`XposedModule` 子类、`hook().intercept()`）。

### 协议与客户端组件（sdk-protocol / sdk-client）可以独立发布

`sdk-protocol` / `sdk-client` 是跨项目通用的 MCP 管道，虽然源码在本仓库，
但仍是独立模块——第三方只需按坐标引用，不必拉整个模块：

```kotlin
implementation("plus.xiaoi:xiaoi-sdk-client:$sdkVersion")   // 含 protocol
```

发布：`./gradlew :sdk-protocol:publish :sdk-client:publish`（→ `build/repo`）
或 `publishToMavenLocal`。详见 [docs/sdk.md](docs/sdk.md)。

**为什么这么拆**：protocol/client 是跨项目通用的 MCP 管道，版本稳定；
版本映射表是小爱专有知识、每个版本都变，必须跟 hook 一起走。

---

## 关键设计：版本映射表

小爱每个版本都重新混淆，同一个类在不同版本里名字不同。
以前这些名字散落在 hook 代码里，新增版本要改十几处：

```java
Class.forName("sm.a")    // 配置
Class.forName("qm.i")    // 请求
```

现在集中在 `rust/xiaoi-core/src/version.rs`：

```rust
Profile::new("8.2.81.10409", "模型重定向 / 视觉开关 / 请求头标识 / 系统提示词", [
    "sm.a",     // Config
    "sm.f",     // Vision
    "qm.i",     // RequestBuilder
    ...
])
```

**新增一个小爱版本 = 加一条 `Profile`**，不改 Java 代码。

已适配：`8.2.65.4714`、`8.2.70.8421`、`8.2.81.10409`

---

## v0.2 能力

| 能力 | 配置项 | 实现方式 | 失败时 |
|---|---|---|---|
| 模型重定向 | 端点 / API Key / 模型 | hook 配置对象三个 getter（原子安装） | 不安装任何 hook |
| 图片理解 | 跟随总开关 | hook `getSupportsVision()` 返回 `true` | 只关闭该能力 |
| 请求头标识 | `marker` | `getModelProviderId()` → `X-Model-Provider-Id: xiaoi-plus` | 只关闭该能力 |
| 提示词注入 | `prompt_text` / `prompt_mode` | 版本表里的多个提示词出口 + `AgentDefinition.systemPrompt` 字段 | 只关闭该能力 |

提示词合并是**幂等**的：注入块带 `<!-- xiaoi-sdk:prompt v1 -->` 标记，
同一条提示词被多个出口依次处理也只出现一份。`prompt_mode=append`（默认）
追加到原生提示词末尾，`replace` 整段覆盖；未知值一律回落 `append`。

提示词还支持四个占位符：`{{date}}` `{{time}}` `{{model}}` `{{device}}`，
在**注入那一刻**渲染成实值（一次性扫描，未知占位符原样保留；模型名里恰好含
`{{date}}` 也不会被二次展开）。

---

## v0.3 能力桥（8771 MCP）

模块在小爱进程内开 `127.0.0.1:8771`，暴露工具并把自己注册进小爱的
「个人 MCP 服务」列表：

| 工具 | 档位 | 作用 |
|---|---|---|
| `xiaoai_status` | 只读 | 内核版本、hook 是否真正生效、配置可否写入、桥端口、已适配版本 |
| `xiaoai_config` | 只读 | 当前配置（端点只给 host，密钥只给长度） |
| `xiaoai_logs` | 只读 | 进程内环形日志（最多 300 条，可按 `seq` 增量拉） |
| `xiaoai_stats` | 只读 | 桥的工具调用统计（按天、按工具） |
| `xiaoai_prompt` | 只读 | 系统提示词：模式 / 正文 / 占位符 / 出口数 / 注入命中次数 |
| `xiaoai_usage` | 只读 | token 消耗：本地计数 / 中转站账本 / 官方差值估算（三份数分开） |
| `xiaoai_memory` | 完整 | 按 `##` 小节读写 `MEMORY.md` 与 `outline.md`（写需两步确认） |
| `xiaoai_switch_model` | 完整 | 写配置：模型 / 端点 / 密钥 / 开关 / 标识 / 提示词，**写文件后立即热更新，无需重启小爱** |

**档位**由 URL 的 `?profile=` 决定，默认只读；只有明确写 `full` 才给完整档。
小爱注册时用显式只读档——语音助手不该能改自己的配置。

五条设计约束：

- **默认最小权限**：URL 写错、参数漏传、别人抄错配置，失败方向都是「少给权限」
- **写操作两步确认**：令牌带参数指纹，参数一变作废；一次性、60 秒过期、全程审计
- **与重定向解耦**：`enabled=false` 时桥照样可用——诊断通道不能依赖被诊断的链路
- **只绑回环**：不为了「方便」开 `0.0.0.0`；跨设备用 `adb forward tcp:19001 tcp:8771`
- **自动注册**：写小爱 `files/mcp/mcp_servers.json`，只动自己那一条，坏 JSON 不动原文件

细节见 [docs/bridge.md](docs/bridge.md)，真机证据见
[docs/v0.3-verification.md](docs/v0.3-verification.md) 与
[docs/v0.4-verification.md](docs/v0.4-verification.md)。

---

## 界面（Material 3 Expressive）

三页，按「来这儿想干什么」分：

| 页面 | 回答什么 | 写操作 |
|---|---|---|
| 主页 | 状态（生效/未生效/已切回官方）、当前模型与端点、能力桥、一键切换、调用量、GitHub 帮助与贡献人员 | 只有「使用第三方模型」热切换开关 |
| 增强 | 换模型、改记忆、接 MCP；Skill / Agent 规划中 | 有（保存/替换前会确认） |
| 关于 | 版本（APK / SDK / Rust 内核 / 端口 / MCP 协议）、适配的小爱版本、导出、作者与许可 | 无 |

看和改分开：主页可以随便点开，不会改坏任何东西。界面和外部客户端用的是**同一套
HTTP 接口**，所以「界面正常」本身就是桥可用的一条证据；不可用就显示原因与跳转，
不显示假数据。细节见 [docs/ui.md](docs/ui.md)。

---

## 构建

```bash
# 完整构建（Rust 会由 Gradle 自动交叉编译，需要 NDK）
./gradlew :app:assembleDebug

# 只出 SDK（不需要 NDK）
./gradlew :sdk-protocol:jar :sdk-client:jar
```

产物：`app/build/outputs/apk/debug/app-debug.apk`

### 构建依赖

| 依赖 | 用途 | 缺失时 |
|---|---|---|
| JDK 21 | 构建（目标字节码 17） | 编不过 |

| Rust stable + Android targets | 编译内核 | `:sdk-native:buildRust` 报错 |
| Android NDK 27.2 | 交叉编译链接器 | 同上 |
| mingw-w64 | Windows 上的 Rust 链接器 | 编不过 |

Gradle 会自动定位 `~/.cargo/bin/cargo.exe` 与 NDK 路径；换机器时改
`hook/build.gradle.kts` 里的 `ndkDir`。详见
[docs/rust-integration.md](docs/rust-integration.md)。

### 测试

```bash
cargo test --manifest-path rust/Cargo.toml   # 40 项（Rust 内核）
bash tests/run.sh                            # 467 项（Java 侧，含协议层、工具注册表、用量账本、配置与协商）+ 可运行示例
```

`tests/run.sh` 直接按源码编译 `sdk-protocol` + `sdk-client` + 能力桥纯逻辑 + 测试，
零依赖、无需 Gradle。它会把 `hook/.../bridge/` 一起编进来，编译通过本身就是「这些类没有
android 引用」的证明。

---

## 安装与启用（重要）

已在 **Vector v2.2** 上真机验证，但**还需在管理器里手动启用**：

1. 安装 APK
2. 打开 **Vector 管理器** → 模块列表 → 找到「小爱plus」
3. **启用模块**（`modules.enabled` 默认是 0）
4. 在作用域里**勾选「超级小爱」**（`scope` 表默认无记录）
5. 强制停止小爱并重新打开

> `META-INF/xposed/module.prop` 里已声明 `staticScope=true`，
> 但仍需管理器授予模块权限——这是框架的安全设计，不能用脚本绕过。

用 logcat 查看：

```bash
adb -s <设备> logcat -d | grep "xiaoi+"
```

预期输出：

```
xiaoi+ : hook 已生效 3/3（配置类 sm.a，内核 0.2.0）+ 视觉=on 标识=on 提示词=5 处
xiaoi+ : 生效 BASE_URL = https://你的端点        ← 小爱真正发起对话时出现
xiaoi+ : 生效 API_KEY = 已设置(nn 字符)
xiaoi+ : 生效 MODEL = 你的模型名
xiaoi+ : 视觉开关已改写 getSupportsVision=true
xiaoi+ : 模型标识已改走请求头 X-Model-Provider-Id=xiaoi-plus
xiaoi+ : system 注入源 sm.a#getSystemPrompt：原始=29870 注入后=30120
```

**没有「生效」那三行，说明核心 hook 装上了但没被调用**——小爱只在构建模型请求时
读这些 getter，单纯启动 App 不会触发。附加能力的日志同样只在真实请求/构造时出现。

### 出问题了怎么办

设置页底部有「**立即停用并恢复官方模型**」，只关开关、保留已填内容。

如果连设置页都进不去：

```bash
adb shell "am broadcast -a plus.xiaoi.DEBUG_SET_CONFIG -p plus.xiaoi.module --ez enabled false"
```

该广播只在 debug 包存在（`app/src/debug/` 的 manifest overlay）。

---

## 安全设计

| 机制 | 作用 |
|---|---|
| 端点预检 | 保存前 `GET /models` 探测，连不上直接拒绝——避免填错端点让小爱全程无法对话 |
| 原子安装 | 三个 getter 必须全部装上才生效，否则回滚，避免请求一半走新端点 |
| 附加能力降级 | 视觉 / 标识 / 提示词任一失败只关闭该能力，不拖累已可用的重定向 |
| 幂等注入 | 提示词块带标记，多出口重复处理不会越加越长；空内容绝不覆盖原提示词 |
| 版本+APK 绑定 | 配置里记录目标 versionName 与 APK 路径；小爱升级后自动失效，不拿旧映射硬套 |
| 明文传输限制 | 端点必须是 HTTPS |
| 能力桥鉴权 | Bearer 令牌，空令牌拒绝启动；只绑 `127.0.0.1`，不暴露到局域网 |

---

## 尚未实现

- [ ] 真实端点端到端验证（v0.1 只验证了「会改写」；v0.2 附加能力的真实请求日志待补）
- [ ] 写操作类工具（需要先补确认令牌 / 幂等键 / 审计）
- [ ] SDK 发布到 Maven Central / GitHub Packages（当前只发本地 `build/repo`）
- [ ] LSPosed 官方版验证（当前只有 Vector v2.2）

完整规划与依赖关系见 **[docs/ROADMAP.md](docs/ROADMAP.md)**。

---

## 文档

| 文档 | 内容 |
|---|---|
| [docs/ROADMAP.md](docs/ROADMAP.md) | 路线图与已知风险 |
| [docs/sdk.md](docs/sdk.md) | SDK 使用手册：坐标、API、错误码 |
| [docs/rust-integration.md](docs/rust-integration.md) | Rust 内核集成与 JNI 踩坑 |
| [docs/architecture.md](docs/architecture.md) | 分层架构与能力矩阵：改代码前先看 |
| [docs/bridge.md](docs/bridge.md) | 能力桥（8771）：档位、工具、写闸门、注册机制 |
| [docs/v0.1-verification.md](docs/v0.1-verification.md) | v0.1 真机验收记录 |
| [docs/v0.2-verification.md](docs/v0.2-verification.md) | v0.2 能力、构建与验收记录 |

---

## 版本策略

当前 `versionName = 0.2.0-dev`。
`1.0.0` 已于 2026-12-11 发布（见 [docs/release-1.0.0.md](docs/release-1.0.0.md)），与旧仓库 `xiaoi-plus` 的 `0.x` 区分开。界面只显示「SDK 版本」（引擎版本）与「APK 版本」（壳的版本），
两者独立演进；Rust 内核随 SDK 发版，不单列自己的版本号。

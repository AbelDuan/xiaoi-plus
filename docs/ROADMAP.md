# 路线图

> 2026-12-11 更新 · 对应 `0.1.0-dev`

## 当前状态：v0.1 已可用

模型重定向在真机上跑通，链路是：

```
设置页写入 RemotePreferences
  → 小爱进程 onPackageReady
    → Rust 内核匹配版本（xiaoi-core）
      → 原子安装 3 个 getter hook
        → 每次取值问 Rust 要不要改写（OverridePolicy）
```

### 已验证

| 项 | 证据 |
|---|---|
| libxposed API 102 加载 | 三进程日志 `模块已加载 api=102` |
| Rust 内核加载与调用 | `内核=ok v0.1.0 已适配=8.2.65.4714,...` |
| 版本匹配 | `目标版本 8.2.81.10409，开始安装` |
| hook 安装 | `hook 已生效 3/3（配置类 sm.a，内核 0.1.0）` |
| 改写实际生效 | 填假端点后小爱完全无法对话；关闭后恢复 |
| 安全保护 | 端点预检拒绝不可达端点、一键停用可用 |
| SDK 可被引用 | 独立消费者项目从 `build/repo` 拉取并运行 |

### 未验证

| 项 | 缺什么 |
|---|---|
| `生效 BASE_URL` 三行日志 | 需要一个真实端点 + 一次真实对话 |
| 真实端点端到端 | 同上 |
| 8.2.81 其余槽位 | 只核对了 `Config`；其余沿用 8.2.70 的推断 |

---

## 一个必须说清的现状

Rust 版本表声明了 **8 个槽位**，但 hook 目前**只用了 1 个**：

| 槽位 | 用途 | v0.1 是否使用 |
|---|---|---|
| `Config` | baseUrl / apiKey / model | ✅ 已用 |
| `Vision` | 视觉能力开关 | ❌ 未用 |
| `SystemPrompt` | 系统提示词注入点 | ❌ 未用 |
| `RequestBuilder` | 请求构建器 | ❌ 未用 |
| `LlmClient` | LLM 客户端 | ❌ 未用 |
| `Facade` | 能力桥 | ❌ 未用 |
| `AgentDefinition` | Agent 定义 | ❌ 未用 |
| `CliService` | CLI 服务 | ❌ 未用 |

也就是说：**v0.1 只实现了「换端点/密钥/模型」，还没做「图片理解」和「提示词注入」**。
这两个是旧项目已有的能力，属于 v0.2 的核心内容。

---

## v0.2 计划：补齐能力

按价值排序，每项都能独立验收。

### 2.1 图片理解（`Vision`）

**为什么优先**：现在用第三方模型时，小爱会把截图/图片换成占位文本，
等于多模态能力被砍掉。旧项目通过 hook `getSupportsVision` 解决。

**做法**：
1. `HookInstaller` 增加第二个安装点，读 `SLOT_VISION`
2. Rust 侧 `policy::supports_vision(enabled)` 已实现，直接接上
3. 验收：发一张图给小爱，第三方模型能收到图片而不是占位符

**风险**：`sm.f` 在 8.2.81 未核对，需要先反编译确认方法名。

### 2.2 输出标记（`marker`）

**为什么**：区分「这条回复来自第三方模型」，便于排查与统计。

**做法**：请求头加 `X-Model-Provider-Id: xiaoi-plus`。
`OverridePolicy::provider_id()` 已在 Rust 里，缺的是找到设置请求头的位置。

### 2.3 系统提示词注入（`SystemPrompt`）

**为什么**：允许用户追加自己的提示词（如「回答要简洁」）。

**做法**：
1. Rust 侧新增 `prompt::merge(existing, addition, marker)` —— 幂等拼接
2. hook 挂 `SystemPrompt` 槽位的多个出口
3. 配置里加 `prompt_text` / `prompt_mode`

**风险**：出口有 4 处（`sm.a#getSystemPrompt`、facade、`rj.d0`、`AgentDefinition`），
旧项目验证过要全挂上才稳。8.2.81 需要重新核对。

### 2.4 补齐 8.2.81 映射

**做法**：反编译 8.2.81 的 32 个 dex，逐槽位核对，把 `verified` 从
「getter 已核对」升级成完整能力描述。

**工具**：`rust/` 里可以加一个 `dexscan` 小工具复用这次的扫描脚本
（当前脚本是临时的，在 `tmp/` 里）。

---

## v0.3 计划：能力桥（可选）

把 8771 的 MCP 端点恢复回来，让 `sdk-client` 有服务端可用。

| 子项 | 内容 |
|---|---|
| HTTP 服务端 | 复用旧项目的 `Http` 线协议层（纯 JVM，可搬） |
| 工具表 | `DeviceInfo` / `OpenApp` / `Alarm` / `Notification` / `Media` 五个设备动作 |
| 鉴权 | Bearer token + 局域网开关 |
| 设备级单例 | **固定 8771，抢不到就不监听**（已定的方向） |

这是 `sdk-client` 真正有价值的前提——现在它只能连一个不存在的服务端。

---

## 长期：SDK 发布与生态

| 项 | 状态 |
|---|---|
| 本地 Maven 发布 | ✅ `build/repo` |
| Maven Central / GitHub Packages | ❌ 需要签名密钥与 groupId 验证 |
| API 稳定性承诺 | `1.0.0` 起冻结 |
| 集成文档 | ✅ `docs/sdk.md` |

---

## 不打算做的

| 项 | 原因 |
|---|---|
| 资源 hook | libxposed API 102 已移除该能力 |
| 支持 legacy Xposed API | API 102 明确禁止同时使用 |
| 把 hook 做成纯 Rust | 框架强制要求 `XposedModule` 子类，不可行 |
| 检测/绕过小爱的完整性校验 | 超出「本机自用」范围 |

---

## 已知风险

### 小爱升级会打断一切

`sm.a` / `sm.f` 这类名字每个版本都变。8.2.81 → 8.3 时，v0.1 会：

1. 配置里记录的 `TARGET_VERSION` 不匹配 → 拒绝安装
2. 日志明确提示「请重开设置页确认版本后重新保存」
3. 用户重开设置页 → `isSupported` 为 false → 保存被拒绝并说明原因

**行为是安全的（不会乱 hook），但功能会停摆，直到补上新版本映射。**

### 只有一台测试设备

Vector v2.2 已验证；**LSPosed 官方版未验证**。虽然两者都实现 libxposed 102，
但实现细节可能有差异。

### API 102 的硬约束

```java
// Modules targeting 102 or higher
//   Libxposed modules can not call legacy de.robv.android.xposed APIs.
```

一旦声明 102，`XSharedPreferences` 不可用。当前用的 `RemotePreferences`
在 hook 侧是**只读**的——v0.1 不受影响（只读配置），但将来若要做
「远程改配置」就必须经 `XposedService` 回写。

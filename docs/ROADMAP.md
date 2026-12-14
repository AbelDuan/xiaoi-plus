# 路线图

> 2026-12-12 更新 · 对应 `1.0.1`（8.2.90 适配 + 未适配版本手动安装 + 数据导出）

## 当前状态：APK 1.0.1（三页界面 + 7 个工具 + 单文件配置 + 热切换 + 数据导出）

> **1.0.6 进行中（未发布）**：主页重做三板块、Rust 内核移到关于页、官方↔第三方模型热切换（不重启小爱）、
> 本地 token 采集（`UsageHook` 挂 `qm.i#access$handleUsage`）。**交接见根目录 `PLAN.md`**（未真机验证）。
>
> 0.3.1–0.5.0（`feat/sdk-xiaoi`）：配置写直落 `config.json`（relay 已删）、Rust 内核抽成 `sdk-native`、
> 协议层抽成 `sdk-server`（工具注册表）、安装协商接入 `XiaoiPlus`、补 `docs/sdk-integration.md` + 可运行示例；

v0.1 的模型重定向链路保持不变，v0.2 在同一条安装流程上追加三个能力：

```
设置页写入 RemotePreferences
  → 小爱进程 onPackageReady
    → Rust 内核匹配版本（xiaoi-core）
      → 原子安装 3 个配置 getter hook
        → 附加值：视觉开关 / 请求头标识 / 提示词出口
          → 每次取值问 Rust 要不要改写（policy / prompt）
```

### 已验证

| 项 | 证据 |
|---|---|
| libxposed API 102 加载 | v0.1 三进程日志 `模块已加载 api=102` |
| Rust 内核加载与调用 | v0.1 日志 `内核=ok ... 已适配=...` |
| 版本匹配与 hook 安装 | v0.1 日志 `目标版本 8.2.81.10409，开始安装` / `hook 已生效 3/3` |
| 模型改写实际生效 | v0.1 填假端点后小爱无法对话；关闭后恢复 |
| **8.2.81 全槽位核对** | 32 个 dex 方法表扫描：Config=`sm.a`（含 getBaseUrl / getApiKey / getModel / getModelProviderId / getSystemPrompt）、Vision=`sm.f#getSupportsVision`、RequestBuilder/LlmClient=`qm.i` / `qm.j`（buildOpenAIRequest / buildResponsesRequest / streamCompletion）、Facade / AgentDefinition / CliService 类名均在；提示词四个出口均在 |
| **v0.2 可构建** | `./gradlew :app:assembleDebug` → `BUILD SUCCESSFUL`，APK 内含新 `.so` 符号（`nativeSupportsVision` 等 6 个） |
| **Rust 单元测试** | `cargo test` → 39 项通过（xiaoi-core 35 + xiaoi-jni 4） |
| **Java 侧断言** | `bash tests/run.sh` → 317 项通过（Contract 33 + ConfigPort 41 + Bridge 148 + MemoryDoc 32 + SdkClient 63） |
| **SDK 可被引用** | 本仓库 `:sdk-protocol:publish` → `build/repo`，独立消费者项目解析通过 |
| **v0.2 真机安装** | 3 个小爱进程日志 `内核=ok v0.2.0`、`hook 已生效 3/3 + 视觉=on 标识=on 提示词=5 处` |
| **视觉 hook 实际触发** | `视觉开关已改写 getSupportsVision=true` |
| **请求头标识实际触发** | `模型标识已改走请求头 X-Model-Provider-Id=xiaoi-plus` |
| **提示词注入实际触发** | `AgentDefinition.systemPrompt：原始=0 注入后=65`、`sm.a#getSystemPrompt：原始=31311 注入后=31378` |
| **配置 getter 实际读取** | `生效 BASE_URL / API_KEY / MODEL` 三行同时出现 |
| **停用恢复** | 关闭后日志变为 `配置未启用或不完整，保持默认行为` |

### 待真机验证

| 项 | 缺什么 |
|---|---|
| 真实端点端到端 | 一个可用的 OpenAI 兼容端点 + 一次真实对话 |
| 图片真正送达 | 发图后第三方模型收到图片而非占位文本 |
| 请求头到达上游 | 抓包或上游日志看到 `X-Model-Provider-Id: xiaoi-plus` |

---

## v0.2 实现清单

### 2.1 图片理解（`Vision`）✅

- `HookInstaller` 按 `SLOT_VISION` 取类名，hook `getSupportsVision`
- 是否改写由 Rust `policy::supports_vision(enabled)` 决定
- 8.2.81 已核对 `sm.f#getSupportsVision`
- 失败只关闭视觉，不影响模型重定向

### 2.2 请求头标识（`marker`）✅

- hook `sm.a#getModelProviderId`，值改为 `xiaoi-plus`
- 小爱本来就把这个 getter 写进 `X-Model-Provider-Id` 请求头，非文本渠道
- 默认关闭，由配置里的 `marker` 开关控制

### 2.3 系统提示词注入（`SystemPrompt`）✅

- Rust 新增 `prompt::merge`：幂等追加 / 替换，带 `<!-- xiaoi-sdk:prompt v1 -->` 标记
- 出口列表进版本表（`Profile.prompt_exits`），8.2.81 四处：
  `sm.a#getSystemPrompt`、`AgentDefinition#getSystemPrompt`、
  `com.aios.osbot.facade.b$a#getResolvedSystemPrompt`、`rj.d0#getResolvedSystemPrompt`
- 额外 hook `AgentDefinition` 构造器，补写 `systemPrompt` 字段
- 配置项 `prompt_text` / `prompt_mode`（`append` 默认 / `replace`）

### 2.4 补齐 8.2.81 映射 ✅

- 8.2.81 `Profile.verified` 升级为「模型重定向 / 视觉开关 / 请求头标识 / 系统提示词（全槽位已核对）」
- 扫描脚本仍在 `tmp/`，未产品化

---

## v0.3 已实现：提示词占位符 + 能力桥

> 2026-12-11 完成并真机验证，证据见 [v0.3-verification.md](v0.3-verification.md)。

### 3.1 提示词占位符 ✅

`{{date}}` `{{time}}` `{{model}}` `{{device}}` 在注入那一刻渲染
（`rust/xiaoi-core/src/prompt.rs::render`，一次性扫描，未知占位符保留）。

| 项 | 证据 |
|---|---|
| Rust 单测 | `cargo test` → 39 项（含 render 7 项：四占位符 / 未知保留 / 单次扫描 / 空模板 / 多字节边界） |
| 真机渲染 | `提示词占位符已渲染（配置 51 字 → 注入 56 字）` |
| 真机注入 | `system 注入源 AgentDefinition.systemPrompt：原始=0 注入后=115` |

### 3.2 能力桥（8771 只读 MCP）✅

运行在**小爱主进程**内，只绑回环，Bearer 鉴权，四个只读工具，自动注册进小爱的
「个人 MCP 服务」。详见 [bridge.md](bridge.md)。

| 项 | 证据 |
|---|---|
| 监听 | `netstat` → `::ffff:127.0.0.1:8771 LISTEN`（进程 `com.miui.voiceassist`） |
| 与重定向解耦 | `enabled=false` 时 `/health` → `hooks=off`、`bridgeRunning=true` |
| 协议 | `initialize` → `2025-03-26`；`tools/list` → 4 个工具 |
| 鉴权 | 错令牌 → `401` |
| 小爱真的拉到工具 | `files/mcp/catalog/personal_catalog.json` 里 `xiaoi-plus` = 4 个工具，`fetched_at` 为重启后时间 |
| 注册写入 | `mcp_servers.json` 我们那条被就地更新，别人的 `root-mcp` 原样保留 |
| 传输层边界 | `BridgeTest`：401 / 404 / 405 / 202（通知）/ 200，全部覆盖 |
| **小爱在真实对话里调用** | 聊天框输入「调用 xiaoai_status 工具」→ 回答引用 `enabled=false` / 版本列表 / `note` 原文；统计 `xiaoai_status` +1；小爱日志 `tool=cli, command=xiaoi-plus__xiaoai_status, duration_ms=26` |

---

## v0.4 已实现：状态与配置层（部分）

> 2026-12-11 · 证据见 [v0.4-verification.md](v0.4-verification.md)

| 项 | 状态 | 证据 / 说明 |
|---|---|---|
| 配置写入探针 | ✅ | `/health` 有 `prefs=ro`；`xiaoai_status` 报 `UnsupportedOperationException: Read only implementation` |
| profile 隔离 | ✅ | 默认只读 5 个工具；`?profile=full` 才 6 个；小爱注册用 `?profile=readonly` |
| `xiaoai_prompt` | ✅ | 模式 / 正文 / 占位符 / 出口数 / 注入命中次数 |
| `xiaoai_memory` 读 | ✅ | 15 个小节、概览 + 单节读取 |
| `xiaoai_memory` 写 | ✅ | 两步确认 + 审计 + 幂等；真机写入后已按备份还原（md5 一致） |
| 写闸门 `WriteGate` | ✅ | 参数指纹 / 一次性 / 60s TTL / 审计 |
| `xiaoai_switch_model` | ✅ | 写 `config.json` + 热更新；真机日志 `生效 MODEL = model-B` |
| App 界面 | ✅ | 五页（概览/配置/能力桥/日志/关于），Material 3 Expressive，边缘到边 |

### v0.4 剩余（按依赖排序）

| 项 | 说明 |
|---|---|
| ~~写配置~~ | ✅ 已改为直写 `config.json`（0.3.1）；白名单按信任级别分档，`bridge`/`token` 一律拒绝 |
| 提示词写 | 已支持 `prompt_text` / `prompt_mode`，真机验证过注入命中 |
| App 界面（日志 / 诊断 / 令牌 / 记忆浏览） | 跟着已稳定的工具面做，先只读面板再写操作 |
| CLI 通道（`submit` / `cli` / `nlp` / `todo_create`） | 需同进程 bind `com.aios.osbot.external.CliCommandService`；这是「让小爱真的做事」的核心 |
| 设备动作面（notify / ask / action / confirm / audit） | 上线前必须先补幂等键 |
| 常驻能力桥 | 当前随小爱退出而消失 |
| 端口占用顺延的实测 | 只验证了 8771 直接可用 |
| `tool_prefix` 字段语义 | 写 `false` 时小爱仍加 `服务名__` 前缀，行为待确认 |

---

## 记忆：现状与缺口

已完成（真机证据见 [v0.4-verification.md](v0.4-verification.md)）：

- **读**：`xiaoai_memory` 概览（每个小节前 3 条）+ 单节全文（默认 50 条 / 上限 200 条）；
  界面上点小节 chips 直接载入。
- **写**：追加（同段文字已存在则不重复写）、整段替换（不可撤销）；界面有确认框 + 300 字等宽预览。
- **门禁**：写类工具只在 `?profile=full` 下暴露；两步确认（参数指纹 + 60s TTL + 审计）。
- **上限**：单次写 4KB · 文件 512KB · 小节名 64 字符。

缺口（按优先级）：

| 项 | 现状 | 建议 |
|---|---|---|
| 删除小节 | 无 | 加 `delete` 操作，走同样的两步确认 |
| 撤销 / 历史 | 无（替换即覆盖） | 写入前留 `.bak`（保留最近 N 份），界面提供「回滚上一次」 |
| 并发写 | 无锁，last-write-wins | 写前比对 mtime/哈希，冲突则拒绝并提示 |
| 写入 diff | 确认框只预览新内容 | 改成展示「旧 → 新」差异 |
| 跨小节搜索 | 无 | 搜索放 bridge 侧做，避免把整份记忆取回 App |
| 新建小节 | 只能手填小节名 | chips 行加「＋ 新建」 |
| 导入 / 恢复 | 无 | 配合「导出数据」做导入 |

---

## 长期：SDK 发布与生态

| 项 | 状态 |
|---|---|
| 本地 Maven 发布 | ✅ 本仓库 `build/repo` / `mavenLocal` |
| Maven Central / GitHub Packages | ❌ 需要签名密钥与 groupId 验证 |
| API 稳定性承诺 | `1.0.0` 起冻结 |
| 集成文档 | ✅ `docs/sdk.md` |
| `McpClient` 暴露 `?profile=full` | ✅ 0.3.0：`toolsCall` / `toolsList` / `call` 均可传档位 |
| `HostTools`（7 个工具的强类型封装） | ✅ 0.3.0：App 界面已改成调它，第三方同样可用（写类自动选 full 档 + 代做两步确认） |
| `ToolCatalog`（工具名/参数/档位唯一来源） | ✅ 0.3.0 |
| `Contract` 里未实现的常量 | ⚠️ 已在源码里标「预留」，工具实现后再逐个去掉标记 |
| `sdkVersion` | 0.3.0（纯新增，不破坏 0.2.0 调用方） |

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

`sm.a` / `sm.f` / `qm.i` 这类名字每个版本都变。升级后：

1. 配置里记录的 `TARGET_VERSION` 不匹配 → 拒绝安装
2. 日志提示「请重开设置页确认版本后重新保存」
3. 重开设置页 → `isSupported` 为 false → 保存被拒绝并说明原因

**行为是安全的（不会乱 hook），但功能会停摆，直到补上新版本映射。**

### 提示词出口依赖混淆名

`Profile.prompt_exits` 里有两处硬编码自 8.2.81 的混淆名
（`com.aios.osbot.facade.b$a`、`rj.d0`）。新版本必须重新核对，
否则只能命中 `sm.a#getSystemPrompt` 与 AgentDefinition 字段两条路径。

### 只有一台测试设备

Vector v2.2 已验证；**LSPosed 官方版未验证**。虽然两者都实现 libxposed 102，
但实现细节可能有差异。

### API 102 的硬约束

```java
// Modules targeting 102 or higher
//   Libxposed modules can not call legacy de.robv.android.xposed APIs.
```

一旦声明 102，`XSharedPreferences` 不可用。当前用的 `RemotePreferences`
在 hook 侧是**只读**的——v0.2 仍只读配置，将来若要做「远程改配置」必须经
`XposedService` 回写。

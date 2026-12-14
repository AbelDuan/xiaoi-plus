# 小爱plus 1.0.1

> **历史版本说明**：只记录该版本当时的内容，不代表当前实现。当前状态见 [v1.0.md](v1.0.md)。

> 2026-12-12 · versionCode 7 · `plus.xiaoi.module`
> 产物：`artifacts/xiaoi-plus-1.0.1.apk`（9.47 MB）

## 这个版本做了什么

1. **支持小爱 8.2.90.11316**（用户升级后继续 hook）
2. **未适配版本可手动安装**（默认关，需要显式打开）
3. **新增数据导出**：记忆 + 工具清单 + 能力信息 → 一份 Markdown
4. **配置服务没连上也能进界面**：首页显示「不可运行 + 原因」，不再整屏挡住
5. 加载动画换成 M3 的 `LoadingIndicator`（形状变形）

## 1. 小爱 8.2.90.11316

拆包（254 MB / 32 个 dex）逐槽位扫方法表，**混淆名与 8.2.81 完全一致**：

| 槽位 | 名字 | 核对 |
|---|---|---|
| Config | `sm.a` | getBaseUrl / getApiKey / getModel / getModelProviderId / getSystemPrompt ✓ |
| Vision | `sm.f` | getSupportsVision ✓ |
| RequestBuilder / LlmClient | `qm.i` / `qm.j` | buildOpenAIRequest / buildResponsesRequest / streamCompletion ✓ |
| Facade | `com.aios.osbot.facade.OsbotFacadeImpl` | 类在 ✓ |
| AgentDefinition | `com.aios.osbot.agent.unified.AgentDefinition` | 类在 ✓ |
| CliCommandService | `com.aios.osbot.external.CliCommandService` | 类在 ✓ |
| 提示词出口 | `sm.a#getSystemPrompt` / `rj.d0#getResolvedSystemPrompt` / `com.aios.osbot.facade.b$a#getResolvedSystemPrompt` | 都在 ✓ |

真机日志（Vector 2.2）：

```
模块已加载 api=102 framework=Vector 2.2 内核=ok v0.2.0
  已适配=8.2.65.4714,8.2.70.8421,8.2.81.10409,8.2.90.11316
目标版本 8.2.90.11316，开始安装
hook 已生效 3/3（配置类 sm.a，内核 0.2.0）+ 视觉=on 标识=on 提示词=5 处
提示词占位符已渲染（配置 28 字 → 注入 34 字）
system 注入源 AgentDefinition.systemPrompt：原始=0 注入后=93
已注册到小爱个人 MCP 服务 127.0.0.1:8771（306→174 字符）
```

## 2. 未适配版本手动安装

- 开关位置：「增强 → 第三方大模型 → 未适配版本手动安装」
- 打开后：版本不在表里时，用**最新一条已适配版本的映射**去尝试
- 安全性：名字对不上的槽位会各自失败并逐条记日志，**不会乱 hook**；核心三个 getter
  仍是原子安装（装不全就全卸）
- APK 路径与保存时不符也允许继续（同样只在手动模式下）

## 3. 数据导出

「关于 → 导出数据」，走系统「创建文档」选择器保存，不需要存储权限。

导出内容（Markdown）：

```
# 小爱plus 导出
## 1. 环境            应用/设备/Android/小爱版本与适配状态/内核/适配列表/MCP 协议
## 2. 能力状态        重定向/配置写入/端口/工具数 + 当前配置（密钥脱敏）+ 提示词状态
## 3. 工具清单        只读档 5 个、完整档额外 2 个，各带描述
## 4. 记忆（MEMORY.md） 按 ## 小节全文
## 5. 记忆摘要（outline.md） 按小节全文
```

真机验证：导出文件 `xiaoi-plus-export-20261212-144254.md`，19,474 字节，
落在 `/sdcard/Download/`，小节结构与工具清单齐全。

## 4. 配置服务没连上也能进

之前是整屏「等待 Vector / LSPosed 配置服务…」，作用域没勾时等于进不去、也看不到原因。
现在直接进主界面：

- 主页显示「配置服务未连接 · 模块不可运行」+ 原因（多半是没勾作用域，或刚装完没重启）
- 关于页照常能看版本与适配列表

## 5. 加载动画

`CircularProgressIndicator` → `LoadingIndicator`（M3 Expressive 的形状变形加载器）。

## 验证状态

| 项 | 状态 |
|---|---|
| 单元测试 | ✅ `cargo test` 40 项（新增 8.2.90 与 newest() 断言）、`tests/run.sh` 317 项 |
| 8.2.90 hook | ✅ 真机日志见上（3/3 + 视觉 + 提示词 5 处 + 占位符渲染 + 注入） |
| 导出功能 | ✅ 真机导出 19,474 字节 Markdown，小节与工具清单齐全 |
| release 包安装运行 | ✅ 1.0.1 已装机（`versionName=1.0.1`），界面与 MCP 均正常 |
| 未适配版本手动模式 | ⚠️ 代码路径已通（force 开关 + 兜底映射），但**没在真正未适配的版本上试过**——8.2.90 恰好与 8.2.81 同名，走的是正常适配路径 |
| 配置服务缺失时的降级入口 | ⚠️ 已实现（prefs 为 null → 主页原因卡），**未在真机复现**：重装后框架直接绑定了配置服务 |
| M3 加载动画 | ⚠️ 已替换并编译，加载态太快，未截到画面 |

## 校验

```
sha256  B939DADE24C9C1E01F694A8B3DD7E3D0C8B22A2A577FD98EE9E39A4EC05348DA
证书    CN=Xiaoi Plus（与 1.0.0 同一把钥匙，可直接覆盖安装）
方案    APK Signature Scheme v2
```

## 升级提示

1.0.0 → 1.0.1 签名相同，`install -r` 直接覆盖，**配置不会丢**；装完重启小爱生效。

# MCP 服务端（8771）

> 模块跑在小爱进程里，顺手在 `127.0.0.1:8771` 开一个 MCP 服务端，并把自己注册进小爱的
> 「个人 MCP 服务」。三处（界面 / curl / 小爱自己）问的是同一个问题：
> **模块现在到底装上了没有、配的是什么、最近发生了什么。**
> 协议版本 `2025-03-26`（`Contract.MCP_PROTOCOL`），工具 6 个只读 + 3 个完整档。

## 是什么

```
小爱（宿主）──┐
              ├──HTTP + MCP──> 8771 MCP（跑在小爱进程内）
外部客户端 ───┘                 │
（adb forward）                └─> 配置快照 / 环形日志 / 调用统计 / 用量
```

| 选择 | 理由 |
|---|---|
| 跑在**小爱进程**里 | 配置、日志、hook 状态都在这里，不需要跨进程转发。代价是小爱退出服务就没了 |
| **只绑回环** `127.0.0.1` | 跨设备走 `adb forward`；不为「方便」开 `0.0.0.0` |
| 与模型重定向**解耦** | 重定向坏了正是最需要诊断的时候，不能让诊断通道依赖被诊断的链路 |

## 启动条件

同时满足三条：`bridge=true`、`token` 非空、当前是**主进程**（`com.miui.voiceassist`）。
与 `enabled`（模型重定向开关）**无关**——重定向关着，MCP 照样可用。
端口从 8771 起最多试 10 个，被占用就顺延；实际端口写进注册地址与 `/health`。

## 鉴权

所有端点都要 `Authorization: Bearer <token>`，令牌在设置页生成（32 位十六进制）。
**令牌为空则服务不启动**——宁可不可用，也不开一个无鉴权的本地端口。
比较用 `MessageDigest.isEqual`（定长比较，不吃时序侧信道）。

## 端点

| 方法 | 路径 | 返回 |
|---|---|---|
| `GET` | `/health` | 纯文本 `k=v`：`ok port=8771 auth=token tools=6 profile=readonly agent=down hooks=on prefs=rw version=0.6.0` |
| `GET` | `/logs?limit=&since=` | JSON：环形日志 |
| `GET` | `/stats?days=` | JSON：按天调用统计 |
| `POST` | `/mcp` | MCP JSON-RPC 2.0：`initialize` / `ping` / `tools/list` / `tools/call` |

`/health` 的字段都是**实测值**，不是配置回显：

| 字段 | 含义 |
|---|---|
| `hooks=on\|off` | 核心 hook 是否真的装上 |
| `prefs=rw\|ro` | 配置能不能写（启动时写哨兵键再读回） |
| `profile=` | 本次请求的档位（由 `?profile=` 决定） |
| `agent=down` | 设备动作面是否存在。诚实值就是 `down` |

传输层上限（`Contract`）：请求体 64 KiB（超限 413，不解析不猜测）、单行 8 KiB、header 128 行。
未实现：SSE、keep-alive、chunked、TLS、`GET /mcp`。请求一律 `Connection: close`。

## 档位

| 档位 | 怎么进 | 工具 |
|---|---|---|
| `readonly`（默认） | 不带参数，或带任何其它值 | `status` / `config` / `logs` / `stats` / `prompt` / `usage` |
| `full` | 必须显式 `?profile=full` | 上面 6 个 + `memory` / `test_model` / `switch_model` |

默认只读是刻意的：URL 写错、参数漏传、别人抄了一段配置，失败方向都应该是「少给权限」。
小爱自动注册用的就是 `?profile=readonly`。在只读档调完整档工具会**明确报错**，不静默降级：

```
工具 xiaoai_memory 不在 readonly 档位内；需要 ?profile=full
```

## 工具（6 只读 + 3 完整）

| 工具 | 档位 | 参数 | 返回要点 |
|---|---|---|---|
| `xiaoai_status` | 只读 | — | 内核版本、`hooksActive`、`prefsWritable`、`redirectActive`、已适配版本、MCP 端口 |
| `xiaoai_config` | 只读 | — | `endpointHost`、`apiKeyChars`、模型、标识、提示词模式与长度；full 档额外带 `editable`（明文，供界面回填） |
| `xiaoai_logs` | 只读 | `limit`(1–300，默认 80) / `since` | `entries[{seq,t,level,msg}]`、`lastSeq`、`capacity`（环形缓冲 300 条） |
| `xiaoai_stats` | 只读 | `days`(1–90，默认 7) | `summary` + `days[{date,total,tools{}}]` |
| `xiaoai_prompt` | 只读 | — | 模式、正文、长度、占位符、出口数、注入命中次数、最近命中时间 |
| `xiaoai_usage` | 只读 | `refresh` / `limit` | `local` / `official` / `upstream` / `officialDeltaEstimate` + `entries` |
| `xiaoai_memory` | 完整 | `file` / `op`(get\|append\|replace) / `section` / `text` / `limit` / `confirmToken` | 按 `##` 小节读写 `MEMORY.md` / `outline.md` |
| `xiaoai_test_model` | 完整 | `endpoint` / `apiKey` / `model`（不填＝用当前配置） | 真发一次最小 chat 请求：`ok` / `status` / `ms` / `reply` / `error`。不写配置、不需要确认令牌，但会消耗一次极小额度，所以**不在只读档** |
| `xiaoai_switch_model` | 完整 | `model` / `marker` / `promptText` / `promptMode` / `endpoint` / `apiKey` / `enabled` / `vision` / `forceUnsupported` / `confirmToken` | 写配置并热更新（`hotReloaded`） |

工具名、参数名、档位这些字符串只在 `sdk-protocol` 的 `ToolCatalog` 定义一次，
属于对外契约，**只增不改**；真要改名，旧名保留为别名。

### `xiaoai_usage` 的四份数

| 字段 | 来源 | 可信度 |
|---|---|---|
| `local` | `UsageHook` 拦下 LLM 客户端的 usage 处理入口（启用第三方时） | 实采；依赖上游返回 `usage` |
| `official` | 同一个挂点（未启用第三方时） | 实采，但**当前记到的是路由/快速层模型**（`qwen35_9B_fast-miclaw-pd`），不是官方主模型 |
| `upstream` | 中转站 `GET /v1/usage` 账本 | 最权威，只有整账号金额 |
| `officialDeltaEstimate` | 账本 `used` 的增量 | 估算，混着「本地缺成本」的部分，字段名就是这么写的 |

**口径注意**：`xiaoai_stats` 统计的是 **MCP 工具被调用次数**，不是小爱的模型请求次数。

## 写操作：两步确认

```bash
# 1) 不带令牌 → 拿到令牌与预览，此时什么都没写
{"needsConfirmation":true,"confirmToken":"…","expiresInMs":60000,
 "action":"config.write","preview":{"keys":["enabled"],"payload":"enabled=false"}}

# 2) 带令牌 → 真正执行
{"ok":true,"applied":["enabled"],"enabled":false,"hotReloaded":true}
```

| 机制 | 作用 |
|---|---|
| 参数指纹 | 令牌绑定参数（记忆是 `file/section/text`，配置是整组键值），参数一变令牌作废 |
| 一次性 | 用完即删，重放报「令牌无效」 |
| TTL 60s | `Contract.CONFIRM_TTL_MS`，过期自动清理 |
| 审计 | 签发 / 执行 / 拒绝都留痕（动作 + 结果 + 摘要，不记正文） |
| **预览脱敏** | 预览与审计里的 `api_key` 只给长度（`api_key=已设置(125 字符)`）；真值只用于令牌绑定。踩过：预览一度把 Key 明文回给调用方 |

## 配置写：直接落文件

```
/data/data/com.miui.voiceassist/files/xiaoi-plus/config.json    # 我们与小爱同 uid
```

```
界面/外部 → 8771（小爱进程）→ ConfigWrite 校验 → ConfigStore.write(config.json) → 推给 HookInstaller
```

白名单按信任级别分三档：

| 键 | 谁能写 | 理由 |
|---|---|---|
| `model` / `marker` | 任何持令牌的调用方 | 换模型最坏是回答变差 |
| `prompt_text` / `prompt_mode` | 任何持令牌的调用方 | 可解释、可回退 |
| `base_url` / `api_key` | 只有本机完整档 | 远程改端点 = 让所有对话发到别人的服务器 |
| `enabled` / `vision` / `force_unsupported` | 只有本机完整档 | 总开关被远程关掉就等于能锁死你 |
| `bridge` / `token` | **一律拒绝** | 那是写入通道本身，存在 App 侧 prefs |

### 通道的开关不放在通道后面

MCP 是设置页**唯一的写入通道**。如果把「MCP 开不开」也做成配置项、只能经 MCP 写，
第一次关掉就锁死自己。所以 `bridge` / `token` 永远在 App 的 `SharedPreferences`
（hook 侧经 `RemotePreferences` 只读），其余字段在 `config.json`，读取时以 prefs 覆盖文件值。

写成功后会热更新，真机日志：

```
配置已写入并热更新：/data/user/0/com.miui.voiceassist/files/xiaoi-plus/config.json
配置已写入：[enabled]（hook 已生效）
```

## 注册机制

写的是小爱自己的配置文件 `/data/data/com.miui.voiceassist/files/mcp/mcp_servers.json`：

```json
{"servers":[
  {"name":"xiaoi-plus","url":"http://127.0.0.1:8771/mcp?profile=readonly","enabled":true,
   "headers":{"Authorization":"Bearer <token>"},"tool_prefix":false}
]}
```

合并规则（`InboundRegistration`，纯逻辑，已单测）：

- 只按 `name` 动自己那一条，**其它服务商原样保留**
- 解析失败返回 `null` → 放弃写入，宁可这次不注册也不写坏配置
- 内容没变返回原串 → 跳过写盘
- 写盘走「临时文件 + rename」，小爱随时可能读，不能读到半个 JSON
- 首次改动前备份成 `mcp_servers.json.bak-xiaoi`

注册在后台线程做，最多重试 5 次 × 2 秒：`onPackageReady` 可能早于 `Application` 创建完成。

> 实测会出现 `小爱配置目录不可用，MCP 未注册（不影响已启动的端口）`：
> 端口照常可用，只是小爱「个人 MCP 服务」里可能看不到我们，重启小爱再注册。

## 怎么用

```bash
adb forward tcp:19001 tcp:8771
curl -s -H "Authorization: Bearer <token>" http://127.0.0.1:19001/health
curl -s -H "Authorization: Bearer <token>" -H 'Content-Type: application/json' \
  -d '{"jsonrpc":"2.0","id":1,"method":"tools/list","params":{}}' http://127.0.0.1:19001/mcp
```

Java 侧直接用 SDK：

```java
BridgeClient b = BridgeClient.of("127.0.0.1", 19001, token);
BridgeClient.Health h = b.health();
List<String> names = b.toolNames();   // 只读档就是这 6 个
```

实测小爱调用我们的形态（`logcat` 里能看到）：

```
tool=cli  command=xiaoi-plus__xiaoai_status {}  duration_ms=26
```

## 已知限制

| 限制 | 影响 | 备注 |
|---|---|---|
| MCP 服务跑在小爱进程 | 小爱退出即消失 | 想要常驻得放 App 进程 |
| 绑定回环 | 局域网直连不可用 | 需要时 `adb forward` |
| 注册可能失败 | 小爱看不到我们的工具 | 端口仍可用；重启小爱再试 |
| 记忆写无文件锁 | 两个客户端同时写会 last-write-wins | 低频场景可接受 |
| 仅 HTTP/1.1 简化实现 | 不支持 SSE / chunked / TLS | 本机回环够用 |
| 写操作只有配置与记忆 | 设备动作面 `agent=down` | 非幂等动作上线前要补幂等键 |

---

相关：[`docs/architecture.md`](architecture.md)（分层与数据流）·
[`docs/sdk.md`](sdk.md)（客户端 API）· [`docs/v1.0.md`](v1.0.md)（真机证据）

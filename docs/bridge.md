# 能力桥（8771 MCP）

> 状态：v0.3 已实现并在真机验证（小爱 8.2.81.10409 / Vector 2.2 / Android 16）。
> 证据见 [v0.3-verification.md](v0.3-verification.md)。

## 是什么

模块跑在小爱进程里，顺手在 `127.0.0.1:8771` 开一个**只读** MCP 服务端，
并把自己注册进小爱的「个人 MCP 服务」列表。这样两边都能问它同一个问题：
**模块现在到底装上了没有、配的是什么、最近发生了什么。**

```
小爱（宿主）──┐
              ├──HTTP+MCP──> 8771 能力桥（模块，跑在小爱进程内）
外部客户端 ───┘                 │
（adb forward）                 └─> 只读数据：配置快照 / 环形日志 / 调用统计
```

三个设计选择：

| 选择 | 理由 |
|---|---|
| 跑在**小爱进程**（hook 侧） | 配置、日志、hook 状态都在这里，不需要跨进程桥。代价是小爱退出服务就没了 |
| **只绑回环** `127.0.0.1` | 小爱在本机；跨设备用 `adb forward` 隧道。不为了「方便」开 `0.0.0.0` |
| 与模型重定向**解耦** | 重定向坏了正是最需要诊断的时候，不能让诊断通道依赖被诊断的链路 |

## 启动条件

同时满足才启动：`bridge=true`、`token` 非空、当前是**主进程**
（`com.miui.voiceassist`，不是 `:core` / `:voice_trigger`）。

与 `enabled`（模型重定向开关）无关——重定向关着，桥照样可用。

端口从 8771 起最多试 10 个，被占用就顺延；实际端口会写进注册地址。

## 鉴权

所有端点都要 `Authorization: Bearer <token>`，令牌在设置页生成（32 位十六进制）。
**令牌为空则服务不启动**——宁可不可用，也不开一个无鉴权的本地端口。

比较用 `MessageDigest.isEqual`（定长比较，不吃时序侧信道）。

## 端点

| 方法 | 路径 | 返回 |
|---|---|---|
| `GET` | `/health` | 纯文本 `k=v`：`ok port=8771 auth=token tools=5 profile=readonly agent=down hooks=on prefs=ro version=0.2.0` |
| `GET` | `/logs?limit=&since=` | JSON：环形日志 |
| `GET` | `/stats?days=` | JSON：按天调用统计 |
| `POST` | `/mcp` | MCP JSON-RPC 2.0（`initialize` / `ping` / `tools/list` / `tools/call`） |

`/health` 的三个状态字段都是**实测值**，不是配置回显：

| 字段 | 含义 |
|---|---|
| `hooks=on\|off` | 核心 hook 是否真的装上了 |
| `prefs=rw\|ro` | 配置能不能写（启动时自检过：写哨兵键再读回）。Vector 上是 `ro` |
| `profile=` | 本次请求的档位（由 `?profile=` 决定） |
| `agent=down` | 设备动作面是否存在。诚实值是 `down`，别指望 `ipc` |

未实现：SSE、keep-alive、chunked、TLS、GET `/mcp`。请求一律 `Connection: close`。

## 档位（profile）

| 档位 | 怎么进 | 工具 |
|---|---|---|
| `readonly`（默认） | 不写参数，或写别的任何值 | status / config / logs / stats / prompt |
| `full` | 必须显式 `?profile=full` | 上面 + `xiaoai_memory`（可写） |

默认只读是刻意的：URL 写错、参数漏传、别人抄了一段配置，失败方向都应该是
「少给权限」。小爱自动注册用的就是 `?profile=readonly`。

在只读档调完整档工具会**明确报错**，不会静默降级：

```
工具 xiaoai_memory 不在 readonly 档位内；需要 ?profile=full
```

## 工具

| 工具 | 档位 | 参数 | 返回要点 |
|---|---|---|---|
| `xiaoai_status` | 只读 | — | 内核版本、`hooksActive`、`prefsWritable`、`redirectActive`、已适配版本、桥端口 |
| `xiaoai_config` | 只读 | — | `endpointHost`（只给 host）、`apiKeyChars`（只给长度）、模型、标识、提示词模式与长度 |
| `xiaoai_logs` | 只读 | `limit`(1–300) / `since` | `entries[{seq,t,level,msg}]`、`lastSeq`、`capacity` |
| `xiaoai_stats` | 只读 | `days`(1–90) | `summary` + `days[{date,total,tools{}}]` |
| `xiaoai_prompt` | 只读 | — | 模式、正文、长度、占位符、出口数、**注入命中次数**、最近命中时间 |
| `xiaoai_usage` | 只读 | `refresh` / `limit` | token 消耗分来源：`local`（第三方，UsageHook 实采）/ `official`（官方模型，同一挂点按开关分桶）/ `upstream`（中转站账本）/ `officialDeltaEstimate`（账本差值，估算） |
| `xiaoai_memory` | 完整 | `file` / `op` / `section` / `text` / `limit` / `confirmToken` | 按 `##` 小节读写 `MEMORY.md`、`outline.md` |
| `xiaoai_switch_model` | 完整 | `model` / `marker` / `promptText` / `promptMode` / `endpoint` / `apiKey` / `enabled` / `vision` / `forceUnsupported` / `confirmToken` | 写配置并立即生效（`hotReloaded`） |

**口径注意**：`xiaoai_stats` 统计的是**能力桥工具被调用次数**，不是小爱的模型请求次数。
两者含义不同，别混着讲（旧项目统计的是后者）。

安全：输出会被模型看到，也可能落进日志。密钥只给长度，端点只给 host。

## 写操作：两步确认

任何写操作都必须拿令牌，不能一步到位：

```bash
# 1) 不带令牌 → 拿到令牌与预览，此时什么都没写
{"needsConfirmation":true,"confirmToken":"…","expiresInMs":60000,
 "action":"memory.append","preview":{"file":"MEMORY.md","section":"兴趣爱好","bytes":60}}

# 2) 带令牌 → 真正执行
{"ok":true,"changed":true,"charsBefore":10018,"charsAfter":10050}
```

| 机制 | 作用 |
|---|---|
| 参数指纹 | 令牌绑定参数（记忆是 `file/section/text`，配置是整组键值），参数一变令牌作废 |
| 一次性 | 用完即删，重放报「令牌无效」 |
| TTL 60s | 过期自动清理 |
| 审计 | 签发 / 执行 / 拒绝都留痕（动作 + 结果 + 摘要，不记正文） |
| 幂等 | 记忆追加同段文字不重复写 |

之所以现在没有「幂等键」：当前写操作要么幂等（记忆替换/去重追加），要么本来就是
「设成这个值」（配置写）。**真正需要幂等键的是非幂等动作**（通知、开应用、打电话），
那批上线时必须先补。

## 配置写：直接落文件（0.3.1 起，8772 relay 已删除）

配置的唯一真相是一个文件：

```
/data/data/com.miui.voiceassist/files/xiaoi-plus/config.json    # 我们与小爱同 uid
```

hook 跑在小爱进程里，与小爱**同一个 uid**，所以它可以直接写这个文件——不需要再借
设置页进程的手。于是历史上那条「8771 → 8772 → SharedPreferences」的转发链整条消失，
`PrefsRelay` / `RelayServer` / `ConfigRelay` 三个类一并删除。

写路径现在是：

```
外部/界面 → 8771（小爱进程）→ ConfigWrite 校验 → ConfigStore.write(config.json) → HookInstaller.setConfig
```

写类工具的白名单按信任级别分三档：

| 键 | 谁能写 | 理由 |
|---|---|---|
| `model` / `marker` | 任何持令牌的调用方 | 换模型最坏是回答变差 |
| `prompt_text` / `prompt_mode` | 任何持令牌的调用方 | 可解释、可回退 |
| `base_url` / `api_key` | 只有本机完整档（`?profile=full`） | 远程改端点 = 让所有对话发到别人的服务器，不可逆的信任破坏 |
| `enabled` / `vision` / `force_unsupported` | 只有本机完整档 | 总开关被远程关掉就等于能锁死你 |
| `bridge` / `token` | **一律拒绝** | 那是写入通道本身，存在 App 侧 prefs 里；让通道改自己的开关，第一次关掉就再没人能打开 |

最后一行是这一版最重要的设计约束，单独说：

### 通道的开关不放在通道后面

能力桥是设置页**唯一的写入通道**。如果把「桥开不开」也做成配置里的一项、只能经桥写，
第一次关掉就锁死自己（没有别的入口能把它打开）。所以：

- `bridge` / `token` 永远存在 App 自己的 `SharedPreferences`（hook 侧通过
  `RemotePreferences` **只读**读取，这是 API 102 允许的方向）；
- 其余字段存在 `config.json`，经桥写；
- 读的时候以 prefs 为准覆盖文件值（`ConfigChannel.overlay`），所以两处不会打架。

代价是：关掉能力桥后，只能改「桥」这一项，其余配置会被锁在当前值——这是刻意的，
因为关桥就等于主动断开控制通道。

写成功后会**热更新**：`ConfigFile.save` 写完立刻把新值推给 `HookInstaller`，所以下一条
请求就用新模型，不用重启小爱。真机日志：

```
配置已写入配置文件并热更新：[model]（hook 已生效）
生效 MODEL = model-B
```

设置页进程没起来时不再影响写配置（这正是删 relay 的收益）；只有当**小爱**没在跑时
才写不进去，工具会如实返回 `PORT_UNREACHABLE`。

## 注册机制

写的是小爱自己的配置文件：

```
/data/data/com.miui.voiceassist/files/mcp/mcp_servers.json
```

格式（小爱自带「个人 MCP 服务」）：

```json
{"servers":[
  {"name":"xiaoi-plus","url":"http://127.0.0.1:8771/mcp?profile=readonly","enabled":true,
   "headers":{"Authorization":"Bearer <token>"},"tool_prefix":false}
]}
```

合并规则（`hook/.../bridge/InboundRegistration.java`，纯逻辑，已单测）：

- 只按 `name` 动自己那一条，**其它服务商原样保留**
- 解析失败返回 `null` → 放弃写入，宁可这次不注册也不写坏配置
- 内容没变返回原串 → 跳过写盘
- 写盘走「临时文件 + rename」，小爱随时可能读，不能读到半个 JSON
- 首次改动前把原文件备份成 `mcp_servers.json.bak-xiaoi`

注册在后台线程做，最多重试 5 次 × 2 秒：`onPackageReady` 可能早于
`Application` 创建完成，那时拿不到宿主 `filesDir`（实测第一次必失败）。

## 怎么用

**小爱自己用**：注册完成后，小爱下次刷新「个人 MCP 服务」就能看到只读档的 5 个工具，
缓存写在 `files/mcp/catalog/personal_catalog.json`。

实测小爱调用的形态（`logcat` 里能看到）：

```
tool=cli  command=xiaoi-plus__xiaoai_status {}  duration_ms=26
```

- 小爱把个人 MCP 工具包进自己的 `cli` 工具里执行，`command` 是 `服务名__工具名 参数`
- `服务名__` 前缀由小爱自动加，与注册文件里的 `tool_prefix` 无关
  （我们写 `false`，照样加；字段语义待确认，不影响调用）
- 对模型来说，**工具描述就是唯一的说明书**。写描述时想清楚「什么时候该用它」，
  而不只是「它做什么」

**桌面/外部客户端**：

```bash
adb forward tcp:19001 tcp:8771
curl -s -H "Authorization: Bearer <token>" http://127.0.0.1:19001/health
curl -s -H "Authorization: Bearer <token>" -H 'Content-Type: application/json' \
  -d '{"jsonrpc":"2.0","id":1,"method":"tools/list"}' http://127.0.0.1:19001/mcp
```

Java 侧直接用 SDK：

```java
BridgeClient b = BridgeClient.of("127.0.0.1", 19001, token);
BridgeClient.Health h = b.health();
List<String> names = b.toolNames();   // 连上就是这 4 个
```

## 已知限制

| 限制 | 影响 | 备注 |
|---|---|---|
| 配置写依赖 App 进程 | App 被回收后写类工具报 `APP_NOT_RUNNING` | 打开一次设置页即可恢复；保活方案（前台服务 / bindService）未做 |
| 记忆写无文件锁 | 两个客户端同时写会 last-write-wins | 低频场景可接受；要并发得加锁 |
| 绑定回环 | 局域网直连不可用 | 需要时 `adb forward` |
| 小爱退出即消失 | 无常驻 | 想要常驻得放 App 进程 |
| 注册需重启小爱 | 改开关后要重启 | 配置在进程启动时读取 |
| 目录不可写时注册失败 | 桥仍可用 | 会留日志，`adb forward` 照样能连 |

## 复现验证

```bash
# 1) 开桥（debug 包才有这个广播）
adb shell am broadcast -a plus.xiaoi.DEBUG_SET_CONFIG -p plus.xiaoi.module \
  --ez bridge true --es token testtoken123456
# 2) 重启小爱让它读配置
adb shell am force-stop com.miui.voiceassist
# 3) 看端口
adb shell netstat -tlnp | grep 8771
# 4) 转发并查（只读档 5 个工具，完整档 6 个）
adb forward tcp:19001 tcp:8771
curl -s -H "Authorization: Bearer testtoken123456" http://127.0.0.1:19001/health
curl -s -H "Authorization: Bearer testtoken123456" http://127.0.0.1:19001/health?profile=full
# 5) 确认小爱真的拉到了工具
adb shell cat /data/data/com.miui.voiceassist/files/mcp/catalog/personal_catalog.json
```

`personal_catalog.json` 里 `xiaoi-plus` 列出 5 个工具（只读档）、且 `fetched_at`
是刚才，就是端到端通了。

# 1.0.4

> **历史版本说明**：只记录该版本当时的内容，不代表当前实现。当前状态见 [v1.0.md](v1.0.md)。

> 2026-12-13 · versionCode 10 · SDK 0.5.0 · 与 1.0.3 同一把签名钥匙，可直接 `install -r` 覆盖

## 内容（P2 / P3 / P5 一起收口）

### P3：MCP 服务端抽成 `plus.xiaoi:xiaoi-sdk-server`

协议层原来是 `hook` 里写死七个 `xiaoai_*` 工具的 `McpBridge`（610 行）。现在：

- 抽出 `sdk-server`（纯 JVM，~30 KB）：`HttpServer` / `HttpIo` / `BridgeServer` /
  `McpBridge` / `ToolProfile` / `WriteGate` / `LogRing` / `StatsCounter`。
- `McpBridge` 变成**工具注册表**驱动：宿主实现 `McpTool` 并登记进 `ToolRegistry`，
  服务端级信息走 `Host`。协议层一个新工具名都不认识。
- 小爱的七个工具搬到 `hook/.../bridge/XiaoiToolSet.java`（名字/描述/校验/两步确认原样保留），
  宿主信息搬到 `XiaoiHost.java`。**150 条协议断言一条没改，全绿**——行为没变，只是搬了家。

### P2：安装协商接入

`Negotiation` 的规则改对了一件事：**hook 是每进程的判断，MCP 才是全局一个**。

- 旧规则里「8771 已可连 → CLIENT」会让非主进程不装 hook。真机日志显示三个进程都装了
  hook 才是正常工作的状态，所以这条判据已删。
- 现在：`decide(supported, enabled, ownerClaimed)` 决定本进程装不装 hook；
  `startsBridge(bridgeConfigured, mainProcess, portTaken)` 单独决定是否启动 MCP。
- 新增 `XiaoiPlus`（hook 侧）收口真实输入：进程名、`Owner.claim`、8771 是否被占。
  **顺序是先协商后启动 MCP 服务**——反过来的话自己刚起的端口会被判成「已有人提供」，hook 永远装不上。

### P5：集成指南 + 可运行示例

- `docs/sdk-integration.md`：拿哪些坐标、怎么起服务端、两步确认怎么写、协商顺序、硬约束与检查表。
- `examples/sdk-demo`：一个真起端口、真发请求、自带断言的最小服务端（纯 JVM，
  `bash tests/run.sh` 最后会跑它并打印 `OK`）。

## 验证状态

**已在本地验证**（`bash tests/run.sh`，398 条断言 + 示例）：

- 150 条协议断言在注册表重构后**一条没改**就通过——工具名、档位过滤、两步确认、
  错误码、真实 socket 传输的行为都没变。
- `examples/sdk-demo` 真起端口、真发 `initialize` / `tools/list`（只读与完整档各一次）/
  `tools/call` / 错误令牌，断言通过后打印 `OK`。

**还没做真机验证**（验收时设备离线，`adb devices` 报 `offline`）。要补的就是这一条：

```bash
adb -s 192.168.0.118:5555 install -r artifacts/xiaoi-plus-1.0.4.apk
adb -s 192.168.0.118:5555 shell 'am force-stop com.miui.voiceassist'
adb -s 192.168.0.118:5555 logcat -d -s 'xiaoi+'
```

预期看到：主进程 `MCP 已监听 127.0.0.1:8771`，其余进程 `本进程不起 MCP`，
配置启用后三个进程都 `hook 已生效 3/3`。**在看到这些日志之前，本版按「待验证」对待。**

## 升级注意

1. 配置与 1.0.3 完全一致，不需要迁移。
2. 依赖 `:hook` 里的 `McpBridge` 的代码要改：协议层现在在 `plus.xiaoi.sdk.server`，
   工具要自己实现 `McpTool` 并登记。
3. `Negotiation.decide` 从 5 参改成 3 参，`startsBridge` 独立——**这是破坏性变更**，
   SDK 因此从 0.4.0 提到 0.5.0。

校验和见 `artifacts/xiaoi-plus-1.0.4.apk.sha256`。

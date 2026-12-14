# 1.0.5

> **当前发布版本**：APK 1.0.5 / SDK 0.6.0。1.0.6 的开发与真机验证记录见 [v1.0.md](v1.0.md)。

> 2026-12-14 · versionCode 11 · SDK 0.6.0 · 与 1.0.4 同一把签名钥匙，可直接 `install -r` 覆盖

## 先修了一个会把用户搞懵的 bug

**「增强 → 第三方大模型」永远显示「未配置」**，即使配置已经生效、对话确实走了第三方。

原因是 P2 留下的半截：写配置走了 MCP（落到小爱侧 `config.json`），但**界面读的还是旧的
prefs**。于是写入成功、界面空白。这一版把读也切到 MCP 上：

- MCP 的 `xiaoai_config` 在完整档多返回一个 `editable` 段（端点、密钥、模型、开关、视觉、
  手动安装、提示词）。**只读档拿不到它**——把明文密钥交给「只读诊断」档没有道理。
- 「第三方大模型」页读完再回填输入框，读不到时明确说「MCP 不可达，读不到配置」，
  并且禁用保存（不再让人以为「保存成功了」）。
- 「增强」页那行摘要也改成读 MCP，现在会显示 `deepseek-v4.1-flash · https://api.ttyai.cc`。
- 顺带把「设置」二级页和「关于」页的版本行统一成「SDK 版本」（0.6.0），不再单列内核版本。

## 新增：token 消耗计数（三份数分开）

`xiaoai_usage` 工具 + 界面「增强 → 用量」。刻意**不合成一个总花费**，因为三者可信度不同：

| 来源 | 是什么 | 粒度 |
|---|---|---|
| `local` | 拦截层数到的 token（prompt / completion / **reasoning** / **cached** 分开） | 分模型、分每次对话 |
| `upstream` | 中转站账本（`GET /v1/usage`，蓝色大头鱼 ttyai.cc 实测可用） | 整账号一个总额，含官方价 |
| `officialDeltaEstimate` | 账本增长值减去本地已知部分 | 只有差额，**不是精确账单** |

字段名叫 `officialDeltaEstimate`、界面写「估算」，是因为官方模型没有本地拦截点，
只能这样反推；把差额说成「精确官方消耗」就是在骗人。

> **诚实说明**：本地 token 的**拦截挂点还没接**。这一版做完的是：用量模型与解析
> （59 条断言）、账本拉取（真连过 ttyai 的 `/v1/usage`）、聚合与工具、界面。
> `local` 目前会显示为空——要接 `qm.j` 的 `streamCompletion` 才能拿到每次对话的
> `usage`，那需要重新核对 8.2.90 的方法签名，不适合赶在发布前动。

## 真机证据

```
$ curl https://api.ttyai.cc/v1/usage -H "Authorization: Bearer sk-…"
{"isValid":true,"planName":"Deepseek 官转Key",
 "quota":{"limit":0,"unit":"CNY","used":15.69197},"remaining":9.30803,...}
```

对话前后两次读账本：`used 15.69197 → 15.711322`（**+0.01935 元**）——
证明小爱的对话确实走了 ttyai 的第三方模型，而不是官方云。

协商（P2）在三个进程上的实测：

```
I xiaoi+ : MCP 已监听 127.0.0.1:8771                 ← 主进程
I xiaoi+ : 本进程不起 MCP（非主进程或端口已被占用）    ← :core / :voice_trigger
I xiaoi+ : hook 已生效 3/3（配置类 sm.a，内核 0.2.0）    ← 三个进程都装
```

## 另一个真机 bug（本版已修）

主进程 `onModuleLoaded` 早于 `Application` 创建，`currentApplication()` 为 null，
`.so` 提取目录回退到 `/data/local/tmp` → 写不进去 → `内核=unavailable` → **MCP 服务起不来**。
现在先用模块自己的 `ApplicationInfo.dataDir/cache`，并在 `onPackageReady` 里失败重试一次。

## 测试

- Java：**461 条**（Contract 37 / ConfigPort 41 / Bridge 154 / ConfigStore 57 /
  MemoryDoc 32 / **Usage 59** / SdkClient 81）
- Rust：40 条
- 可运行示例 `examples/sdk-demo`：`OK`

## 升级注意

1. 配置无需迁移。
2. 工具数变了：只读档 5 → **6**（多了 `xiaoai_usage`），完整档 7 → 8。
   如果有客户端按工具数量做校验，需要跟着改。
3. SDK 0.6.0 新增 `UsageRecord` / `UsageLedger` / `UsageProbe`；`HostTools.usage()`、
   `configEditable()`；`XiaoiTools.config(boolean)` 签名变化（破坏性，故升到 0.6）。

校验和见 `artifacts/xiaoi-plus-1.0.5.apk.sha256`。

## 下一版

- 接 `qm.j#streamCompletion` 拿真实 `usage`，让 `local` 有数
- 用量落盘（现在只在内存，重启清零）
- 界面「用量」页加一个按天的小图

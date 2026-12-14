# 1.0.2（历史）

> **历史版本说明**：只记录该版本当时的内容，不代表当前实现。当前状态见 [v1.0.md](v1.0.md)。
> 2026-12-12 · `versionCode 8` · 与 1.0.1 同一把签名钥匙，可直接 `install -r` 覆盖

## 内容

这一版只做一件事：**配置从「App 侧 SharedPreferences + 8772 relay」搬进小爱侧的
`files/xiaoi-plus/config.json`**（引擎侧，见 [sdk-xiaoi.md](sdk-xiaoi.md) 与
[v0.5-verification.md](v0.5-verification.md)）。对小爱的行为没有新增开关，变化都在「配置存哪、谁能写」：

- 配置写不再依赖设置页进程存活（8772 relay 整个删除）。
- `xiaoai_switch_model` 从「只换模型」扩成「写配置」：模型 / 端点 / 密钥 / 开关 / 标识 /
  视觉 / 提示词，只改传了的字段。端点、密钥、开关仍只允许本机 `?profile=full` 写。
- MCP 的开关与令牌存在设置页自己的 prefs 里，**不能**经 MCP 修改（关掉 MCP 就等于断开控制通道）。
- 版本适配从「比对版本号」改成「按类名指纹判定」：compileSdk 37 起
  `ApplicationInfo` 已经没有 `versionName`，版本号在冷启动时拿不到。

## 界面

- 「关于」页只显示 **「SDK 版本」** 与 **「APK 版本」** 两个版本号，不再单列「内核」——
  SDK 就是引擎（协议 + 内核 + 宿主适配一起发版），内核是否加载看「已适配的小爱版本」与导出报告。
- 「设置」二级页同样把「内核」换成「SDK 版本」。
- 顶栏标题改跟 `targetPage`：点底栏切页时标题**当帧**就换，不再等滑动停稳（原来慢 300–400ms）。

## 性能

这一版动了两处界面（关于页版本行、顶栏标题时机），实测没有变差。同一台机（120Hz）、release：
点底栏切页 p50 5 / p90 6 / p95 7ms、janky 0.10%、missed vsync 0；
快速甩页 p90 5 / p95 6ms、janky 0.00%。
若觉得卡，先确认装的是 release 包（`dumpsys package plus.xiaoi.module | grep flags` 里不应有 `DEBUGGABLE`）。

## 升级注意

1. 首次启动小爱时会把旧 prefs 一次性迁移成 `config.json`（日志：`配置已从旧 prefs 迁移到 …`），
   之后唯一真相就是这个文件。
2. MCP 开关与令牌仍在设置页 prefs 里，行为与 1.0.1 一致（改完需重启小爱生效）。
3. 配置文件权限 0600 / 目录 0700，每次成功写入前留一份 `config.json.bak`。

校验和见 `artifacts/xiaoi-plus-1.0.2.apk.sha256`。

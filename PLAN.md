# PLAN — 交接（1.0.6 开发完成，待修 2 项后发布）

> 更新 2026-12-14 · 分支 `feat/sdk-xiaoi` · 基线 `d05bf43`（1.0.5 / SDK 0.6.0）
> **本轮用户决定：只改文档，不发布 1.0.6。** 版本号未动（`versionName=1.0.5` / `versionCode=11`）。
> 真机证据与限制全文见 [docs/v1.0.md](docs/v1.0.md)。

## 1. 本轮做了什么

| 项 | 状态 |
|---|---|
| 读交接（PLAN / AGENTS / docs）并上真机 | ✅ |
| 重新构建并安装 release 包到 192.168.0.118:5555 | ✅ |
| 定位「用量采集未挂上」根因并重写 `UsageHook` | ✅ 真机通过 |
| 删除 `LlmProbe`（一次性签名探针） | ✅ |
| `xiaoai_switch_model` 预览/审计里脱敏 API Key | ✅ 单测通过 |
| 热切换：关 → 官方 | ✅ 实测 |
| 热切换：开 → 第三方 | ❌ 同进程内未生效，重启后生效 |
| `local` 桶真数 | ✅ 用 MiniMax M Plan 端点验到 2 条 |
| `official` 桶 | ✅ 有数，但记的是路由层模型，语义待改 |
| UI 三板块 / 关于页五行 / 调用量两卡 / 头像联网+落盘 | ✅ 截图与文件为证 |
| 文档重写（README + docs/*） | ✅ 本轮完成 |

## 2. 关闭的旧待办

- ~~§4A.2 三进程 `hook 已生效 3/3`~~ → 已确认（`enabled=false` 也装）
- ~~§4A.2 `用量采集已挂上`~~ → 修好之后通过
- ~~§4B `LlmProbe` 保留还是删除~~ → 删除
- ~~§4C 版本号 1.0.5 → 1.0.6~~ → **本轮不做**（用户决定只改文档）
- ~~文档：`docs/bridge.md` 的 `local` 标注~~ → 已改为「实采」并补 `official` 说明
- ~~文档：`docs/ui.md` 头像来源~~ → 已补，并记录文件名缺陷

## 3. 遗留（发布前必须处理）

### P0-1 开关「开」方向不热生效

实测序列（同一进程 pid 12244）：

| 动作 | 结果 |
|---|---|
| MCP 写 `enabled=false`（`hotReloaded=true`） | 下一条消息官方作答，无 `生效 BASE_URL` ✅ |
| MCP 写 `enabled=true` | 连续三条消息（含 300 字短文）都**没有** `生效` 日志，也没有新 usage 记录 ❌ |
| 强制停止 + 重开小爱 | 第一条消息就 `生效 BASE_URL = https://api.minimaxi.com` ✅ |

待查方向：
1. 小爱是否在会话/客户端创建时缓存了配置（改配置只影响新建客户端）；
2. 这些消息是否走了另一条不经过 `sm.a` 的路径（`RoutePreludeRunner` 的 FAST tier）。

判定方法：`enabled=false` 时**不应该**有 `生效` 日志——这一点成立，说明 getter 确实被调过；
所以更可能是「客户端缓存」，而不是「走了别的路径」。

### P0-2 `official` 桶语义

现在 `official` 记到的是 `qwen35_9B_fast-miclaw-pd`（路由/快速层），
不是官方对话主模型。两个选择：改名（如 `router`），或只保留 `officialDeltaEstimate`。

### P1 头像缓存文件名

`AvatarCache.safeName` 让中文名退化成 `____`，多贡献者互相覆盖。改成哈希前缀
（SHA-256 前 16 位十六进制）即可，顺带解决长度上限。

### P1 UI 文案

「打开开关立刻切回第三方模型」目前只对「关」方向。修完 P0-1 再定文案。

### P2

- KernelSU 上 `Root 权限` 显示未授权 → 「重启超级小爱」不可用
- 老版本（8.2.65/70/81）是否同构支持用量采集

## 4. 验证速查（下次接手直接用）

```powershell
$env:JAVA_HOME='C:\Program Files\Eclipse Adoptium\jdk-21.0.10.7-hotspot'
.\gradlew.bat :app:assembleRelease
adb -s 192.168.0.118:5555 install -r app/build/outputs/apk/release/app-release.apk
# 等 5 秒再重启，避免 Vector 拿着旧 APK 路径
adb -s 192.168.0.118:5555 shell "su -c 'am force-stop com.miui.voiceassist'"
adb -s 192.168.0.118:5555 shell "am start -n com.miui.voiceassist/com.xiaomi.voiceassistant.TabHostMainActivity"
adb -s 192.168.0.118:5555 logcat -d -s "xiaoi+:*"
```

- MCP：`adb forward tcp:18771 tcp:8771`，`POST http://127.0.0.1:18771/mcp?profile=full`，
  `Authorization: Bearer <App prefs 里的 token>`（在 `/data/data/com.miui.voiceassist/files/xiaoi-plus/config.json` 的 `bridge.token`）
- **输入中文必须用 ADB 键盘**，用完切回微信输入法：
  `settings put secure default_input_method com.android.adbkeyboard/.AdbIME` →
  `am broadcast -a ADB_INPUT_TEXT --es msg '…'` →
  `settings put secure default_input_method com.tencent.wetype/.plugin.hld.WxHldService`
- 聊天页坐标（1280×2772）：输入框 (563,2574)、发送 (1127,2575)、新话题 (1013,242)
- **用户正在用手机时不要动**（先看 `adb shell dumpsys power | grep mWakefulness`）

## 5. 凭据

- 中转站 Key：KeePass `/AI服务/蓝色大头鱼中转 API（ttyai.cc）` —— **本次不可达**（PC 19s 超时）
- 验证用替代端点：KeePass `/AI服务/MiniMax Coding Plan`（`https://api.minimaxi.com/v1`）—— 实测 200。
  模型 id 只有 `DeepSeek-Flash`（就是 DeepSeek V4.1 Flash）；上游拒绝 `deepseek-v4.1-flash`（400 unknown model），
  设备现已指向该端点，`enabled=true`
- MCP 令牌：App 自己的 prefs —— 不写文档、不进提交

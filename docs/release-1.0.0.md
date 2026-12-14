# 小爱plus 1.0.0

> **历史版本说明**：只记录该版本当时的内容，不代表当前实现。当前状态见 [v1.0.md](v1.0.md)。

> 2026-12-11 · versionCode 6 · `plus.xiaoi.module`
> 产物：`artifacts/xiaoi-plus-1.0.0.apk`（9.45 MB）

## 这个版本是什么

第一个正式版。模型重定向、图片理解、请求头标识、提示词注入（含占位符）都已真机验证；
新增 MCP 服务端（8771，7 个工具）、App 侧写 relay（8772）与三页 Material 3 Expressive 界面。

## 内容清单

| 能力 | 状态 | 证据 |
|---|---|---|
| 模型重定向（端点 / 密钥 / 模型） | ✅ | `docs/v0.1-verification.md`（`生效 BASE_URL / API_KEY / MODEL`） |
| 图片理解（`getSupportsVision`） | ✅ | `docs/v0.2-verification.md` |
| 请求头标识（`X-Model-Provider-Id`） | ✅ | 同上 |
| 系统提示词注入 + 占位符渲染 | ✅ | `docs/v0.3-verification.md`（`占位符已渲染 51→56 字`、`注入后 115`） |
| MCP：8771 只读档 5 工具 / 完整档 7 工具 | ✅ | `docs/v0.4-verification.md` |
| 小爱在真实对话里调用本模块工具 | ✅ | `docs/v0.3-verification.md`（`tool=cli command=xiaoi-plus__xiaoai_status`） |
| 记忆读写（`MEMORY.md` 按小节） | ✅ | `docs/v0.4-verification.md`（写入后按备份还原，md5 一致） |
| 配置热切换（改模型无需重启小爱） | ✅ | `docs/v0.4-verification.md`（`生效 MODEL = model-B`） |
| 三页界面（主页 / 增强 / 关于），M3E | ✅ | `docs/ui.md`、`docs/v0.4-verification.md` |

## 安装

```bash
adb install xiaoi-plus-1.0.0.apk
# 或在手机上直接点开 APK
```

装好后：

1. Vector / LSPosed 里启用模块，作用域勾选「超级小爱」
2. 重启小爱（`am force-stop com.miui.voiceassist`）
3. 打开设置页 → 「增强」→ 填端点 / API Key / 模型 → 保存 → 重启小爱

**首次从旧 debug 包升级必须先卸载**：1.0.0 用新的正式签名，`install -r` 会报
`INSTALL_FAILED_UPDATE_INCOMPATIBLE`。卸载会清掉模块配置（MCP 令牌等），需要重设一次。

## 校验

```
sha256  51CD2924151534F3F443B6F31440EBC5712F4A1D6146D31491F8511F0C12077D
证书   CN=Xiaoi Plus, OU=Personal, O=Xiaoi Plus, L=Guangzhou, ST=Guangdong, C=CN
证书 SHA-256  7c9343cd1907522c9c48af580477f7bc781b192c4d6e7eee13434d36bb6d1713
签名方案  APK Signature Scheme v2
```

自检：

```bash
apksigner verify --print-certs xiaoi-plus-1.0.0.apk
sha256sum xiaoi-plus-1.0.0.apk
```

## 签名密钥

| 项 | 位置 |
|---|---|
| 密钥库 | `.secrets/xiaoi-release.jks`（RSA 4096，有效期 10000 天） |
| 口令 | `.secrets/keystore.properties`（`storePassword` / `keyPassword`） |
| 是否入库 | **否**，`.secrets/` 在 `.gitignore` 里 |

两条后果要说清楚：

1. **密钥库丢了就再也发不了「可覆盖安装」的新版本**，用户只能卸载重装、丢配置。
   请自行备份（建议存进 KeePass）。
2. debug 包也用这把钥匙签名，所以 debug ↔ release 可以互相 `install -r`，
   不必每次切构建类型都卸载。

## 验证状态（如实记录）

| 项 | 状态 |
|---|---|
| 单元测试 | ✅ `tests/run.sh` 317 项、`cargo test` 39 项全通过 |
| 签名校验 | ✅ `apksigner verify` 通过（v2 方案，证书指纹与密钥库一致） |
| 功能真机验证 | ✅ 同一份代码以 debug 包在真机逐项验证（证据见 v0.1–v0.4 文档） |
| **release 包真机安装** | ⏳ **未完成**：打包时设备 Wi-Fi adb 掉线。代码与已验证的 debug 包一致，差异只有「签名」与「不含 debug 广播入口」 |

装好后如果发现 release 包行为异常，优先怀疑上面那两处差异（尤其 debug 广播入口在
release 里不存在，不能用 `am broadcast plus.xiaoi.DEBUG_SET_CONFIG` 写配置，
必须在设置页里填）。

## 已知限制

| 项 | 说明 |
|---|---|
| CLI 通道未做 | `submit` / `cli` / `nlp` / `todo_create` 需要同进程 bind 小爱的 `CliCommandService` |
| 设备动作面未做 | 通知 / 打开应用 / 超级岛；上线前必须先补幂等键 |
| 配置写依赖 App 进程 | 8772 relay 随设置页进程存活，App 被回收时写类工具返回 `APP_NOT_RUNNING` |
| 记忆写无文件锁 | 并发写是 last-write-wins |
| 只适配 3 个小爱版本 | 8.2.65.4714 / 8.2.70.8421 / 8.2.81.10409；升级小爱后映射失效会拒绝安装（安全，但功能停摆） |
| `tool_prefix` 语义未确认 | 我们写 `false`，小爱仍按 `服务名__工具名` 调用 |

## 版本约定

- APK：`versionName 1.0.0` / `versionCode 6`（`app/build.gradle.kts`）
- SDK：`sdkVersion 0.2.0`（`gradle.properties`，独立演进；1.0.0 未冻结 SDK API）
- 仓库目录名沿用 `xiaoi-sdk`，产品名是 **小爱plus**

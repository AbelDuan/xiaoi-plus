# 小爱plus 界面

> 2026-12-12 · **UI 与动效一律遵循 `.opencode/skills/md3e/`（Material 3 Expressive）**。
> 本文只写「有哪些页面、数据从哪来」；规范细节（组件白名单、尺寸、动效、检查表）全在 skill 里。

## 页面结构

```
一级（底栏三项，可左右滑动）
├─ 主页   三板块：① 系统信息与核心状态（生效状态 / 当前模型 / 端点 / 能力桥 / 使用第三方模型开关 / 调用量）
│         ② 帮助与反馈（项目主页 / 问题反馈 → GitHub）③ 贡献人员（作者 + 参与贡献 → 仓库首页）
├─ 增强   第三方大模型 · 记忆 · MCP（能力桥）· 用量；「规划中」三项只读
└─ 关于   版本（APK / SDK / Rust 内核 / 端口 / MCP 协议，全部读自各自来源，不写死）、适配列表、导出数据、作者与许可

二级（顶栏返回箭头，无底栏）
├─ 第三方大模型（端点/密钥/模型名/标识/提示词/危险操作）
├─ 记忆（小节浏览 + 追加/整段替换）
├─ MCP（令牌、端口、工具、连接示例）
├─ 日志（自动刷新、清空、运行记录）
└─ 用量（本地 token 计数 / 中转站账本 / 官方估算；三份数分开显示）

右上角（所有页面恒定）：⚙ 设置（root 检测 / 重启小爱） · ↻ 重启超级小爱（需 root，先确认）
```

> 主页已去掉：只读/完整档工具数字卡、工具清单、提示词遥测、Rust 内核行（内核版本只在关于页）。
> 关于页保留 Rust 内核版本作为「扩展信息」。调用量：第三方 = `local`（UsageHook 实采），
> 官方 = `official`（同一挂点按开关分桶；没有真数时回落 `officialDeltaEstimate` 估算）。
> 贡献卡片头像来自 GitHub（`Links.GITHUB_AVATAR`），缓存在 `cacheDir/avatars/`，离线用缓存、失败回落首字母圆标。

## 规范要点（细节见 skill）

- **只用官方组件**：`Scaffold` / `MediumFlexibleTopAppBar`（一级，可折叠）/ `TopAppBar`（二级，固定不折叠）/
  `ShortNavigationBar` / `HorizontalPager` / `Card` / `SegmentedListItem` / `ListItem` / `OutlinedTextField` /
  `Button` / `AlertDialog` / `SnackbarHost` / `LoadingIndicator`。
- **只用语义 token**：`colorScheme.*` / `typography.*` / `shapes.*`；不写 hex、不写 `fontSize`、不手写圆角。
- **动效走 MotionScheme**：一级 ↔ 二级用 shared axis X + `fastSpatialSpec`（约 150–250ms），
  不做整屏缩放；返回手势用 `PredictiveBackHandler`（与转场同一条轴）。
- 官方没有组件的呈现（横幅 / 空态 / 数字卡 / 状态文字 / 键值行）只允许由官方原语组合成
  **pattern**，全项目只有 5 个，不许再加。

## 数据从哪来

设置页跑在模块自己的进程，读不到小爱进程里的 hook 状态、日志环、注入计数。
只读数据全部走**能力桥 HTTP（8771）**——和外部客户端同一套，三处（界面 / curl / 小爱 catalog）
应该永远一致。写配置经**能力桥（8771）**落到小爱侧的 `config.json`（hook 与小爱同 uid，
直接写文件）；设置页进程没起来也不影响写配置。

例外只有两个键：`bridge` / `token`（通道自身的开关与凭据）存在 App 自己的 prefs 里，
从桥里改它们会被拒绝——否则第一次关掉桥就再没人能打开。

**版本只有一个**：`SDK 版本` 直接读 `SdkInfo.VERSION`（与 `gradle.properties` 由测试保证一致）；
Rust 内核版本作为扩展信息只在「关于」页显示（主页不再显示）。

## 已知待收口

| 位置 | 现状 | 计划 |
|---|---|---|
| 令牌两个动作 | `AssistChip` | 换官方 XS `Button` |
| API Key / 令牌 | `OutlinedTextField` + 密码变换 | `OutlinedSecureTextField` |
| 行容器色 | `surfaceContainer`（官方是 `surface`） | 有意覆盖：同色会让 2dp 缝隙看不见 |

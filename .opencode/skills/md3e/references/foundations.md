# M3 基础（配色 / 字号 / 形状 / 高程 / 动效 / 间距）

> 标注约定：**【官方】**= Google 明文写了；**【通行】**= 官方没写但业界普遍；
> **【自定义】**= 本项目自定，**不得**表述为 Google 规范。
> 核对基准：m3.material.io（2026-12）+ Compose Material3 1.5.0（本项目版本）。

## 1. 配色角色

不要自己调色。`ColorScheme` 已经给全这些槽位，深浅色与动态取色（Android 12+）由系统填充。

### 主色系
`primary` / `onPrimary` / `primaryContainer` / `onPrimaryContainer`

### 次色系
`secondary` / `onSecondary` / `secondaryContainer` / `onSecondaryContainer`

### 三级色系
`tertiary` / `onTertiary` / `tertiaryContainer` / `onTertiaryContainer`

### 错误
`error` / `onError` / `errorContainer` / `onErrorContainer`

### 表面与容器（**最常用**）

| 角色 | 用途 |
|---|---|
| `surface` | 页面背景、列表项容器 |
| `onSurface` | 主要文字 |
| `onSurfaceVariant` | 次要文字、图标 |
| `surfaceContainerLowest` … `surfaceContainerHighest` | 卡片/分组卡/输入框等分层容器，从低到高越来越「浮起」 |
| `outline` | 边框 |
| `outlineVariant` | 卡内长列表的分隔线（**列表行之间不用它**，用 2dp 缝隙） |
| `inverseSurface` / `inverseOnSurface` | Snackbar 等反色容器 |

**规律**：容器越「靠前」（弹层 > 卡片 > 页面），用的 `surfaceContainer*` 越高。

### 状态层（State layers）【官方】

| 状态 | 不透明度 |
|---|---|
| hover | 8% |
| **focus** | **10%** |
| **pressed** | **10%** |
| dragged | 16% |
| disabled（内容） | 38% |

Compose 的 `clickable` / `IconButton` 已内建，不要自己加半透明遮罩。
（旧版 skill 曾把 focus/pressed 写成 12%，与官方 10% 不符，已修。）

## 2. 字号阶梯（Compose `MaterialTheme.typography.*`）【官方】

| Token | 字号/行高 | 字重 | 典型用途 |
|---|---|---|---|
| `displayLarge` | 57 / 64 | 400 | 超大数字（极少用） |
| `displayMedium` | 45 / 52 | 400 | — |
| `displaySmall` | 36 / 44 | 400 | **页面级大标题（本项目顶栏标题）** |
| `headlineLarge` | 32 / 40 | 400 | 空态标题（可选） |
| `headlineMedium` | 28 / 36 | 400 | 数字卡里的大数字 |
| `headlineSmall` | 24 / 32 | 400 | 空态标题 / 对话框标题 |
| `titleLarge` | 22 / 28 | 400 | 大区块标题（本项目不用在行上） |
| `titleMedium` | 16 / 24 | 500 | **列表行标题 / 卡片标题** |
| `titleSmall` | 14 / 20 | 500 | **卡外分组小标题** |
| `bodyLarge` | 16 / 24 | 400 | 正文 |
| `bodyMedium` | 14 / 20 | 400 | **说明文字（配合 `onSurfaceVariant`）** |
| `bodySmall` | 12 / 16 | 400 | 辅助说明 |
| `labelLarge` | 14 / 20 | 500 | 按钮文字 |
| `labelMedium` | 12 / 16 | 500 | **底栏文字、芯片文字** |
| `labelSmall` | 11 / 16 | 500 | 角标、时间戳 |

### Emphasized 样式【官方】

M3E 起每个样式还有 **Emphasized 版**（同尺寸、权重更高：display/headline/title/body 用 Medium，
label 用 Bold）。Compose 1.5.0 的 `Typography` 已有全部 15 个：
`displayLargeEmphasized` … `labelSmallEmphasized`。

**要「标题更重」时优先换 Emphasized 样式，而不是给 baseline 样式手写 `fontWeight`。**
（项目里 `Common.kt` 现在还是 `titleMedium + FontWeight.Medium`，效果等价，但语义上应该用 Emphasized。）

**层级规则**：同一张卡里，标题比说明大 1 个档位、颜色用 `onSurface` vs `onSurfaceVariant`，
不要靠加粗大字号堆出来。

## 3. 形状阶梯（`MaterialTheme.shapes.*`）【官方】

官方自 M3E 起是 **10 档**（Compose 1.5.0 起 `Shapes.full` / `Shapes.none` 可覆盖）：

| Token | 圆角 | 用途 |
|---|---|---|
| none | 0 | 贴边容器 |
| extraSmall | 4dp | 小标签、**官方 segmented list 中间行** |
| small | 8dp | 芯片（经典） |
| medium | 12dp | **官方卡片圆角**、Expressive 芯片 |
| large | 16dp | **官方 segmented list 首末行外侧**、提示横幅 |
| largeIncreased | 20dp | 大尺寸控件 |
| extraLarge | 28dp | **本项目分组卡、对话框、底部弹层** |
| extraLargeIncreased | 32dp | 大对话框 |
| extraExtraLarge | 48dp | 大卡片/大面板 |
| full / `CircleShape` | 50% | 按钮、头像、状态点、图标底盘 |

> **注意**：28dp 是「`extraLarge`」这一档的官方值，但**「分组卡用 28dp」是本项目选择**
> （官方卡片默认 12dp）。对话框用 28dp 才是官方明文。

## 4. 高程与色调

- M3 **不用重阴影**表达层级，用**表面色调**（`surfaceContainer*`）+ 极轻阴影。
- 卡片默认 `elevation = 0`，靠容器色区分；需要浮起时 `tonalElevation` 1–3dp。
- 官方 filled card 容器色是 `surfaceContainerHighest`；本项目分组卡用 `surfaceContainer`
  属【自定义】（让卡片比页面「浮」一点点但不到白）。
- 顶栏在内容滚动到其下方时换 `scrolledContainerColor`（Compose：
  `TopAppBarDefaults.pinnedScrollBehavior()` + `nestedScroll`）。

## 5. 动效【官方】

时长阶梯（`MotionScheme` 里有这些曲线，不要手写 `tween`）：

| 档位 | 值 | 用途 |
|---|---|---|
| short1–4 | 50 / 100 / 150 / 200ms | 小控件反馈 |
| medium1–4 | 250 / 300 / 350 / 400ms | 常规转场 |
| long1–4 | 450 / 500 / 550 / 600ms | 大范围转场 |
| extra-long1–4 | 700 / 800 / 900 / 1000ms | 环境动效（无用户输入驱动） |

- 本项目的主题用 `MaterialExpressiveTheme` + `MotionScheme.expressive()`：展开/收起带弹性。
- 页面切换：一级 → 二级用默认进入/返回过渡，不做花式转场。
- **自造规则**（旧版写成「超过 400ms 会觉得卡」）：应为「**用户触发**的转场超过 600ms 显得拖；
  700–1000ms 只用于 ambient 动效」。

## 6. 间距

### 官方的间距系统【官方】

官方口径是 **spacing scale**，基准 `space100 = 8dp`，低端另有 2 / 4 / 6 的补充值
（`space25=2`、`space50=4`、`space75=6`、`space125=10`、`space150=12`、`space200=16` …）。
「4dp 栅格」不是官方术语（本项目实际用的值都落在这个 scale 上，所以不算错，只是叫法不对）。

**没有「页面边距下限 16dp」这种官方条文**（旧版 skill 写错了）。官方只说
「Material 只定义最推荐的间距单位值」，页面边距按断点取 spacing token。

### 本项目取值【自定义】

| 位置 | 值 |
|---|---|
| 页面左右边距 | **20dp**（项目对齐参考稿取的值，不是官方下限） |
| 卡片内边距 | 16–20dp（本项目分组卡 20dp） |
| 列表行内边距 | **20dp 横 / 16dp 竖**（官方 expressive list 是 16/10，见 components.md） |
| 行内图标与文字之间 | 16dp |
| 同一卡组内缝隙 | **2dp**（与官方 `SegmentedGap` 一致） |
| 卡组 / 单卡之间 | 12dp（官方要求卡片之间 ≤8dp，本项目取 12dp 属自定义） |
| 卡外小标题上方 | 12dp，下方 2dp |
| 图标尺寸 | 列表/行卡片 24dp（官方 expressive list 为 20dp）；空态圆盘 96dp |

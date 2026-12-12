# M3 基础（配色 / 字号 / 形状 / 高程 / 动效）

## 1. 配色角色

不要自己调色。Compose 的 `ColorScheme` 已经给全了下面这些槽位，深浅色与动态取色
（Android 12+）由系统填充。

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
| `surface` | 页面背景 |
| `onSurface` | 主要文字 |
| `onSurfaceVariant` | 次要文字、图标 |
| `surfaceContainerLowest` … `surfaceContainerHighest` | 卡片/分组卡/输入框等分层容器，从低到高越来越「浮起」 |
| `outline` | 边框 |
| `outlineVariant` | **分割线**（列表里那条细线就用它） |
| `inverseSurface` / `inverseOnSurface` | Snackbar 等反色容器 |

**规律**：容器越「靠前」（弹层 > 卡片 > 页面），用的 `surfaceContainer*` 越高。

### 状态层（State layers）
悬停/按下/拖拽的叠加浓度：hover 8%、focus 12%、pressed 12%、dragged 16%。
Compose 的 `clickable` / `IconButton` 已内建，不要自己加半透明遮罩。

## 2. 字号阶梯（Compose `MaterialTheme.typography.*`）

| Token | 字号/行高 | 字重 | 典型用途 |
|---|---|---|---|
| `displayLarge` | 57 / 64 | 400 | 超大数字（极少用） |
| `displayMedium` | 45 / 52 | 400 | — |
| `displaySmall` | 36 / 44 | 400 | **页面级大标题（本项目的顶栏标题）** |
| `headlineLarge` | 32 / 40 | 400 | 空态标题（可选） |
| `headlineMedium` | 28 / 36 | 400 | 数字卡里的大数字 |
| `headlineSmall` | 24 / 32 | 400 | 空态标题 |
| `titleLarge` | 22 / 28 | 400 | 大区块标题 |
| `titleMedium` | 16 / 24 | **500** | **列表行标题 / 卡片标题** |
| `titleSmall` | 14 / 20 | 500 | **卡外分组小标题** |
| `bodyLarge` | 16 / 24 | 400 | 正文 |
| `bodyMedium` | 14 / 20 | 400 | **说明文字（配合 `onSurfaceVariant`）** |
| `bodySmall` | 12 / 16 | 400 | 辅助说明、日志正文 |
| `labelLarge` | 14 / 20 | 500 | 按钮文字 |
| `labelMedium` | 12 / 16 | 500 | **底栏文字、芯片文字** |
| `labelSmall` | 11 / 16 | 500 | 角标、时间戳 |

**层级规则**：同一张卡里，标题比说明大 1 个档位、颜色用
`onSurface` vs `onSurfaceVariant`，不要靠加粗大字号堆出来。

## 3. 形状阶梯（`MaterialTheme.shapes.*`）

| Token | 圆角 | 用途 |
|---|---|---|
| `extraSmall` | 4dp | 小标签 |
| `small` | 8dp | 芯片 |
| `medium` | 12dp | 输入框、普通卡片 |
| `large` | 16dp | 提示横幅、FAB |
| `extraLarge` | 28dp | **分组卡、对话框、底部弹层** |
| `CircleShape` | 50% | 头像、状态点、图标底盘 |

本项目的分组卡一律 `shapes.extraLarge`（28dp），与系统设置页一致。

## 4. 高程与色调

- M3 **不用重阴影**表达层级，用**表面色调**（`surfaceContainer*`）+ 极轻阴影。
- 卡片默认 `elevation = 0`，靠容器色区分；需要浮起时 `tonalElevation` 1–3dp。
- 顶栏在内容滚动到其下方时换 `scrolledContainerColor`（Compose：
  `TopAppBarDefaults.pinnedScrollBehavior()` + `nestedScroll`）。

## 5. 动效

- 时长：短 50–200ms、中 250–400ms（`MotionScheme` 里有这些曲线）。
- 本项目的主题用 `MaterialExpressiveTheme` + `MotionScheme.expressive()`：
  展开/收起带弹性，不要自己写 `tween`。
- 页面切换：一级 → 二级用默认的进入/返回过渡即可，不做花式转场。

## 6. 间距栅格

| 位置 | 值 |
|---|---|
| 页面左右边距 | **20dp**（M3 下限 16dp，本项目对齐参考稿取 20） |
| 卡片内边距 | 16–20dp |
| 列表行上下内边距 | 14–18dp（本项目定版 16dp） |
| 行内图标与文字之间 | 16dp |
| 卡片与卡片之间 | 同一卡组 2dp；卡组/单卡之间 12dp |
| 卡外小标题上方 | 12dp，下方 4dp |
| 图标尺寸 | 24dp（列表）/ 28–40dp（强调）/ 96dp（空态圆盘） |

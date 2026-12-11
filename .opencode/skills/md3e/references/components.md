# M3 组件规格与 Compose 落地

## 顶栏 Top app bar

| 变体 | 高度 | 结构 | 什么时候用 |
|---|---|---|---|
| small | 64dp | 一行：标题（`titleLarge`）+ 左侧导航图标 + 右侧动作 | 内容页、频繁滚动页（本项目**标签页**用这个 + 大标题） |
| medium | 112dp | 两行：动作行 + 标题（`headlineSmall`） | — |
| large | 152dp | 两行：动作行 + 标题（`headlineMedium`） | 首页/顶层页，且**必须有左侧导航图标** |

**坑**：`LargeTopAppBar` 的第一行是放导航图标的。没有导航图标时那一行会空着，
看起来像断了一截。本项目没有抽屉，所以用单行 `TopAppBar` + 大标题，
或 `TopAppBar` + `scrollBehavior`。

```kotlin
val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
Scaffold(
    modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
    topBar = {
        TopAppBar(
            title = { Text("主页", style = MaterialTheme.typography.displaySmall) },
            actions = { IconButton(onClick = refresh) { Icon(Icons.Filled.Refresh, "刷新") } },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.surface,
                scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
            ),
            scrollBehavior = scrollBehavior,
        )
    },
)
```

## 底栏 Navigation bar

- 3–5 个目的地，**不要超过 5**
- 每项：图标 24dp + 文字 `labelMedium`；选中项有胶囊指示器
- 高度 80dp（含系统手势区由 insets 处理）
- Expressive 版本：`ShortNavigationBar` + `ShortNavigationBarItem`
  （胶囊包住图标，文字在下方；不要自己画胶囊）

```kotlin
ShortNavigationBar {
    Dest.entries.forEach { d ->
        ShortNavigationBarItem(
            selected = d == dest,
            onClick = { dest = d },
            icon = { Icon(d.icon, contentDescription = d.label) },
            label = { Text(d.label) },
        )
    }
}
```

## 卡片 Card

三种：`filled`（默认，`surfaceContainerHighest`）、`elevated`、`outlined`。
本项目用 **filled + `surfaceContainer*`**，圆角 `shapes.extraLarge`。

尺寸：
- 内容内边距 16dp（密集列表可以只给行内边距，卡片本身 padding 0）
- 卡片之间 8–12dp
- 卡片宽度 = 屏宽 − 32dp（左右各 16dp）

## 行卡片（分段圆角）

**一行一张卡；相接的边小圆角（6dp）、缝隙 2dp；首行顶边与末行底边大圆角（28dp）。**

| 位置 | 上 | 下 |
|---|---|---|
| 首行 | 28 | 6 |
| 中间 | 6 | 6 |
| 末行 | 6 | 28 |
| 单行 | 28 | 28 |

| 项 | 值 |
|---|---|
| 内边距 | 20dp 横 / 16dp 竖 |
| 行间 | 2dp |
| 图标 | 24dp `onSurfaceVariant` |
| 标题 | `titleMedium`(16) + Medium |
| 说明 | `bodyMedium`(14) + `onSurfaceVariant` |
| 底 | `surfaceContainer` |

> `ListItem` 默认给不透明 `surface` 底色，放进卡片会画出深色方块；本项目自己用 `Row` 拼。
## Switch

- 轨道 52×32dp，滑块 24dp（选中 28dp）
- 语义色：选中 `primary`，未选 `surfaceContainerHighest` + `outline`
- 触控区域 48dp 高（Compose 的 `Switch` 已处理）
- **必须配文字**：只放开关不配说明，等于让人猜

## 按钮 Button

| 类型 | 高度 | 圆角 | 用途 |
|---|---|---|---|
| `Button`（filled） | 40dp | 全圆角 | 页面主操作 |
| `FilledTonalButton` | 40dp | 全圆角 | 次要操作 |
| `OutlinedButton` | 40dp | 全圆角 | 备选操作 |
| `TextButton` | 40dp | 全圆角 | 对话框按钮 |
| `AssistChip` / `FilterChip` | 32dp | 全圆角 | 快速筛选、小动作 |

危险操作用 `error` / `onError` 作容器与内容色，**不要**和主按钮抢位置。

## 对话框 / Snackbar

- 对话框：圆角 `shapes.extraLarge`（28dp），最小宽 280dp，标题 `headlineSmall`，
  正文 `bodyMedium`，按钮在右下（`TextButton`）
- Snackbar：`inverseSurface` 底 + `inverseOnSurface` 文字，4dp 圆角

## 输入框 TextField

- 两种：`OutlinedTextField`（本项目用它，边界清楚）/ `TextField`（filled）
- 单行高度 56dp；标签在边框上（outlined）
- 错误用 `isError` + `supportingText` 说明原因，不要只变红

## 图标

- 尺寸 24dp（列表/动作）、28–40dp（强调）、96dp 圆盘（空态）
- 颜色 `onSurfaceVariant`（弱）/ `primary`（强调）/ `error`（告警）
- 只引 `material-icons-core`（约 1 MB）；`-extended` 是几十 MB，不值得

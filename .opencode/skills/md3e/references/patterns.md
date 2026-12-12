# M3E 页面结构模式

## 1. 标准页面骨架

```kotlin
Scaffold(
    modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
    topBar = { /* 单行 TopAppBar + displaySmall 标题 */ },
    bottomBar = { /* 一级页才有 ShortNavigationBar */ },
    snackbarHost = { SnackbarHost(snackbar) },
) { padding ->
    Column(
        modifier = Modifier
            .padding(padding)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) { /* 行卡片组 */ }
}
```

- 内容列左右 20dp，**不要**再给卡片额外 margin
- 同一个卡组内部：`Column(spacedBy(2.dp))`，**2dp 缝隙**
- 卡组与卡组（含单卡）之间：12dp
- 分组之间靠 `SectionLabel` 的上下内边距隔开，不再额外加 Spacer
- 页面底部留 16dp

## 2. 列表 = 分段圆角的行卡片

同一板块的行**各自是一张卡**，但**相接的边用小圆角、缝隙 2dp**，只有首行顶边与
末行底边是大圆角——「一整块被切成几片」。

```
个性化                       ← SectionLabel（卡外）
┌──────────────────────┐  ← 28
│ 🎨  主题设置      ›   │
│     更改应用主题       │  ← 6
└──────────────────────┘
      ↕ 2dp
┌──────────────────────┐  ← 6
│ 📦  安装器设置    ›   │
│     更改安装器的全局设置 │  ← 6
└──────────────────────┘
```

| 位置 | 上圆角 | 下圆角 |
|---|---|---|
| 首行 | 28 | 6 |
| 中间 | 6 | 6 |
| 末行 | 6 | 28 |
| 单行 | 28 | 28 |

行内：20dp 横 / 16dp 竖内边距；图标 24dp；标题 `titleMedium`(16) + Medium；
说明 `bodyMedium`(14) + `onSurfaceVariant`；尾部箭头或开关。

**不要**把多行合并成一张卡再用分割线（那是经典 M3，不是 Expressive）；
也**不要**每行都用 28dp 圆角 + 8dp 缝隙（那样的行看起来互不相干）。
## 3. 带开关的功能行

```kotlin
SwitchEntryCard(
    icon = Icons.Filled.Star,
    title = "第三方大模型",
    subtitle = "deepseek-chat · api.deepseek.com",
    checked = cfg.enabled,
    onCheckedChange = { /* 只切开关 */ },
    onOpen = { /* 开关左侧整行 → 二级页 */ },
)
```

一行同时承担开关与入口。**不要**拆成两行（开关一行、入口一行）。

## 4. 信息行（标题在上，值在下）

```kotlin
InfoCard(pos = rowPos(0, 2), title = "能力桥端口", value = "8771")
```

- 标题 `titleMedium`(16) + Medium
- 值 `bodyMedium`(14) + `onSurfaceVariant`
- 信息行也是行卡片，所以**必须传 `RowPos`**，不然圆角不对
- 值可能很长（模型名、包名），**必须允许换行**，所以不能做成左右分栏

## 5. 状态横幅

一眼能看出「好了没有」：

- 正常：`secondaryContainer` 底
- 异常：**中性底（`surfaceContainerHighest`）+ error 色的图标与标题**

```
┌────────────────────────────────────┐
│ ⚠  模型重定向未安装                  │
│    配置未启用、版本不适配，或内核不可用  │
└────────────────────────────────────┘
```

异常态**不要**铺满 `errorContainer`：整块红会压过页面其它信息。

## 6. 数字卡

两列等宽 `weight(1f)`，中间 12dp；数字 `headlineMedium` + `primary`，
标签 `bodyMedium` + `onSurfaceVariant`。

## 7. 空态

`EmptyState`：96dp 圆盘（`surfaceContainerHighest`）+ 40dp 图标 +
`headlineSmall` 标题 + `bodyMedium` 说明（`onSurfaceVariant`）+ 可选动作按钮。

- **整页空态**：数据源不可达、整页没有可信内容
- **行内说明**：只有某一项读不到（一行灰字）

## 8. 二级页（表单）

- 顶栏：`TopAppBar` + 返回箭头，**无底栏**
- 表单允许更密的卡片（一张卡里放一组字段），但字段组标题字号与行卡片一致
- 底部一个全宽主按钮；危险操作单独一张卡垫底
- 系统返回键回一级（`BackHandler`）

## 9. Do / Don't

| ✅ Do | ❌ Don't |
|---|---|
| 一行一张卡 + 分段圆角（首尾 28 / 相接 6 / 缝隙 2dp） | 一张卡塞多行 + 分割线；或每行 28dp 圆角 + 8dp 缝隙 |
| 行标题 `titleMedium`(16) + Medium | 行标题 `titleLarge`(22)（行高被撑到 90+，说明被挤掉） |
| 标题在上、值在下 | 左标签右数值（长值会挤爆） |
| 用 `surfaceContainer` 分层 | 纯黑/纯白卡片 |
| 异常：中性底 + error 图标 | 整屏通红 |
| 分组标题放卡外 | 把标题塞进卡片第一行 |
| 开关 + 行点击并存 | 开关和入口拆成两行 |
| 图标统一 24dp | 18/20/22dp 混用 |
| 间距都是 4 的倍数 | 随手 10dp、14dp |

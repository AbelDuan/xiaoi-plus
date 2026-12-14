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
- 同一个卡组：`RowGroup { … }`（内部就是 `spacedBy(ListItemDefaults.SegmentedGap)`，2dp）
- 卡组与卡组（含单卡）之间：12dp
- 分组之间靠 `SectionLabel` 的上下内边距隔开，不再额外加 Spacer
- 页面底部留 16dp

## 2. 列表 = 官方 segmented list

同一板块的行是**一个个 `SegmentedListItem`**：相接边 4dp、缝隙 2dp，只有首行顶边与
末行底边是 16dp——「一整块被切成几片」。

```
个性化                       ← SectionLabel（卡外）
┌──────────────────────┐  ← 16
│ 🎨  主题设置      ›   │
│     更改应用主题       │  ← 4
└──────────────────────┘
      ↕ 2dp（SegmentedGap）
┌──────────────────────┐  ← 4
│ 📦  安装器设置    ›   │
│     更改安装器的全局设置 │  ← 4
└──────────────────────┘
```

| 位置 | 上圆角 | 下圆角 |
|---|---|---|
| 首行 | 16 | 4 |
| 中间 | 4 | 4 |
| 末行 | 4 | 16 |
| 单行 | 16 | 16 |

行内：官方 `ContentPadding`（16dp 横 / 10dp 竖）；图标 24dp；标题 `titleMedium`(16) + Medium；
说明 `bodyMedium`(14) + `onSurfaceVariant`；尾部箭头或开关。

**不要**把多行合并成一张卡再用分割线；也**不要**手写 `RoundedCornerShape` 自己算圆角。
圆角一律交给 `ListItemDefaults.segmentedShapes(index, count)`，缝隙交给 `SegmentedGap`，
按压/选中时的形状变形也是组件自带的好处。
## 3. 带开关的功能行

```kotlin
SwitchEntryCard(
    index = 0,
    count = 3,
    icon = Icons.Filled.Star,
    title = "第三方大模型",
    subtitle = "deepseek-chat · api.deepseek.com",
    checked = cfg.enabled,
    onCheckedChange = { /* 只切开关 */ },
    onOpen = { /* 其余整行 → 二级页 */ },
)
```

一行同时承担开关与入口。**不要**拆成两行（开关一行、入口一行）。

实现：`trailingContent = Row { Switch(…); Icon(KeyboardArrowRight, 20dp) }`，`onClick` 给整行。
- `Switch` 自带点击处理，点开关不会冒泡成跳转；
- **箭头不能省**：只给开关时，用户看不出「点文字区能进二级页」（实测反馈「点了没反应」）；
  只给箭头又变成必须进二级页才能开关。两个都给才符合这行的双动作语义。
- 顺序是「开关 → 箭头」，箭头贴最右：点箭头等于点整行。

## 4. 信息行（标题在上，值在下）

```kotlin
InfoCard(index = 0, count = 2, title = "MCP 端口", value = "8771")
```

- 标题 `titleMedium`(16) + Medium
- 值 `bodyMedium`(14) + `onSurfaceVariant`
- 信息行也是 `SegmentedListItem`，所以**必须传 `index` / `count`**，不然圆角不对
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

**页级**异常态不要铺满 `errorContainer`：整块红会压过页面其它信息。
但**行内一句话提醒**（`InfoBanner(warn = true)`）用 `errorContainer` 是可以的——
小块红有警示作用且不抢版面。两者的分界是「占多少屏」，不是「是不是错误」。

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
| 一行一个 `SegmentedListItem` + `SegmentedGap`（16/4/2dp） | 一张卡塞多行 + 分割线；或手写圆角自己算 |
| 行标题 `titleMedium`(16) + Medium | 行标题 `titleLarge`(22)（行高被撑到 90+，说明被挤掉） |
| 标题在上、值在下 | 左标签右数值（长值会挤爆） |
| 用 `surfaceContainer` 分层 | 纯黑/纯白卡片 |
| 异常：中性底 + error 图标 | 整屏通红 |
| 分组标题放卡外 | 把标题塞进卡片第一行 |
| 开关 + 行点击并存 | 开关和入口拆成两行 |
| 图标统一 24dp | 18/20/22dp 混用 |
| 间距落在 M3 spacing scale（2/4/6/8/10/12/16…） | 随手 14dp、18dp 这种不在 scale 上的值 |
| 关键路径用官方组件（`SegmentedListItem`） | 手写一遍圆角再宣称「和官方一样」 |

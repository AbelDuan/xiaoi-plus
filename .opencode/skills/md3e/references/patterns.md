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
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) { /* 行卡片 */ }
}
```

- 内容列左右 20dp，**不要**再给卡片额外 margin
- 行与行 8dp（`spacedBy(8.dp)`）
- 分组之间靠 `SectionLabel` 的上下内边距隔开，不再额外加 Spacer
- 页面底部留 16dp

## 2. 列表 = 一行一张卡（**Expressive 的关键**）

```
个性化                       ← SectionLabel：titleSmall + onSurfaceVariant，卡外
┌──────────────────────────┐
│ 🎨  主题设置          ›   │   ← 独立卡片，92dp
│     更改应用主题           │
└──────────────────────────┘
         ↕ 8dp
┌──────────────────────────┐
│ 📦  安装器设置        ›   │
│     更改安装器的全局设置    │
└──────────────────────────┘
```

**不要**把多行塞进一张卡再用分割线分区——那是经典 M3 列表的做法；
Expressive 用间隔表达「这些是并列但独立的项」。

规格见 `SKILL.md` 的「一行的规格」表。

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
InfoCard(title = "能力桥端口", value = "8771")
```

- 标题 `titleLarge` + SemiBold
- 值 `bodyLarge` + `onSurfaceVariant`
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
| 一行一张卡 + 8dp 间隔 | 一张卡塞多行 + 分割线 |
| 行标题 `titleLarge`(22) | 行标题 `titleMedium`(16)（显得小气） |
| 标题在上、值在下 | 左标签右数值（长值会挤爆） |
| 用 `surfaceContainer` 分层 | 纯黑/纯白卡片 |
| 异常：中性底 + error 图标 | 整屏通红 |
| 分组标题放卡外 | 把标题塞进卡片第一行 |
| 开关 + 行点击并存 | 开关和入口拆成两行 |
| 图标统一 24dp | 18/20/22dp 混用 |
| 间距都是 4 的倍数 | 随手 10dp、14dp |

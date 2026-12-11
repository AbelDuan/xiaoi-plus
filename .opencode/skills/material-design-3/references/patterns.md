# M3 页面结构模式

## 1. 标准页面骨架

```kotlin
Scaffold(
    modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
    topBar = { /* 见 components.md 的顶栏 */ },
    bottomBar = { /* 一级页才放底栏；二级页不放 */ },
    snackbarHost = { SnackbarHost(snackbar) },
) { padding ->
    Column(
        modifier = Modifier
            .padding(padding)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        // 分组
    }
}
```

要点：
- 内容列左右 16dp，**不要**再给卡片加左右 margin（会变成 32dp）
- 分组之间用 `SectionLabel` 的上下内边距隔开，不用额外 Spacer
- 页面底部留 16dp，避免最后一张卡贴住底栏

## 2. 分组列表（本项目最常用）

```kotlin
SectionLabel("设备信息")
GroupedCard {
    InfoRow("能力桥端口", "8771")
    GroupDivider()            // 左侧缩进对齐文字
    InfoRow("Rust 内核", "0.2.0")
}
```

- `SectionLabel`：`titleSmall` + `onSurfaceVariant`，上 12dp / 下 4dp
- `GroupedCard`：`Card` + `shapes.extraLarge` + `surfaceContainerLow`
- 行：`Row` + 左右 20dp / 上下 14–16dp
- 分割线：`HorizontalDivider(color = outlineVariant)`，**左侧缩进**

## 3. 带开关的功能行（一级页）

```kotlin
SwitchEntry(
    icon = Icons.Filled.Star,
    title = "第三方大模型",
    subtitle = "deepseek-chat · api.deepseek.com",
    checked = cfg.enabled,
    onCheckedChange = { /* 只切开关 */ },
    onOpen = { /* 开关左侧的点按区 → 二级页 */ },
)
```

一行同时承担两件事：开关管开关，行管进入。**不要**拆成两行（一行开关、一行入口），
那会让一级页变长、状态和入口分离。

## 4. 状态横幅

一眼能看出「好了没有」的卡片：`secondaryContainer`（正常）或
`surfaceContainerHighest` + `error` 图标与标题（异常）。

```
┌────────────────────────────────────┐
│ ⚠  模型重定向未安装                  │
│    配置未启用、版本不适配，或内核不可用  │
└────────────────────────────────────┘
```

异常态**不要**铺满 `errorContainer`：整块红会压过页面其它信息，用户反而看不清。
参考系统设置页：中性底 + error 色的图标与标题足够。

## 5. 数字卡

两列等宽，`weight(1f)`，中间 12dp：

```
┌──────────┐ ┌──────────┐
│    5     │ │    7     │   ← headlineMedium + primary
│ 只读档工具│ │ 完整档工具│   ← bodyMedium + onSurfaceVariant
└──────────┘ └──────────┘
```

## 6. 空态

`EmptyState`：96dp 圆盘（`surfaceContainerHighest`）+ 40dp 图标 + `headlineSmall`
标题 + `bodyMedium` 说明（`onSurfaceVariant`）+ 可选动作按钮。整块垂直居中。

**什么时候用整页空态**：数据源不可达、页面里没有任何可信内容。
**什么时候用行内说明**：卡片内某一项读不到（一行灰字即可）。

## 7. 二级页（表单）

- 顶栏：`TopAppBar` + 返回箭头 + 标题；**底栏不显示**
- 内容：每个字段组一张 `SectionCard`，字段之间 12dp
- 底部：一个全宽主按钮（保存），危险操作单独一张卡垫底
- 系统返回键要能回一级（`BackHandler`）

## 8. Do / Don't

| ✅ Do | ❌ Don't |
|---|---|
| 用 `MaterialTheme.typography.*` | 手写 `fontSize = 17.sp` |
| 用 `surfaceContainer*` 分层 | 用纯黑/纯白卡片 |
| 一张卡装一组行 + 细分割线 | 每行一张小卡（视觉碎片化） |
| 异常用中性底 + error 图标 | 整屏通红 |
| 分组标题放卡外 | 把标题塞进卡片第一行 |
| 开关 + 行点击并存 | 开关和入口拆成两行 |
| 图标 24dp | 图标 18/20/22dp 混用 |
| 分割线对齐文字 | 分割线整宽切断图标列 |

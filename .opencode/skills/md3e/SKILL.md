---
name: Material Design 3 Expressive
description: Google Material 3 Expressive（M3E）规范速查与本项目落地清单，已对照 Google 官方文档与 Compose Material3 1.5.0 核对。写或改 app 模块 Compose 界面时使用：行卡片规格（本项目自定义 28/6/2dp，官方 SegmentedListItem 为 16/4/2dp）、配色角色、字号阶梯、形状 10 档、间距 scale、组件（顶栏/短导航栏/卡片/列表/开关/对话框）与 experimental API 清单、页面结构与提交前检查表。
---

# Material Design 3 Expressive（项目级）

本项目设置页按 **M3 Expressive** 实现。官方 expressive list 有 standard / segmented 两种 style：

> **本项目用 segmented：同一板块内部的行用「缝隙 + 分段圆角」分区，而不是用分割线。**
> 结构来自官方，**圆角数值（28/6）是本项目自选**，官方默认是 16/4——见下方对照表。

**标注纪律**：本 skill 里凡是官方没写、由项目选定的值，都标【自定义】。
对外不要说「Google 规定行卡片首尾 28dp」。

## 什么时候加载

- 新增或修改 `app/src/main/java/plus/xiaoi/module/ui/**` 里的任何界面
- 用户说「UI 不规范」「不像 MD3 / 不像参考稿」
- 需要判断某个尺寸/字号/颜色/组件该用哪个 token

## 铁律

1. **只用语义 token**：`MaterialTheme.colorScheme.*` / `typography.*` / `shapes.*`。
   不写 hex、不写 `fontSize = 17.sp`、不写 `RoundedCornerShape(20.dp)`。
2. **列表行 = 一张卡**：相接边 6dp、缝隙 2dp、首尾外边 28dp【自定义】。不用分割线。
3. **行内排版是「标题在上、值在下」**，不是左标签右数值。
4. **间距取 M3 spacing scale**（`space100 = 8dp`，低端 2/4/6 可用）；页面左右 **20dp**【自定义取值】。
   没有「M3 下限 16dp」这条官方规定。
5. **最小触控 48×48dp**。
6. **一页一个主操作**；危险操作用 `error` 语义色，永不做成最显眼的按钮。
7. **实验性 API 必须 `@OptIn`**：`LoadingIndicator`、`ContainedLoadingIndicator`、`MaterialShapes`
   在 1.5.0 **仍是** `@ExperimentalMaterial3ExpressiveApi`；其余 Expressive 组件已 stable。

## 一行的规格（本项目定版）

行仍是**独立的卡**，但**相接的边用小圆角、缝隙 2dp**；只有板块首行的顶边与末行的
底边是大圆角。视觉上是「一整块被切成几片」，不是「一堆散开的卡」。

```
┌──────────────────┐  ← 28dp（首行顶）
│ 首行              │
└──────────────────┘  ← 6dp
      ↕ 2dp
┌──────────────────┐  ← 6dp
│ 中间行            │
└──────────────────┘  ← 6dp
      ↕ 2dp
┌──────────────────┐  ← 6dp
│ 末行              │
└──────────────────┘  ← 28dp（末行底）
```

| 位置 | 上圆角（本项目） | 下圆角（本项目） | 官方 `segmentedShapes` |
|---|---|---|---|
| 首行 | 28dp | 6dp | 16dp / 4dp |
| 中间行 | 6dp | 6dp | 4dp / 4dp |
| 末行 | 6dp | 28dp | 4dp / 16dp |
| 只有一行 | 28dp | 28dp | 16dp / 16dp |
| 选中态 | — | — | 16dp |

| 项 | 本项目 | 官方 SegmentedListItem |
|---|---|---|
| 行内边距 | 20dp 横 / 16dp 竖 | 16dp 横 / 10dp 竖 |
| 行与行间隔 | **2dp** | `SegmentedGap` = 2dp |
| 行高 | 内容决定（~56–76dp） | 56 / 72 / 88dp |
| 图标 | 24dp，`onSurfaceVariant` | expressive 变体 20dp |
| 图标与文字间距 | 16dp | 16dp |
| 标题 | **`titleMedium`（16sp）** + Medium | `bodyLarge`（16sp） |
| 说明/值 | **`bodyMedium`（14sp）** + `onSurfaceVariant` | `bodyMedium` + `onSurfaceVariant` |
| 标题与说明间距 | 2dp | 2dp |
| 尾部 | `KeyboardArrowRight`（24dp）或 `Switch` | 同上 |
| 底色 | `surfaceContainer` | `surface` |
| 交互形状 | 不变形 | pressed/focused/dragged/selected → 16dp |

带开关的行：**开关自己消费点击，开关左侧整行可点进二级页。**

代码里用 `RowPos{Only,First,Middle,Last}` + `rowPos(index, count)` 计算，
不要手写每行的圆角。

> **官方有现成组件**：`SegmentedListItem(shapes = ListItemDefaults.segmentedShapes(index, count))`
> + `Arrangement.spacedBy(ListItemDefaults.SegmentedGap)`（material3 1.5.0，stable）。
> 新写列表优先考虑它；现有界面可继续用 `RowPos`，但要清楚代价是**没有交互形状变形**。

## 文件索引

| 文件 | 内容 |
|---|---|
| `references/foundations.md` | 配色角色、字号阶梯、形状阶梯、高程/色调、状态层、动效、间距 |
| `references/components.md` | 顶栏、短导航栏、卡片、**行卡片**、开关、按钮、对话框、Snackbar、输入框 |
| `references/patterns.md` | 页面骨架、行卡片列表、状态横幅、数字卡、空态、二级页表单、Do/Don't |
| `references/expressive.md` | M3E 的原则、可用组件、红线、与参考稿的关系 |
| `references/checklist.md` | 提交前逐项检查表 |

## 本项目既定结构

- 一级：**主页 / 增强 / 关于**，底栏 `ShortNavigationBar`（Expressive）
- 二级：从「增强」的行点进去（模型参数 / 记忆 / MCP），顶栏带返回箭头、**无底栏**
- 列表一律「卡外小标题 + 分段圆角的行卡片组（缝隙 2dp）」
- 详情页是表单，允许更密的卡片分组；但字段组标题字号要与行卡片对齐

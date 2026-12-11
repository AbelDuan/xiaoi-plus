---
name: Material Design 3
description: Google Material Design 3（Material 3 / M3 Expressive）规范速查与 Compose 落地清单。写或改 app 模块的 Compose 界面时使用：配色角色、字号阶梯、形状、间距、组件规格（顶栏/导航栏/卡片/列表/开关/对话框）、页面结构与 review checklist。
---

# Material Design 3（项目级）

本项目的设置页是 Android 原生风格，必须按 M3 规范实现，不允许自创间距/字号/颜色。

## 什么时候加载

- 新增或修改 `app/src/main/java/plus/xiaoi/module/ui/**` 里的任何界面
- 用户说「UI 不规范」「不像 MD3」「跟参考图不像」
- 需要判断某个尺寸/颜色/组件该用哪个 token

## 使用铁律

1. **只用语义 token**：颜色用 `MaterialTheme.colorScheme.*`，字号用
   `MaterialTheme.typography.*`，圆角用 `MaterialTheme.shapes.*`。
   **不写 hex、不写 `fontSize = 17.sp`、不写 `RoundedCornerShape(20.dp)`。**
2. **4dp 栅格**：所有间距是 4 的倍数；页面左右边距 16dp，卡片内边距 16–20dp。
3. **最小触控 48×48dp**：`IconButton` 已经是 48；自绘的点击区域要显式保证。
4. **层级靠字号+字重+颜色**，不靠边框和阴影堆叠。
5. **一个页面一个主操作**：危险操作用 `error` 语义色，且永不做成最显眼的按钮。

## 文件索引

| 文件 | 内容 |
|---|---|
| `references/foundations.md` | 配色角色、字号阶梯、形状阶梯、高程/色调、状态层、动效 |
| `references/components.md` | 本项目用到的组件规格与 Compose API（顶栏/导航栏/卡片/列表/开关/芯片/对话框/Snackbar） |
| `references/patterns.md` | 页面骨架、分组列表（卡+分割线）、行 anatomy、数字卡、空态、表单 |
| `references/expressive.md` | Material 3 Expressive：原则、可用组件、红线 |
| `references/checklist.md` | 提交前的逐项检查表 |

## 本项目的既定结构（不要随意改）

- 一级：**主页 / 增强 / 关于** 三个标签，底栏是 `ShortNavigationBar`（Expressive）
- 二级：从「增强」的行点进去的详情页，顶栏带返回箭头、**不显示底栏**
- 列表一律「卡外小标题 + 一张分组卡 + 行间细分割线」
- 行 anatomy：`24dp 图标` + `标题/说明` + `右箭头 或 开关`；带开关时**开关左侧整行可点进二级页**

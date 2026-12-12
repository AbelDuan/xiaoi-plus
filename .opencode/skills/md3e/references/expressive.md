# Material 3 Expressive

> 「Introducing Material 3 Expressive」的要点，以及本项目实际用到的那几条。

M3 Expressive 不是新主题，而是 M3 的**表现力加强版**：同样的组件、同样的语义色，
但允许更明确的层级、更圆润的形状、更有弹性的动效。目标是在「一眼看懂」之上再加
「一眼记住」。

## 四条被广泛引用的原则

1. **强调（Emphasis）**：页面上要有明确的视觉主角。层级靠字号跳跃与颜色，不靠堆边框。
2. **弹性（Springy motion）**：动效带过冲/回弹，传递「活着的界面」。曲线由
   `MotionScheme.expressive()` 统一提供，不要手写 `tween`。
3. **形状（Shapes）**：更大胆的圆角与形状变化（加载态尤其明显）。
4. **自适应（Adaptive）**：同一套组件在手机/折叠/平板上改变的是布局密度，不是风格。

## Expressive 与经典 M3 最容易搞混的一条

经典 M3 列表：**一张卡装多行，行间用分割线**。
M3 Expressive：**每行一张卡，用分段圆角 + 2dp 缝隙区分**——首行顶边与末行底边
大圆角（28dp），相接的边小圆角（6dp），像是「一整块被切成几片」。

这不是审美偏好，是规范给出的两套不同做法。本项目按 Expressive：
一行一张卡、缝隙 2dp、首尾 28dp 圆角、行标题 16sp、说明 14sp、行高 ~76dp、页面边距 20dp。
## 本项目已落地

| 项 | 实现 |
|---|---|
| 主题 | `MaterialExpressiveTheme` + `MotionScheme.expressive()`（`ui/theme/XiaoiTheme.kt`） |
| 大标题 | `displaySmall`（36sp）单行顶栏，左对齐 |
| 圆润容器 | 分组卡 `shapes.extraLarge`（28dp），对话框同 |
| 底栏 | `ShortNavigationBar`（Expressive 变体，胶囊指示器） |
| 加载态 | `LoadingIndicator`（形状变化的加载器，替换普通转圈） |
| 色调分层 | `surfaceContainer*` 分层，异常态不铺满红底 |

## Compose 1.5 里可用的 Expressive 组件

| 组件 | 用途 | 备注 |
|---|---|---|
| `MaterialExpressiveTheme` | 主题入口，带 `MotionScheme` | 已在用 |
| `MotionScheme.expressive()` | 弹性曲线 | 已在用 |
| `ShortNavigationBar` / `ShortNavigationBarItem` | 底栏 | 已在用 |
| `LoadingIndicator` / `ContainedLoadingIndicator` | 形状变形加载 | 可用 |
| `ButtonGroup` | 成组按钮 | 未用（本页面没有并列动作） |
| `SplitButton` | 主动作 + 下拉次动作 | 未用 |
| `FloatingToolbar` | 悬浮工具栏 | 未用（设置页不适合） |
| `MaterialShapes` | 一套预置形状（Cookie、Clover…） | 可用于装饰性图形 |
| `ToggleButton` | 图标切换按钮 | 未用 |

**不要为了「看起来很 Expressive」而硬塞组件。** 设置页的主角是信息本身；
`ButtonGroup` / `FloatingToolbar` 这类组件在没有对应交互需求时加上去只会更乱。

## 用 Expressive 时的红线

- 动效可以弹，但**不能拖**：超过 400ms 的转场会让人觉得卡。
- 圆角可以大，但**同一页只用一个量级**：卡片 28dp 就一路 28dp，别再混 20/24。
- 颜色可以鲜，但**语义不能变**：error 永远是 error，别为了好看把告警涂成主色。
- 形状变形只用于加载/状态切换，**不要给静态内容加呼吸动画**。

## 与本项目参考稿（InstallerX 等系统应用）的关系

系统应用的观感来自三件事，而不是某个特效：

1. **分组**：卡外小标题 + 一组行卡片（分段圆角、缝隙 2dp），板块之间靠留白隔开
2. **留白**：行内边距 20dp 横 / 16dp 竖，卡片内边距 20dp，页面左右 20dp
3. **层级**：页标题 36sp、行标题 16sp、说明 14sp 次要色

Expressive 只是让这些在动效与圆角上更「软」一点。**先把这三件事做对，再谈动效。**

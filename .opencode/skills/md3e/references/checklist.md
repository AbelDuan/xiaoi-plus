# 提交前检查表

按顺序过一遍，任何一条「否」都不要提交。

## 颜色与主题

- [ ] 没有任何 `Color(0x…)` 硬编码（主题种子色除外）
- [ ] 文字用 `onSurface` / `onSurfaceVariant`，没用纯黑纯白
- [ ] 容器用 `surfaceContainer*` 分层，越靠前越高
- [ ] 分割线用 `outlineVariant`
- [ ] 深色/浅色、动态取色下都能看清（真机切一次系统深色模式）

## 排版

- [ ] 只用 `MaterialTheme.typography.*`，没有 `fontSize` / `lineHeight` 手写值
- [ ] 每屏只有一个 `displaySmall`/`headlineLarge` 级别标题
- [ ] 卡片内标题（`titleMedium`）与说明（`bodyMedium`）差一档，且说明用次要色
- [ ] 卡外分组标题用 `titleSmall` + `onSurfaceVariant`

## 形状与间距

- [ ] 分组卡圆角 `shapes.extraLarge`（28dp），对话框同
- [ ] 页面左右 16dp；卡片内 16–20dp；间距都是 4 的倍数
- [ ] 卡片之间 8–12dp，不是 0 也不是 24
- [ ] 页面底部留白，最后一张卡不贴底栏

## 组件

- [ ] 顶栏：一级页大标题在左，动作在右；二级页有返回箭头且**无底栏**
- [ ] 底栏：3–5 项，`ShortNavigationBar`，选中项有胶囊
- [ ] 行：24dp 图标 + `titleMedium` + `bodyMedium` 说明 + 尾部箭头/开关
- [ ] 带开关的行：开关左侧整行可点（不是只有箭头可点）
- [ ] `ListItem` 若用在卡片里，容器色已改透明
- [ ] 列表是**一行一张卡 + 8dp 间隔**，不是「一张卡 + 分割线」
- [ ] 行标题 `titleLarge`(22) + SemiBold，说明 `bodyLarge`(16) 次要色
- [ ] 按钮高度 40dp；危险操作 `error` 色且不是主按钮
- [ ] 开关都配了说明文字

## 状态与可读性

- [ ] 空数据有明确说明（不说「空白」而说「为什么空、怎么才会出现」）
- [ ] 异常有原因 + 下一步动作
- [ ] 不显示假数据（读不到就显示「读取失败」）
- [ ] 长文本会换行，不溢出屏幕（真机看一遍）
- [ ] 中文、英文、数字混排不挤（title 里带英文尤其要试）

## 交互

- [ ] 所有可点区域 ≥ 48dp
- [ ] 二级页系统返回键能回一级
- [ ] 滚动时顶栏换 `scrolledContainerColor`
- [ ] 危险操作有确认（对话框或二次确认）
- [ ] 结果有反馈（Snackbar），不是静默成功

## 真机

- [ ] `./gradlew :app:assembleDebug` 通过
- [ ] 装上后逐页截图，与参考稿并排看一遍
- [ ] 切换深色/浅色各看一遍

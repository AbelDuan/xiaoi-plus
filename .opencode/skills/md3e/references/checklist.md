# 提交前检查表

按顺序过一遍，任何一条「否」都不要提交。

## 颜色与主题

- [ ] 没有任何 `Color(0x…)` 硬编码（主题种子色除外）
- [ ] 文字用 `onSurface` / `onSurfaceVariant`，没用纯黑纯白
- [ ] 容器用 `surfaceContainer*` 分层，越靠前越高
- [ ] 列表行之间用 2dp 缝隙，不用分割线；只有卡内长列表（如日志逐条）才用 `outlineVariant` 分隔
- [ ] 深色/浅色、动态取色下都能看清（真机切一次系统深色模式）

## 排版

- [ ] 只用 `MaterialTheme.typography.*`，没有 `fontSize` / `lineHeight` 手写值
- [ ] 每屏只有一个 `displaySmall`/`headlineLarge` 级别标题
- [ ] 卡片内标题（`titleMedium`）与说明（`bodyMedium`）差一档，且说明用次要色
- [ ] 卡外分组标题用 `titleSmall` + `onSurfaceVariant`

## 形状与间距

- [ ] 单卡（横幅/数字卡/工具清单）用 `shapes.extraLarge`（28dp）；行卡片按 `RowPos` 分段圆角
- [ ] 页面左右 20dp；卡片内 16–20dp；间距落在 M3 spacing scale 上（2/4/6/8/10/12/16…）
- [ ] 同一卡组内 2dp 缝隙，卡组之间 12dp（不是 0，也不是 24）
- [ ] 页面底部留白，最后一张卡不贴底栏
- [ ] 28/6 圆角在注释或文档里标明了是**本项目取值**（官方 16/4），没被写成 Google 规范

## 组件

- [ ] 顶栏：一级页大标题在左，动作在右；二级页有返回箭头且**无底栏**
- [ ] 底栏：3–5 项，`ShortNavigationBar`，选中项有胶囊
- [ ] 行：24dp 图标 + `titleMedium` + `bodyMedium` 说明 + 尾部箭头/开关
- [ ] 带开关的行：开关左侧整行可点（不是只有箭头可点）
- [ ] `ListItem` 若用在卡片里，容器色已改透明
- [ ] 列表是**一行一张卡 + 分段圆角**（首尾 28 / 中间 6 / 缝隙 2dp），不是「一张卡 + 分割线」
- [ ] 行标题 `titleMedium`(16) + Medium，说明 `bodyMedium`(14) 次要色
- [ ] 按钮高度 40dp；危险操作 `error` 色且不是主按钮
- [ ] 开关都配了说明文字
- [ ] 用到 `LoadingIndicator` / `ContainedLoadingIndicator` / `MaterialShapes` 的地方都有
      `@OptIn(ExperimentalMaterial3ExpressiveApi::class)`（其余 Expressive 组件 1.5.0 已 stable）
- [ ] 芯片没用 `AssistChip` / `SuggestionChip`（M3E 起不推荐，改用 XS button）；`FilterChip` 圆角不是全圆角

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

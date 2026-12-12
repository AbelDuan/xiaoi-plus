# 提交前逐项检查

改 UI / 动列表 / 动 JNI 调用点之后，逐条过一遍。打勾前先想到「这条怎么验证」。

## A. 状态与重组

- [ ] 快速变化的状态（滚动偏移、`currentPage`、动画进度）**没有**在高层组合体里直接读
- [ ] 顶栏/标题之类用 `settledPage`，不用 `currentPage`
- [ ] 频繁变化的值进了 lambda 版 modifier（`Modifier.offset { }` / `graphicsLayer { }` / `drawBehind { }`）
- [ ] 组合体里**没有**写状态（写完又在同一趟里被读 = backwards write）
- [ ] `derivedStateOf` 只用在「输入高频、输出低频」处；平凡表达式直接读
- [ ] 没有把被读的 state 当 `remember` 的 key
- [ ] 没有给"含集合的 model"乱加 `@Immutable` / `@Stable`

## B. 跨边界与 `remember`

- [ ] Compose 里**没有裸调 JNI**（`NativeCore.*`）；值都在 `remember {}` 里取
- [ ] `remember` 的 key 是廉价比较的小对象，不是整张 list / 整个 `prefs.all`
- [ ] 网络（`BridgeRepo.*`）只在 `LaunchedEffect` 里发起，不在组合体里
- [ ] 正则 / `SimpleDateFormat` / 排序 / 解码都不在每帧路径上

## C. 列表与 Pager

- [ ] 长列表用 `LazyColumn`，没有用 `Column` + `verticalScroll` 渲染 N 条
- [ ] 没有在同方向可滚动容器里嵌套无固定高度的 lazy 列表
- [ ] lazy item 有稳定 `key`（`Bundle` 可保存，不是下标）
- [ ] 异质列表给了 `contentType`
- [ ] item 内没用 `list.indexOf(item)`（改用 `itemsIndexed`）
- [ ] `HorizontalPager` 仍是 `beyondViewportPageCount = 1`；**若页面变重**（图片/长列表），
      已重新测过 0 / 1 两档再决定
- [ ] 折叠顶栏仍然工作，且**高度复位逻辑还在**（`LaunchedEffect(settledPage, detail)`）

## D. 布局结构

- [ ] 没有为背景/边框/padding/clickable 多包一层 `Box`
- [ ] 没在 lazy item 里用 `BoxWithConstraints` / `SubcomposeLayout`
- [ ] 没有每帧都触发的 `onGloballyPositioned`（尺寸用 `onSizeChanged`，可见性用 `onVisibilityChanged`）
- [ ] `IntrinsicSize` 用得不多、没深层嵌套

## E. 构建与发布

- [ ] 改动没有引入新的反射入口（若引入，记进 `android.md` 的 keep 规则待办）
- [ ] `isMinifyEnabled` 没被顺手打开（打开前必须补 `RegisterNatives` + keep 规则 + 真机验证）
- [ ] 没有新增 `baselineprofile` / `macrobenchmark` 模块却只写了一半
- [ ] 没有为了"跑分"改 `hook/` `rust/` `sdk-*` 的行为

## F. 实测（不做完不算完成）

- [ ] `setprop debug.hwui.profile true` 已开
- [ ] 用 `reset` → 手势 → `dumpsys gfxinfo` 采集，**三种手势分别测**
- [ ] 前后对比是**同一构建类型**；给用户的结论有 release 数字
- [ ] `Number Missed Vsync` 为 0（或明确解释为什么不是 0）
- [ ] `p90 ≤ 16ms`（120Hz 屏按 `≤ 8ms`）
- [ ] 至少重复 4–6 次，不是单次样本
- [ ] 结果记进 `case-studies.md`（症状→测量→根因→改法→数字），包括失败的尝试

## G. 日志页（已完成迁移，保留回归检查点）

2026-12-12 已从 `Column(verticalScroll)` + `SectionCard` 改成整页 `LazyColumn`：

```
LazyColumn(
  contentPadding = 20/4dp,
  verticalArrangement = spacedBy(ListItemDefaults.SegmentedGap),
) {
  if (prefs == null) item { ServiceMissingCard() }
  item { SectionLabel("刷新与清理") }
  item { SectionCard(…) }                       // 自动刷新开关 + XS Button 刷新/清空
  item { SectionLabel("运行记录") }
  when {                                        // 空态/错误/加载各一个 item
    …
    else -> {
      item { Text(recordSummary) }
      itemsIndexed(rows, key = { _, r -> r.seq }) { i, r -> LogItem(r, i, rows.size) }
    }
  }
}
```

回归检查点（改动这个页面前逐条确认）：

- [ ] 外层**没有** `verticalScroll`（同方向嵌套非法，会抛异常）
- [ ] 日志行的 `key` 是 `seq`（Long），不是下标
- [ ] 时间戳在拉取时预格式化（`remember(entries)`），不在 item 里跑 `SimpleDateFormat`
- [ ] 空态 / 错误 / 加载各自是 `item { }`，不是一整张卡里 `when`
- [ ] 造 150 条日志后纵向滚动，`Number Slow UI thread` 不高于改造前

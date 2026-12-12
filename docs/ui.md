# 小爱plus 界面（APK 1.0.1）

> 2026-12-12 · Material 3 Expressive · Compose Material3 **1.5.0**
> 规范细节见项目级 skill `.opencode/skills/md3e/`。
> **本文是硬约束：界面上只允许 Google 官方组件，不允许自定义组件。**

## 0. 铁律

1. **每个视觉单元都必须是一个 Compose Material3 官方组件。** 不许自绘开关、底栏、顶栏、
   输入框、对话框、分隔线、加载圈。
2. **官方组件的规格不许覆盖。** 高度、内边距、圆角、字号、颜色、状态层、无障碍语义都由组件
   和 token 决定。唯一例外是「容器色层级」，见 §5.4。
3. **官方没有对应组件的呈现**（横幅 / 空态 / 数字卡 / 状态文字 / 键值行），只能由官方原语
   （`Card`、`Surface`、`Row`、`Column`、`Icon`、`Text`）组合成 **pattern**，且必须登记在 §6。
   **不允许新增第 6 个 pattern。**
4. **禁止自定义视觉值**：`RoundedCornerShape(...)`、`fontSize = 17.sp`、`Color(0x…)`、
   手写圆角/高度。圆角只取 `MaterialTheme.shapes.*` 或 `ListItemDefaults.segmentedShapes()`。
5. **官方标为 «no longer recommended» 的组件不用**：固定 `LargeTopAppBar` / `MediumTopAppBar`、
   `AssistChip` / `SuggestionChip`。

## 1. 允许使用的组件（白名单）

| 类别 | 官方组件 | 本项目用在哪 |
|---|---|---|
| 页面骨架 | `Scaffold` | 三页 + 二级页 |
| 顶栏 | `MediumFlexibleTopAppBar`（一级页）、`TopAppBar`（二级页） | 主页 / 增强 / 关于；四个二级页 |
| 底栏 | `ShortNavigationBar` + `ShortNavigationBarItem` | 一级页三项 |
| 分页 | `HorizontalPager` + `rememberPagerState` | 三页左右滑动，与底栏共用同一个 state |
| 卡片 | `Card`（filled） | 设置分组、状态横幅、工具清单、适配列表 |
| 列表行 | `SegmentedListItem` + `ListItemDefaults` | 主页信息行、关于各分组、增强三项 |
| 卡片内开关行 | `ListItem` + `Switch` | 模型参数 / MCP 卡内的开关 |
| 输入 | `OutlinedTextField` | 端点、模型名、提示词、令牌、记忆小节 |
| 按钮 | `Button` / `OutlinedButton` / `TextButton`、`IconButton` | 保存、停用、追加、替换、刷新 |
| 芯片 | `FilterChip` | 记忆小节选择 |
| 对话框 | `AlertDialog` | 覆盖/替换确认 |
| 反馈 | `SnackbarHost` + `SnackbarHostState` | 所有操作结果 |
| 加载 | `LoadingIndicator`（`@OptIn(ExperimentalMaterial3ExpressiveApi::class)`） | 首屏、日志拉取 |
| 分隔 | `HorizontalDivider` | 卡内确实要分隔时才用；日志页已改成列表形式，行间靠 2dp 缝隙 |
| 主题 | `MaterialExpressiveTheme` + `MotionScheme.expressive()` | `ui/theme/XiaoiTheme.kt` |
| 图标 | `material-icons-core` 的 `Icons.Filled.*` | 行图标、尾部箭头、动作 |

## 2. 禁止清单

| ❌ 不许 | ✅ 用这个 |
|---|---|
| 自绘开关（`Row` + 自己画轨道） | `Switch`；整行可切换用 `ListItem(checked = , onCheckedChange = )` |
| 自绘底栏 / 自己画胶囊指示器 | `ShortNavigationBar` |
| 往 64dp 单行顶栏里塞 `displaySmall` | `MediumFlexibleTopAppBar`，字号由组件切 |
| 手写 `RoundedCornerShape` 给行算圆角 | `ListItemDefaults.segmentedShapes(index, count)` |
| 手写 `fontSize` / `lineHeight` / `FontWeight` 造层级 | `MaterialTheme.typography.*`（要重就用 `*Emphasized`） |
| hex 颜色 | `MaterialTheme.colorScheme.*` |
| 用 `Box` 画 1dp 线 | `HorizontalDivider` |
| `Row + Modifier.clickable` 拼列表行 | `SegmentedListItem` / `ListItem` |
| 系统 `Toast` | `SnackbarHost` |
| 自绘对话框 | `AlertDialog` |
| 自绘输入框边框 | `OutlinedTextField` |
| `AssistChip` / `SuggestionChip` | `Button`（XS 尺寸）或 `FilledTonalButton` |
| 用 `ListItem(checked=…)` 的默认颜色当开关 | 把 `selected*` 颜色压平（`checked` 被当成 selected 会染色） |

## 3. 页面结构

```
一级（可左右滑动，底栏三项）
├─ 主页   Scaffold + MediumFlexibleTopAppBar + ShortNavigationBar
├─ 增强   └ 二级页：ModelCard / MemoryCard / BridgeCard
└─ 关于   └ 二级页：LogsScreen
右上角（所有页面恒定）  ⚙ 设置  →  SettingsScreen（root 检测 / 重启小爱）
                        ↻ 重启超级小爱（= 杀掉小爱进程，需 root，先弹确认）
```

- **一级页顶栏**：`MediumFlexibleTopAppBar`，展开 112dp → 滚动折叠成 64dp
  （`TopAppBarDefaults.exitUntilCollapsedScrollBehavior()` + `Scaffold` 的
  `nestedScroll`）。**只在回到一级页时**复位 `heightOffset`——进二级页时顶栏本来就换成了
  small `TopAppBar`，那一帧再改高度会让整棵树重排（实测 150ms）。
- **二级页顶栏**：`TopAppBar`（small，64dp）+ 返回箭头，**固定不折叠**（`pinnedScrollBehavior`），
  只在滚到内容下方时换底色。**不能复用一级页那个 `exitUntilCollapsed`**——64dp 的 bar 会被
  折叠状态推走，滚动后整条顶栏消失（只有手势能返回）。`Scaffold` 的 `nestedScroll` 按当前
  显示的是哪条顶栏接对应 connection。
- **返回走预测性返回**：`PredictiveBackHandler` 跟手势实时把二级页右移+淡出，
  松手完成才真的退出，取消则回弹（见 §7.1）。
- **右上角两个动作**在一级页和二级页都在：⚙ 设置（左）、↻ 重启超级小爱（右）。
  重启会打断正在进行的语音会话，所以**必须先弹 `AlertDialog` 确认**再动 su。
- **滑动与底栏共用同一个 `PagerState`**：点底栏 `animateScrollToPage`，滑动时选中态跟着变。
- 不引入 navigation-compose：三页没有返回栈需求，二级页用 `Detail` 枚举 + 状态即可。

## 4. 官方规格（照抄，别改）

| 组件 | 官方规格 | 来源 |
|---|---|---|
| `MediumFlexibleTopAppBar` | 展开 112dp / 折叠 64dp；标题字号由 `AppBarMediumFlexibleTokens` 切 | material3 1.5.0 源码 |
| `TopAppBar`（small） | 高 64dp，标题 `titleLarge` | app-bars/specs |
| `ShortNavigationBar` | 高 64dp；3–5 项；胶囊指示器 | navigation-bar/specs + 源码 |
| `Card`（filled） | 圆角 **12dp**、容器 `surfaceContainerHighest`、内边距 16dp、卡间 **8dp** | cards/specs |
| `SegmentedListItem` | 外侧 **16dp** / 相接 **4dp**（`segmentedShapes`）、缝隙 **2dp**（`SegmentedGap`）、内边距 **16/10**（`ContentPadding`）、行高 56/72/88dp、图标 20dp、标题 `bodyLarge` | lists/specs + `ListTokens` |
| `Switch` | 轨道 52×32、滑块 16 / 24 / 28（未选中/选中/按下）、目标 48dp | switch/specs |
| `Button` | 默认（Small）高 40dp，resting 全圆角，按下变形 | buttons/specs |
| `FilterChip` | 高 32dp，圆角 8dp（Expressive 12dp） | chips/specs |
| `AlertDialog` | 圆角 28dp、宽 280–560dp、四边 24dp | dialogs/specs |
| `OutlinedTextField` | 单行 56dp，标签在边框上 | 通行值（官方测量表未公开） |
| `HorizontalDivider` | 1dp，`outlineVariant` | foundations |
| 间距 | M3 spacing scale（8dp 基准）；本项目页面左右 20dp | spacing/overview |

## 5. 三页各用什么

### 5.1 主页（只读）

| 区块 | 组件 | 内容 |
|---|---|---|
| 运行状态 | `Card`（中性底 + error 图标） | hook 是否安装、配置可否写、桥端口 |
| 工具数 | pattern「数字卡」×2（§6.3） | 只读档 / 完整档工具数 |
| 端口 · 内核 · 可写 · 当前模型 | `SegmentedListItem` 组 | 四项只读事实 |
| 启用 · 端点 · 密钥 · 标识 · 提示词模式 | `SegmentedListItem` 组 | 当前配置摘要（密钥只给长度） |
| 提示词遥测 | `SegmentedListItem` 组 | 长度、出口数、命中次数、占位符 |
| 工具清单 | `Card` + `Text`(monospace) | 只读档 / 完整档各自有哪些 |
| 底部 | `Button` | 「去增强页修改」 |

桥不可达时用 pattern「空态」（§6.2）+ `Button`，说明原因（未启用 / 未重启 / 令牌不符）。

### 5.2 增强（一级摘要 + 二级详情）

一级只用 `SegmentedListItem` 组：三行分别是「第三方大模型」「记忆」「MCP（能力桥）」。
带开关的两行（`SwitchEntryCard`）尾部是**「开关 + `›`」**：开关只管开关，箭头告诉用户
「这行还能点进二级页」。只给开关时用户看不出能点（真实反馈：「点了没反应」），只给箭头
又得进二级页才能开关。`记忆` 是纯入口（`EntryCard`），尾部只有 `›`。
「规划中」三项用 `SegmentedListItem` 的只读形态（`InfoCard`）。

二级页全部是 `Card` 包 `OutlinedTextField` / `SwitchRow` / `FilterChip` / `Button`：

| 二级页 | 组件构成 |
|---|---|
| 第三方大模型 | `Card`（开关 + 3 个 `OutlinedTextField` + 2 个开关）、`Card`（提示词 + 预览）、`Card`(Warn)（停用按钮）、`Button` |
| 记忆 | `Card`（`KeyValueRow` + `FilterChip` 行）、`Card`（两个 `OutlinedTextField`）、两个 `Button` 等宽 |
| MCP | `Card`（开关）、`Card`（令牌 + 2 个芯片动作）、`SegmentedListItem` 组（两个端口）、`Card`（工具状态）、`Card`（连接示例） |

### 5.3 关于

`SegmentedListItem` 组：版本五项、作者两项；`Card`：适配列表、许可说明；
数据入口两行：日志（→ 二级页）、导出数据（SAF `CreateDocument`）。

### 5.4 唯一允许的覆盖：行容器色

官方 `SegmentedListItem` 的容器色是 `surface`，与页面背景同色——2dp 缝隙会完全看不出来。
本项目把行容器覆盖为 `surfaceContainer`（**仍是官方 token，只是取高一档**）：

```kotlin
ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
```

除此之外，`shapes`、`contentPadding`、`colors` 的其它项、字号、图标尺寸全部用默认值。
**这是全项目唯一一处对官方组件的覆盖**，新增覆盖必须在本文登记。

### 5.5 设置（右上角齿轮）

| 分组 | 内容 |
|---|---|
| Root 权限 | 状态文字（已授权 / 未授权）+ `su` 返回的身份串 + 「检测并申请授权」按钮 + 授权指引 |
| 动作 | 「重启超级小爱」按钮（未授权时禁用）+ 说明「重启后能力桥会短暂不可达」 |
| 目标 | 小爱包名 / 小爱版本（`InfoCard` 组） |
| 本模块 | Rust 内核版本 / 配置服务连接状态 |

**root 相关的硬约束**（这段代码能拿到 root，改之前先看 `RootShell` 的注释）：

- 只执行**白名单内的固定命令**；外部只能传包名，且包名要过 `[A-Za-z0-9._]{3,120}` 正则，
  绝不把任意字符串拼进 shell。
- **一次动作只起一条 `su`**（杀进程 + 复核写在同一条命令里），避免连环弹授权框；
  不保留常驻 root shell、不改系统分区、不动 root 管理器配置。
- 只有 `su -c id` 返回 `uid=0` 才算授权成功；杀完用 `pidof` 复核，失败就如实上报。
- 杀小爱会打断正在进行的语音会话 → **必须先 `AlertDialog` 确认**。
- 设备未 root / 管理器隐藏了 `su` 时，界面要区分「没有 su」和「拒绝了授权」，
  并给出具体的管理器名字与授权路径。

## 6. Pattern（官方没有组件，仅限这 5 个）

Pattern ≠ 组件：它们只是官方原语的布局组合，**不引入任何新的视觉值**。

### 6.1 提示横幅
`Row` + `background(容器色, shapes.large)` + `Icon`(20dp) + `Text`(`bodyMedium`)；
中性 `surfaceContainerHighest`，警示 `errorContainer` + `onErrorContainer`；内边距 16dp。

### 6.2 空态
`Column`（居中）+ `Box`(96dp, `surfaceContainerHighest`, `CircleShape`) + `Icon`(40dp) +
`Text`(`headlineSmall`) + `Text`(`bodyMedium`, `onSurfaceVariant`) + 可选 `Button`。

### 6.3 数字卡
`Card`（官方 filled 规格，`weight(1f)` 两列，间距 8dp）+ `Text`(`headlineMedium`, `primary`) +
`Text`(`bodyMedium`, `onSurfaceVariant`)。

### 6.4 状态文字
`Surface`(`CircleShape`, 10dp, 语义色) + `Text`(`titleSmall`, 同色)。

### 6.5 键值行
`Row`(`SpaceBetween`) + `Text`(`bodyMedium`, `onSurfaceVariant`) + `Text`(`bodyMedium`, Medium)。
仅用于卡片内的密集信息，**不能替代 `SegmentedListItem`**。

## 7. 状态与反馈

| 场景 | 组件 | 约定 |
|---|---|---|
| 操作成功/失败 | `SnackbarHost` | 不静默成功，也不弹 Toast |
| 危险确认（整段替换、停用、**重启小爱**） | `AlertDialog` | 正文说明后果；替换用 `error` 色提示 |
| 加载 | `LoadingIndicator` | 不用 `CircularProgressIndicator` |
| 日志逐条 | `SegmentedListItem` + `ListItemDefaults.SegmentedGap` | 整页是 `LazyColumn`，一条一个分段行，不用分隔线 |
| 无数据 | pattern 空态 | 说「为什么空、怎么才会出现」，不说「暂无数据」 |
| 读失败 | 原文错误 + 下一步 | 不显示假数据 |

### 7.1 动效与预测性返回

**曲线一律取 `MaterialTheme.motionScheme`（`MaterialExpressiveTheme` 已配 `expressive()`），不手写 `tween`。**

| 场景 | 做法 |
|---|---|
| 一级 ↔ 二级切换 | `AnimatedContent` + **shared axis X**：新页 `slideInHorizontally(fastSpatialSpec) { it/3 } + fadeIn(fastEffectsSpec)`，旧页反向退 1/6 并淡出。**不要整屏 scale**（离屏层 + 非 M3 空间隐喻）；spec 在组合期取一次（`transitionSpec` 不是 `@Composable`） |
| 预测性返回 | `PredictiveBackHandler(enabled = detail != null)` + `progress.collect { ... }` 把进度写进 state；绘制用 `Modifier.graphicsLayer { translationX/alpha/scale }`，**只在 Draw 阶段读状态**。手势完成才 `detail = null`；取消（`CancellationException`）把进度归零 |
| 预测性返回开关 | `AndroidManifest` 的 `<application android:enableOnBackInvokedCallback="true">`，否则系统仍然走旧返回、没有跟手动画 |
| 进度初值 | **必须 0**（0=静止，1=完全退出）。写成 1 会让页面静止时也保持「半退出」（内容右移、发灰、右侧被裁）——踩过 |
| 顶栏折叠 | `exitUntilCollapsedScrollBehavior`，见 §3 |
| 底部导航切换 | `pagerState.animateScrollToPage`，动画由 Pager 自己负责 |

## 8. 数据从哪来

界面跑在自己的进程，读不到小爱进程里的 hook 状态、日志环、注入计数。
所以主页 / 增强 / 关于的只读数据全部走**能力桥的 HTTP 接口**——和外部客户端同一套。

```
界面显示「5 个工具、hooks=off」
  ⇔ curl /health 也是这个
  ⇔ 小爱 catalog 里也是 5 个
```

三处对不上就说明有一处错了。这不是顺带的好处，是刻意设计的互相验证。

## 9. 与官方的偏差（待收口）

| 位置 | 现状 | 官方要求 | 计划 |
|---|---|---|---|
| 令牌两个动作 | `AssistChip` | 官方建议 XS `Button` | 下次改 MCP 页时替换（日志页已换成 XS `Button`） |
| API Key / 令牌字段 | `OutlinedTextField` + `PasswordVisualTransformation` | `OutlinedSecureTextField`（`TextFieldState`） | 需迁移状态管理 |
| 行容器色 | `surfaceContainer` | `surface` | **有意覆盖**，见 §5.4 |

已完成（保留记录，别再往回改）：

| 位置 | 之前 | 现在 |
|---|---|---|
| 日志页列表 | `Column` 全量 compose，最多 150 条全进组合树 | **`LazyColumn`** + 一条一个 `SegmentedListItem`，只组合视口内的行 |
| 日志行时间戳 | 每次重组都跑 `SimpleDateFormat.format` | 拉取时预格式化成不可变 `LogRow` |
| 日志页动作按钮 | `AssistChip` | `Button` + `ButtonDefaults.ExtraSmall*` |

## 10. 还没做的（1.0 之后）

| 缺口 | 说明 |
|---|---|
| Skill 编排与存储 | 协议层已有工具注册与档位，缺的是编排 |
| Agent：代问小爱 / 多轮 session / 待办卡片 | 需要同进程绑定小爱 CLI 通道 |
| 设备动作：通知 / 打开应用 / 超级岛 | 需要先补幂等键 |
| 记忆并发写 | 无文件锁，last-write-wins |
| 配置导入导出 | 旧项目有（导出时脱敏） |

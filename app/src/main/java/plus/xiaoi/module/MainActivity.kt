/* SPDX-License-Identifier: GPL-3.0 */
package plus.xiaoi.module

import android.content.SharedPreferences
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally

import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumFlexibleTopAppBar
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import plus.xiaoi.module.RootShell
import plus.xiaoi.module.core.config.ConfigProvider
import plus.xiaoi.module.ui.AboutScreen
import plus.xiaoi.module.ui.BridgeCard
import plus.xiaoi.module.ui.Dest
import plus.xiaoi.module.ui.Detail
import plus.xiaoi.module.ui.EnhanceScreen
import plus.xiaoi.module.ui.HomeScreen
import plus.xiaoi.module.ui.LogsScreen
import plus.xiaoi.module.ui.MemoryCard
import plus.xiaoi.module.ui.ModelCard
import plus.xiaoi.module.ui.SettingsScreen
import plus.xiaoi.module.ui.UsageCard
import plus.xiaoi.module.ui.theme.XiaoiTheme

/**
 * 设置页外壳。
 *
 * 两层结构：
 * - 一级：三个标签页（主页 / 增强 / 关于），**可左右滑动**，底栏是 M3 Expressive
 *   的 `ShortNavigationBar`；滑动与点按共用同一个 `PagerState`
 * - 二级：从行卡片点进去的详情页（模型参数 / 记忆 / MCP / 日志），顶栏带返回箭头，
 *   底部不放导航栏——用户是进来改一件事的
 */
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            XiaoiTheme {
                // 配置服务没连上也照样进主界面：主页会显示「不可运行 + 原因」，
                // 其余页面（版本、适配列表）仍可查看。
                XiaoiApp((application as ModuleApplication).preferences)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun XiaoiApp(prefs: SharedPreferences?) {
    val pages = Dest.entries
    val pagerState = rememberPagerState(pageCount = { pages.size })
    var detail by remember { mutableStateOf<Detail?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var confirmRestart by remember { mutableStateOf(false) }
    // 预测性返回手势的退场进度：0 = 静止，1 = 完全退出。只在 graphicsLayer 里读，不进重组。
    // 注意初值必须是 0：绘制时直接拿它做位移/透明度，写 1 会让静止态也一直「半退出」。
    var backProgress by remember { mutableFloatStateOf(0f) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    // 一级页用官方的可折叠大标题顶栏（expanded 112dp → 滚动后收成 64dp）
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    // 二级页是固定的小顶栏：**不能复用上面那个可折叠 behavior**。
    // 复用会让 64dp 的 small bar 被折叠状态推上去，滚动后整条顶栏（返回箭头/标题/动作）
    // 全部消失，只剩手势返回（真机踩过）。pinned 只负责滚到内容下方时换底色。
    val detailScrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()

    // 预测性返回：跟着手势实时把二级页往右推、淡出；松手完成才真的退出二级页。
    // 取消手势由 PredictiveBackHandler 自己回滚——我们只需在 finally 里复位进度。
    PredictiveBackHandler(enabled = detail != null) { progress ->
        if (detail != null) {
            try {
                progress.collect { event -> backProgress = event.progress }
                // 手势完成：只切状态，退场动画交给下面的 AnimatedContent；
                // 进度先保在 1 上，否则会在退场途中突然弹回原位闪一下。
                detail = null
            } catch (e: CancellationException) {
                // 手势取消：页面留下，进度必须归零，不然会一直「半退出」
                backProgress = 0f
                throw e
            }
        }
    }
    // 每次进入二级页都从 0 开始（上一次手势完成后进度还停在 1）。
    LaunchedEffect(detail) { if (detail != null) backProgress = 0f }

    // 切页 / 回到一级页时把顶栏恢复成展开态，否则会继承上一页的折叠高度。
    // 用 settledPage 而不是 currentPage：currentPage 在拖拽过 50% 那一刻就变，
    // 此时改 heightOffset 会与手指拖拽同帧竞争，整棵树每帧重新布局（实测 p95 125ms）。
    //
    // 只在回到一级页（detail == null）时复位：进二级页时顶栏本来就换成了 small TopAppBar，
    // 这一帧再去改 heightOffset 会让 Scaffold 在转场里整树重排（实测那一帧 ~150ms）。
    LaunchedEffect(pagerState.settledPage, detail) {
        if (detail == null) {
            scrollBehavior.state.heightOffset = 0f
            scrollBehavior.state.contentOffset = 0f
        } else {
            // 新开的二级页从「未滚动」状态开始，否则会带着上次的底色
            detailScrollBehavior.state.heightOffset = 0f
            detailScrollBehavior.state.contentOffset = 0f
        }
    }

    // 重启小爱是「会打断用户」的动作（正在进行的语音会话会断），必须先确认再动 su。
    fun restartXiaoai() {
        scope.launch {
            val r = RootShell.restartPackage(ConfigProvider.Scope.DEFAULT_TARGET)
            when {
                r.ok || r.code == 1 -> {
                    // 小爱一死，能力桥（跑在小爱进程里）也就断了：立刻刷新一次，
                    // 让主页如实显示「不可达」，而不是留着上一秒的绿条。
                    reload++
                    snackbar.showSnackbar(
                        if (r.code == 1) "已重启超级小爱（它有常驻服务，进程已自动拉起）"
                        else "已重启超级小爱，下次唤醒会重新加载模块",
                    )
                }
                r.code == -1 -> snackbar.showSnackbar("等待 root 授权超时：请在授权框里点「允许」")
                r.code == -2 -> snackbar.showSnackbar(r.output)
                else -> snackbar.showSnackbar("重启失败：${r.output.take(120)}")
            }
        }
    }

    Scaffold(
        // 只有可见的那条顶栏参与嵌套滚动：二级页用 pinned，一级页用可折叠，两者互不污染
        modifier = Modifier.nestedScroll(
            if (detail == null) {
                scrollBehavior.nestedScrollConnection
            } else {
                detailScrollBehavior.nestedScrollConnection
            },
        ),
        topBar = {
            if (detail == null) {
                // 官方大标题模式：标题字号由组件自己按 expanded/collapsed 切换，
                // 不要再往 64dp 的单行顶栏里塞 displaySmall（旧写法溢出了规范）。
                //
                // 标题跟 targetPage：点底栏那一刻就换。
                // settledPage 要等「滑动真的停在目标页」才更新，点按大约是 300–400ms 之后，
                // 真机上就是「标题慢半拍」；滑动时 targetPage 在确定去哪页的那一帧变，
                // 与底栏选中态（currentPage）同帧，不会一前一后。
                // 读取写在 lambda 里，避免整个 Scaffold（含 pager、底栏）进重组作用域。
                val titlePage = pagerState.targetPage.coerceIn(0, pages.lastIndex)
                MediumFlexibleTopAppBar(
                    title = { Text(pages[titlePage].label) },
                    actions = {
                        IconButton(onClick = { detail = Detail.Settings }) {
                            Icon(Icons.Filled.Settings, contentDescription = "设置")
                        }
                        IconButton(onClick = { confirmRestart = true }) {
                            Icon(Icons.Filled.Refresh, contentDescription = "重启超级小爱")
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                        scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    ),
                    scrollBehavior = scrollBehavior,
                )
            } else {
                TopAppBar(
                    title = { Text(detail?.title ?: "") },
                    navigationIcon = {
                        IconButton(onClick = { detail = null }) {
                            Icon(Icons.Filled.ArrowBack, contentDescription = "返回")
                        }
                    },
                    actions = {
                        IconButton(onClick = { detail = Detail.Settings }) {
                            Icon(Icons.Filled.Settings, contentDescription = "设置")
                        }
                        IconButton(onClick = { confirmRestart = true }) {
                            Icon(Icons.Filled.Refresh, contentDescription = "重启超级小爱")
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                        scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    ),
                    scrollBehavior = detailScrollBehavior,
                )
            }
        },
        bottomBar = {
            if (detail == null) {
                ShortNavigationBar {
                    pages.forEachIndexed { index, d ->
                        ShortNavigationBarItem(
                            selected = pagerState.currentPage == index,
                            onClick = {
                                scope.launch {
                                    // 点底栏与滑动共用同一个 state：两边永远同步
                                    pagerState.animateScrollToPage(index)
                                }
                            },
                            icon = { Icon(d.icon, contentDescription = d.label) },
                            label = { Text(d.label) },
                        )
                    }
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        val toast: (String) -> Unit = { msg -> scope.launch { snackbar.showSnackbar(msg) } }

        // 一级 ↔ 二级用 Material 的 shared axis X：进入时二级页从右侧滑入 30% 并淡入，
        // 一级页向左退 15%；返回时反向。**不要缩放整屏**——那会生成离屏层，M3 的空间转场
        // 靠位移表达层级，不靠 scale。
        //
        // 时长用 fast spec：Expressive 的 default spec 太软，实测一次转场 44 帧 ≈ 0.73s，
        // 而 M3 的 medium 时长是 250–400ms。fast 约 150–250ms，观感才跟手。
        // spec 必须在这里取（transitionSpec 不是 @Composable，读不了 MaterialTheme）。
        val spatialSpec = MaterialTheme.motionScheme.fastSpatialSpec<IntOffset>()
        val effectsSpec = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
        AnimatedContent(
            targetState = detail,
            transitionSpec = {
                if (targetState != null) {
                    // 进入二级页：新页从右滑入，旧页稍微左移
                    (slideInHorizontally(spatialSpec) { it / 3 } + fadeIn(effectsSpec))
                        .togetherWith(slideOutHorizontally(spatialSpec) { -it / 6 } + fadeOut(effectsSpec))
                } else {
                    // 回一级：旧页向右滑出，一级页从左侧回来
                    (slideInHorizontally(spatialSpec) { -it / 6 } + fadeIn(effectsSpec))
                        .togetherWith(slideOutHorizontally(spatialSpec) { it / 3 } + fadeOut(effectsSpec))
                }
            },
            label = "detail",
        ) { target ->
            if (target != null && (prefs != null || target == Detail.Settings)) {
                // 预测性返回手势的进度只改绘制（graphicsLayer 在 Draw 阶段读状态），
                // 不会触发重组——这是官方推荐的「状态读取下沉」写法。
                DetailContent(
                    detail = target,
                    prefs = prefs,
                    context = context,
                    reloadKey = reload,
                    modifier = Modifier
                        .padding(padding)
                        .graphicsLayer {
                            translationX = backProgress * size.width * 0.18f
                            alpha = 1f - 0.3f * backProgress
                            val s = 1f - 0.03f * backProgress
                            scaleX = s
                            scaleY = s
                        },
                    onMessage = toast,
                    onRequestRestart = { confirmRestart = true },
                )
            } else {
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(0.dp),
                    // 预组装相邻页：默认只组装当前页，翻页时在滑动中途现场 compose，
                    // 快速甩动时这一帧要 100ms+（实测 p95 125ms）。代价是三页常驻内存。
                    beyondViewportPageCount = 1,
                ) { page ->
                    val content = Modifier.padding(padding)
                    when (pages[page]) {
                        Dest.Home -> HomeScreen(
                            prefs = prefs,
                            reloadKey = reload,
                            onOpenEnhance = {
                                scope.launch {
                                    pagerState.animateScrollToPage(pages.indexOf(Dest.Enhance))
                                }
                            },
                            modifier = content,
                            onMessage = toast,
                        )
                        Dest.Enhance -> EnhanceScreen(
                            prefs = prefs,
                            reloadKey = reload,
                            onOpen = { detail = it },
                            modifier = content,
                            onMessage = toast,
                        )
                        Dest.About -> AboutScreen(
                            prefs = prefs,
                            reloadKey = reload,
                            modifier = content,
                            onMessage = toast,
                            onOpenDetail = { detail = it },
                        )
                    }
                }
            }
        }
    }

    // 重启小爱的确认框：它会打断正在进行的语音会话，属于「必须先说清楚」的动作。
    if (confirmRestart) {
        AlertDialog(
            onDismissRequest = { confirmRestart = false },
            title = { Text("重启超级小爱？") },
            text = {
                Text(
                    "会立刻结束 com.miui.voiceassist 的进程：正在进行的语音会话会中断，" +
                        "能力桥也会短暂不可达。下次唤醒小爱时会自动重启并重新加载本模块。",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmRestart = false
                        restartXiaoai()
                    },
                ) { Text("立即重启") }
            },
            dismissButton = {
                TextButton(onClick = { confirmRestart = false }) { Text("取消") }
            },
        )
    }
}

@Composable
private fun DetailContent(
    detail: Detail,
    prefs: SharedPreferences?,
    context: android.content.Context,
    reloadKey: Int,
    modifier: Modifier,
    onMessage: (String) -> Unit,
    onRequestRestart: () -> Unit,
) {
    // 设置页自己管滚动（内部已有 verticalScroll），外层不能再套一层——
    // 两层 verticalScroll 会让内层量到无限高度，直接抛 IllegalStateException。
    if (detail == Detail.Settings) {
        SettingsScreen(
            prefs = prefs,
            modifier = modifier,
            onMessage = onMessage,
            onRequestRestart = onRequestRestart,
        )
        return
    }

    val p = prefs ?: return
    when (detail) {
        Detail.Settings -> Unit   // 上面已处理
        Detail.Model -> Column(
            modifier = modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ModelCard(prefs = p, context = context, onMessage = onMessage)
        }
        Detail.Memory -> Column(
            modifier = modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            MemoryCard(prefs = p, reloadKey = reloadKey, onMessage = onMessage)
        }
        Detail.Mcp -> Column(
            modifier = modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            BridgeCard(prefs = p, reloadKey = reloadKey, onMessage = onMessage)
        }
        // 日志页自己管滚动（列表可能很长），所以不套外层 verticalScroll
        Detail.Logs -> LogsScreen(prefs = prefs, modifier = modifier, onMessage = onMessage)
        Detail.Usage -> Column(
            modifier = modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            UsageCard(prefs = p, reloadKey = reloadKey, onMessage = onMessage)
        }
    }
}

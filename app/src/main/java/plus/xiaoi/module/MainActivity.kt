/* SPDX-License-Identifier: GPL-3.0 */
package plus.xiaoi.module

import android.content.SharedPreferences
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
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
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import plus.xiaoi.module.ui.AboutScreen
import plus.xiaoi.module.ui.BridgeCard
import plus.xiaoi.module.ui.Dest
import plus.xiaoi.module.ui.Detail
import plus.xiaoi.module.ui.EnhanceScreen
import plus.xiaoi.module.ui.HomeScreen
import plus.xiaoi.module.ui.LogsScreen
import plus.xiaoi.module.ui.MemoryCard
import plus.xiaoi.module.ui.ModelCard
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
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    // 一级页用官方的可折叠大标题顶栏（expanded 112dp → 滚动后收成 64dp）
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    // 二级页按系统返回键应该回一级，而不是退出 App
    BackHandler(enabled = detail != null) { detail = null }

    // 切页 / 进出二级页时把顶栏恢复成展开态，否则会继承上一页的折叠高度。
    // 用 settledPage 而不是 currentPage：currentPage 在拖拽过 50% 那一刻就变，
    // 此时改 heightOffset 会与手指拖拽同帧竞争，整棵树每帧重新布局（实测 p95 125ms）。
    LaunchedEffect(pagerState.settledPage, detail) {
        scrollBehavior.state.heightOffset = 0f
        scrollBehavior.state.contentOffset = 0f
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            if (detail == null) {
                // 官方大标题模式：标题字号由组件自己按 expanded/collapsed 切换，
                // 不要再往 64dp 的单行顶栏里塞 displaySmall（旧写法溢出了规范）。
                //
                // 标题跟 settledPage 而不是 currentPage：currentPage 在拖过 50% 那一刻就变，
                // 顶栏要为「大字号 + 小字号」两个标题都重新排版，正好落在滑动中段。
                // 读取写在 lambda 里，避免整个 Scaffold（含 pager、底栏）进重组作用域。
                MediumFlexibleTopAppBar(
                    title = { Text(pages[pagerState.settledPage].label) },
                    actions = {
                        IconButton(onClick = { reload++ }) {
                            Icon(Icons.Filled.Refresh, contentDescription = "刷新")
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
                        IconButton(onClick = { reload++ }) {
                            Icon(Icons.Filled.Refresh, contentDescription = "刷新")
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                        scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    ),
                    scrollBehavior = scrollBehavior,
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
        val d = detail

        if (d != null && prefs != null) {
            DetailContent(d, prefs, context, reload, Modifier.padding(padding), toast)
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
                            scope.launch { pagerState.animateScrollToPage(pages.indexOf(Dest.Enhance)) }
                        },
                        modifier = content,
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

@Composable
private fun DetailContent(
    detail: Detail,
    prefs: SharedPreferences,
    context: android.content.Context,
    reloadKey: Int,
    modifier: Modifier,
    onMessage: (String) -> Unit,
) {
    when (detail) {
        Detail.Model -> Column(
            modifier = modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ModelCard(prefs = prefs, context = context, onMessage = onMessage)
        }
        Detail.Memory -> Column(
            modifier = modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            MemoryCard(prefs = prefs, reloadKey = reloadKey, onMessage = onMessage)
        }
        Detail.Mcp -> Column(
            modifier = modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            BridgeCard(prefs = prefs, reloadKey = reloadKey, onMessage = onMessage)
        }
        // 日志页自己管滚动（列表可能很长），所以不套外层 verticalScroll
        Detail.Logs -> LogsScreen(prefs = prefs, modifier = modifier, onMessage = onMessage)
    }
}

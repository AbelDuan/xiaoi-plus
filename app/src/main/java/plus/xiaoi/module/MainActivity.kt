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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import plus.xiaoi.module.ui.AboutScreen
import plus.xiaoi.module.ui.BridgeCard
import plus.xiaoi.module.ui.Dest
import plus.xiaoi.module.ui.Detail
import plus.xiaoi.module.ui.EnhanceScreen
import plus.xiaoi.module.ui.HomeScreen
import plus.xiaoi.module.ui.MemoryCard
import plus.xiaoi.module.ui.ModelCard
import plus.xiaoi.module.ui.theme.XiaoiTheme

/**
 * 设置页外壳。
 *
 * 两层结构：
 * - 一级：三个标签页（主页 / 增强 / 关于），M3 大标题 + Expressive 短导航栏
 * - 二级：从「增强」里点进去的详情页（模型参数 / 记忆 / MCP），顶栏带返回箭头，
 *   底部不放导航栏——用户是进来改一件事的
 */
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            XiaoiTheme {
                // 配置服务没连上也照样进主界面：主页会显示「不可运行 + 原因」，
                // 其余页面（版本、适配列表、日志）仍可查看。
                XiaoiApp((application as ModuleApplication).preferences)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun XiaoiApp(prefs: SharedPreferences?) {
    var dest by remember { mutableStateOf(Dest.Home) }
    var detail by remember { mutableStateOf<Detail?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    // 内容滚到顶栏下面时顶栏换 container 色（MD3 的 scrolled 状态）
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()

    // 二级页按系统返回键应该回一级，而不是退出 App
    BackHandler(enabled = detail != null) { detail = null }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            if (detail == null) {
                // 单行大标题：MD3 的 large 顶栏是两行（第一行放导航图标），
                // 我们没有抽屉也没有导航图标，用它会空出一行，所以改用
                // 标准小顶栏 + headlineLarge 标题，既合规也不留空档。
                TopAppBar(
                    title = {
                        Text(
                            dest.label,
                            style = MaterialTheme.typography.displaySmall,
                            fontWeight = FontWeight.SemiBold,
                        )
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
                    Dest.entries.forEach { d ->
                        ShortNavigationBarItem(
                            selected = d == dest,
                            onClick = { dest = d },
                            icon = { Icon(d.icon, contentDescription = d.label) },
                            label = { Text(d.label) },
                        )
                    }
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        val content = Modifier.padding(padding)
        val toast: (String) -> Unit = { msg -> scope.launch { snackbar.showSnackbar(msg) } }

        val d = detail
        if (d != null && prefs != null) {
            DetailContent(d, prefs, context, reload, content, toast)
        } else {
            when (dest) {
                Dest.Home -> HomeScreen(
                    prefs = prefs,
                    reloadKey = reload,
                    onOpenEnhance = {
                        dest = Dest.Enhance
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
                )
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
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        when (detail) {
            Detail.Model -> ModelCard(prefs = prefs, context = context, onMessage = onMessage)
            Detail.Memory -> MemoryCard(prefs = prefs, reloadKey = reloadKey, onMessage = onMessage)
            Detail.Mcp -> BridgeCard(prefs = prefs, reloadKey = reloadKey, onMessage = onMessage)
        }
    }
}

/* SPDX-License-Identifier: GPL-3.0 */
package plus.xiaoi.module

import android.content.SharedPreferences
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import plus.xiaoi.module.ui.AboutScreen
import plus.xiaoi.module.ui.BridgeScreen
import plus.xiaoi.module.ui.ConfigScreen
import plus.xiaoi.module.ui.Dest
import plus.xiaoi.module.ui.LogsScreen
import plus.xiaoi.module.ui.OverviewScreen
import plus.xiaoi.module.ui.theme.XiaoiTheme

/**
 * 设置页外壳：顶栏 + 底部导航 + Snackbar。
 *
 * 五个页面各自独立、互不依赖状态；刷新按钮统一放在顶栏，按当前页重新拉一次数据。
 * 页面内容全部基于 Material 3 语义色，深浅色与动态取色自动跟随。
 */
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Material 3 的边缘到边：内容画到系统栏下面，由 Scaffold/TopAppBar 自己处理 insets。
        enableEdgeToEdge()
        setContent {
            XiaoiTheme {
                val prefs = (application as ModuleApplication).preferences
                if (prefs == null) {
                    WaitingForService()
                } else {
                    XiaoiApp(prefs)
                }
            }
        }
    }
}

@Composable
private fun WaitingForService() {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CircularProgressIndicator()
        Text("等待 Vector / LSPosed 配置服务…", style = MaterialTheme.typography.bodyLarge)
        Text(
            "模块需要在框架里启用并勾选「超级小爱」。配置服务连上后这里会自动打开。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun XiaoiApp(prefs: SharedPreferences) {
    var dest by remember { mutableStateOf(Dest.Overview) }
    var reload by remember { mutableIntStateOf(0) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("小爱 SDK", style = MaterialTheme.typography.titleMedium)
                        Text(
                            dest.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { reload++ }) {
                        Icon(Icons.Filled.Refresh, contentDescription = "刷新")
                    }
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                ),
            )
        },
        bottomBar = {
            NavigationBar {
                Dest.entries.forEach { d ->
                    NavigationBarItem(
                        selected = d == dest,
                        onClick = { dest = d },
                        icon = { Icon(d.icon, contentDescription = d.label) },
                        label = { Text(d.label) },
                    )
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        val content = Modifier.padding(padding)
        val toast: (String) -> Unit = { msg -> scope.launch { snackbar.showSnackbar(msg) } }
        when (dest) {
            Dest.Overview -> OverviewScreen(
                prefs = prefs,
                reloadKey = reload,
                onOpenBridge = { dest = Dest.Bridge },
                modifier = content,
            )
            Dest.Config -> ConfigScreen(
                prefs = prefs,
                context = context,
                modifier = content,
                onMessage = toast,
            )
            Dest.Bridge -> BridgeScreen(
                prefs = prefs,
                reloadKey = reload,
                modifier = content,
                onMessage = toast,
            )
            Dest.Logs -> LogsScreen(prefs = prefs, reloadKey = reload, modifier = content)
            Dest.About -> AboutScreen(modifier = content)
        }
    }
}

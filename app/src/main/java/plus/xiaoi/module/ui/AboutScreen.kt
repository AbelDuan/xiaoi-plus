/* SPDX-License-Identifier: GPL-3.0 */
package plus.xiaoi.module.ui

import android.content.Context
import android.content.SharedPreferences
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Share
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import plus.xiaoi.module.core.Contract
import plus.xiaoi.module.core.config.ModelPreferences
import plus.xiaoi.module.hook.NativeCore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 关于：版本、适配列表、日志、作者与许可。
 *
 * 与主页同形态：卡外小标题 + 独立行卡片（8dp 间隔）。
 */
@Composable
fun AboutScreen(
    prefs: SharedPreferences?,
    reloadKey: Int,
    modifier: Modifier = Modifier,
    onMessage: (String) -> Unit = {},
) {
    val context = LocalContext.current
    val apkVersion = remember(context) { versionName(context) }
    val token = prefs?.getString(ModelPreferences.TOKEN, "").orEmpty()
    val scope = rememberCoroutineScope()
    var pendingExport by remember { mutableStateOf<String?>(null) }
    // 落盘交给系统的「创建文档」选择器：用户自己决定放哪，应用不需要存储权限。
    val saver = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/markdown"),
    ) { uri ->
        val text = pendingExport
        pendingExport = null
        if (uri != null && text != null) {
            scope.launch {
                val err = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openOutputStream(uri)?.use {
                            it.write(text.toByteArray())
                        } ?: throw IllegalStateException("无法打开目标文件")
                    }.exceptionOrNull()?.let { "写入失败：${it.message}" } ?: ""
                }
                onMessage(if (err.isEmpty()) "已导出" else err)
            }
        }
    }

    var entries by remember { mutableStateOf<List<BridgeRepo.LogEntry>>(emptyList()) }
    var logError by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var auto by remember { mutableStateOf(false) }
    var tick by remember { mutableIntStateOf(0) }

    LaunchedEffect(token, reloadKey, tick) {
        loading = true
        val r = BridgeRepo.logs(token, 150, 0)
        entries = r.entries
        logError = r.error
        loading = false
    }
    LaunchedEffect(auto, token) {
        while (auto) {
            delay(3000)
            tick++
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (prefs == null) ServiceMissingCard()
        SectionLabel("版本")
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            InfoCard(RowPos.First, "APK 版本", apkVersion)
            InfoCard(
                RowPos.Middle,
                "Rust 内核",
                NativeCore.version().ifEmpty { "未加载（${NativeCore.loadError()}）" },
            )
            InfoCard(RowPos.Middle, "能力桥端口", "${Contract.BRIDGE_PORT}")
            InfoCard(RowPos.Middle, "写 relay 端口", "${Contract.RELAY_PORT}")
            InfoCard(RowPos.Last, "MCP 协议", Contract.MCP_PROTOCOL)
        }

        SectionLabel("已适配的小爱版本")
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.extraLarge,
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
            ),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                val list = NativeCore.safeSupportedList()
                    .split(',')
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                if (list.isEmpty()) {
                    Text(
                        "内核未加载，读不到映射表",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    list.forEach { v ->
                        Text(
                            v,
                            style = MaterialTheme.typography.bodyLarge.copy(
                                fontFamily = FontFamily.Monospace,
                            ),
                        )
                    }
                    Text(
                        "小爱每次升级都会重新混淆，版本对不上会拒绝安装（安全，但功能停摆）",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        SectionLabel("日志")
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.extraLarge,
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
            ),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    AssistChip(onClick = { tick++ }, label = { Text("刷新") })
                    AssistChip(
                        onClick = { auto = !auto },
                        label = { Text(if (auto) "停止自动" else "自动刷新") },
                    )
                    AssistChip(onClick = { entries = emptyList() }, label = { Text("清空") })
                }
                when {
                    token.isEmpty() -> HintLine("还没有访问令牌，到「增强 → MCP」生成一个")
                    logError.isNotEmpty() -> HintLine(logError)
                    entries.isEmpty() && loading -> LoadingLine()
                    entries.isEmpty() -> HintLine("还没有日志。重启小爱后这里会出现安装与注入记录。")
                    else -> Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                        entries.reversed().forEach { e -> LogRow(e) }
                    }
                }
            }
        }

        SectionLabel("导出")
        EntryCard(
            pos = RowPos.Only,
            icon = Icons.Filled.Share,
            title = "导出数据",
            subtitle = "记忆 + 工具清单 + 能力信息（Markdown）",
            onClick = {
                scope.launch {
                    val doc = Exporter.build(context, token)
                    if (doc.error.isNotEmpty()) {
                        onMessage(doc.error)
                    } else {
                        pendingExport = doc.content
                        saver.launch(doc.fileName)
                    }
                }
            },
        )
        SectionLabel("作者与许可")
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            InfoCard(RowPos.First, "作者", "轩辕落雪")
            InfoCard(RowPos.Last, "项目", "github.com/xuanyuanluoxue/xiaoi-plus")
        }
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.extraLarge,
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
            ),
        ) {
            Text(
                "模块与设置页 GPL-3.0；协议与客户端组件（sdk-protocol / sdk-client）" +
                    "Apache-2.0，可独立引用。基于 libxposed modern API 102，" +
                    "不包含任何小爱官方代码或资源。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(20.dp),
            )
        }
    }
}

@Composable
private fun HintLine(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun LoadingLine() {
    Row(
        modifier = Modifier.fillMaxWidth().padding(20.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        LoadingIndicator()
        Text("读取中…", style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun LogRow(e: BridgeRepo.LogEntry) {
    val color = when (e.level) {
        "E" -> MaterialTheme.colorScheme.error
        "W" -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Text(
            "#${e.seq}  " + timeOf(e.t) + "  " + e.level,
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
            color = color,
        )
        Text(
            e.msg,
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

private val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.ROOT)

private fun timeOf(ms: Long): String =
    if (ms <= 0) "--:--:--" else timeFmt.format(Date(ms))

private fun versionName(context: Context): String = runCatching {
    context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "?"
}.getOrDefault("?")

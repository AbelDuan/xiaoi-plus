/* SPDX-License-Identifier: GPL-3.0 */
package plus.xiaoi.module.ui

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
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
 * 和主页同一种形态——板块标题在卡外，卡内每行一条信息、用细分割线隔开。
 * 日志也放进分组卡里，因为它是「出问题才看」的信息，和版本号同类。
 */
@Composable
fun AboutScreen(
    prefs: SharedPreferences,
    reloadKey: Int,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val apkVersion = remember(context) { versionName(context) }
    val token = prefs.getString(ModelPreferences.TOKEN, "").orEmpty()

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
            .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        SectionLabel("版本")
        GroupedCard {
            InfoRow("APK 版本", apkVersion)
            GroupDivider()
            InfoRow(
                "Rust 内核",
                NativeCore.version().ifEmpty { "未加载（${NativeCore.loadError()}）" },
            )
            GroupDivider()
            InfoRow("能力桥端口", "${Contract.BRIDGE_PORT}")
            GroupDivider()
            InfoRow("写 relay 端口", "${Contract.RELAY_PORT}")
            GroupDivider()
            InfoRow("MCP 协议", Contract.MCP_PROTOCOL)
        }

        SectionLabel("已适配的小爱版本")
        GroupedCard {
            val list = NativeCore.safeSupportedList()
                .split(',')
                .map { it.trim() }
                .filter { it.isNotEmpty() }
            if (list.isEmpty()) {
                Text(
                    "内核未加载，读不到映射表",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(20.dp),
                )
            } else {
                list.forEachIndexed { i, v ->
                    Text(
                        v,
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontFamily = FontFamily.Monospace,
                        ),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 18.dp),
                    )
                    if (i < list.size - 1) GroupDivider()
                }
            }
        }
        Text(
            "小爱每次升级都会重新混淆，版本对不上会拒绝安装（安全，但功能停摆）",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 8.dp, top = 6.dp),
        )

        SectionLabel("日志")
        GroupedCard {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AssistChip(onClick = { tick++ }, label = { Text("刷新") })
                AssistChip(
                    onClick = { auto = !auto },
                    label = { Text(if (auto) "停止自动" else "自动刷新") },
                )
                AssistChip(onClick = { entries = emptyList() }, label = { Text("清空") })
            }
            GroupDivider()
            when {
                token.isEmpty() -> HintRow("还没有访问令牌，到「增强 → MCP」生成一个")
                logError.isNotEmpty() -> HintRow(logError)
                entries.isEmpty() && loading -> Row(
                    modifier = Modifier.fillMaxWidth().padding(20.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    CircularProgressIndicator(modifier = Modifier.padding(4.dp))
                    Text("读取中…", style = MaterialTheme.typography.bodyMedium)
                }
                entries.isEmpty() -> HintRow("还没有日志。重启小爱后这里会出现安装与注入记录。")
                else -> Column {
                    entries.reversed().forEachIndexed { i, e ->
                        LogRow(e)
                        if (i < entries.size - 1) GroupDivider()
                    }
                }
            }
        }

        SectionLabel("作者与许可")
        GroupedCard {
            InfoRow("作者", "轩辕落雪")
            GroupDivider()
            InfoRow("项目", "github.com/xuanyuanluoxue/xiaoi-plus")
            GroupDivider()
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

/** 分组卡内的一行信息：标题在上、值在下。 */
@Composable
private fun InfoRow(label: String, value: String) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            label,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
        )
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun HintRow(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(20.dp),
    )
}

@Composable
private fun LogRow(e: BridgeRepo.LogEntry) {
    val color = when (e.level) {
        "E" -> MaterialTheme.colorScheme.error
        "W" -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) {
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

/* SPDX-License-Identifier: GPL-3.0 */
package plus.xiaoi.module.ui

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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import plus.xiaoi.module.core.config.ModelPreferences
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 日志页：读能力桥的进程内环形缓冲。
 *
 * 自动刷新用「tick 自增 + 拉取」实现，而不是把网络调用塞进定时循环——
 * 这样切页/关开关时协程会自然结束，不会留下一个还在跑的循环。
 */
@Composable
fun LogsScreen(
    prefs: SharedPreferences,
    reloadKey: Int,
    modifier: Modifier = Modifier,
) {
    val token = prefs.getString(ModelPreferences.TOKEN, "").orEmpty()
    var entries by remember { mutableStateOf<List<BridgeRepo.LogEntry>>(emptyList()) }
    var error by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var auto by remember { mutableStateOf(false) }
    var tick by remember { mutableIntStateOf(0) }

    LaunchedEffect(token, reloadKey, tick) {
        loading = true
        val r = BridgeRepo.logs(token, 150, 0)
        entries = r.entries
        error = r.error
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
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        ListItem(
            headlineContent = { Text("自动刷新") },
            supportingContent = { Text("每 3 秒拉一次（seq 递增，只保留最近 150 条）") },
            trailingContent = { Switch(checked = auto, onCheckedChange = { auto = it }) },
            tonalElevation = 0.dp,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AssistChip(onClick = { tick++ }, label = { Text("刷新") })
            AssistChip(onClick = { entries = emptyList() }, label = { Text("清空显示") })
        }

        when {
            token.isEmpty() -> SectionCard(title = "无法读取", tone = CardTone.Warn) {
                Text("还没有访问令牌。到「能力桥」页生成一个。",
                    style = MaterialTheme.typography.bodyMedium)
            }
            error.isNotEmpty() -> SectionCard(title = "读取失败", subtitle = error, tone = CardTone.Warn) {
                Text("小爱进程没起、桥没开，或令牌不对。",
                    style = MaterialTheme.typography.bodyMedium)
            }
            entries.isEmpty() && loading -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CircularProgressIndicator(modifier = Modifier.padding(8.dp))
                Text("读取中…", style = MaterialTheme.typography.bodyMedium)
            }
            entries.isEmpty() -> EmptyHint("还没有日志。重启小爱后这里会出现安装记录。")
            else -> Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                entries.reversed().forEachIndexed { i, e ->
                    LogRow(e)
                    if (i < entries.size - 1) HorizontalDivider()
                }
            }
        }
    }
}

@Composable
private fun LogRow(e: BridgeRepo.LogEntry) {
    val color = when (e.level) {
        "E" -> MaterialTheme.colorScheme.error
        "W" -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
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

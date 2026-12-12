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
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import plus.xiaoi.module.core.config.ModelPreferences
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 一次拉取的条数。日志环本身有上限，这里只是显示窗口。 */
private const val LOG_LIMIT = 150

/**
 * 日志（二级页，整屏）。
 *
 * 关于页只留元信息，日志这类「要一直盯着刷」的内容单独成一页：它需要自动刷新、
 * 需要等宽排版、也需要能滚很长，塞在关于页里会把版本、适配列表都挤到后面去。
 *
 * 数据全部来自能力桥（小爱进程里的日志环），本页只读：清空仅清本页显示。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LogsScreen(
    prefs: SharedPreferences?,
    modifier: Modifier = Modifier,
    onMessage: (String) -> Unit = {},
) {
    val token = prefs?.getString(ModelPreferences.TOKEN, "").orEmpty()

    var entries by remember { mutableStateOf<List<BridgeRepo.LogEntry>>(emptyList()) }
    var logError by remember { mutableStateOf("") }
    // 初值为 true：首帧还没拉到数据，直接显示读条，别闪一下「还没有日志」。
    var loading by remember { mutableStateOf(true) }
    var auto by remember { mutableStateOf(false) }
    var tick by remember { mutableIntStateOf(0) }

    LaunchedEffect(token, tick) {
        loading = true
        val r = BridgeRepo.logs(token, LOG_LIMIT, 0)
        entries = r.entries
        logError = r.error
        loading = false
    }
    // 自动刷新用 tick 驱动上面那个 LaunchedEffect：循环体只负责戳一下，
    // 关掉开关时 while 自然退出，不会留下多份并发拉取。
    LaunchedEffect(auto) {
        while (auto) {
            delay(3000)
            tick++
        }
    }

    val recordSubtitle = when {
        entries.isEmpty() -> null
        loading -> "刷新中…"
        else -> "${entries.size} 条 · 新的在上面"
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (prefs == null) ServiceMissingCard()

        SectionLabel("刷新与清理")
        SectionCard(
            title = "自动刷新与手动刷新",
            subtitle = "自动每 3 秒拉一次；离开本页自动停止，不占小爱的资源",
        ) {
            SwitchRow(
                headline = "自动刷新",
                supporting = "关掉后只在你点「刷新」时更新",
                checked = auto,
                onCheckedChange = { auto = it },
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AssistChip(onClick = { tick++ }, label = { Text("刷新") })
                AssistChip(
                    onClick = {
                        // 只清本页显示。小爱进程里的日志环属于运行时状态，界面不该去改。
                        if (entries.isEmpty()) {
                            onMessage("没有可清空的日志")
                        } else {
                            entries = emptyList()
                            onMessage("已清空本页显示")
                        }
                    },
                    label = { Text("清空") },
                )
            }
        }

        SectionCard(title = "运行记录", subtitle = recordSubtitle) {
            when {
                token.isEmpty() -> EmptyHint("还没有访问令牌，到「增强 → MCP」生成一个")
                logError.isNotEmpty() -> EmptyHint(logError)
                entries.isEmpty() && loading -> LoadingLine()
                entries.isEmpty() -> EmptyHint("还没有日志。重启小爱后这里会出现安装与注入记录。")
                else -> Column(modifier = Modifier.fillMaxWidth()) {
                    // 一条一行、等宽字，级别用语义色区分；行之间用细分割线，比留白更像日志流。
                    entries.reversed().forEachIndexed { i, e ->
                        if (i > 0) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        }
                        LogRow(e)
                    }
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
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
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

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun LoadingLine() {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        LoadingIndicator()
        Text(
            "读取中…",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.ROOT)

private fun timeOf(ms: Long): String =
    if (ms <= 0) "--:--:--" else timeFmt.format(Date(ms))

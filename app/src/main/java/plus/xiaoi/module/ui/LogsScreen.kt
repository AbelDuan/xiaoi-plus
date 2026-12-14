/* SPDX-License-Identifier: GPL-3.0 */
package plus.xiaoi.module.ui

import android.content.SharedPreferences
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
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
 * 一条日志的「显示态」。
 *
 * 时间戳与级别在**拉取时**就拼成不可变字符串：日志行会被反复复用/重组，
 * 在 item 里现做 `SimpleDateFormat.format` + 字符串拼接是纯浪费（150 行 × 每帧）。
 */
private data class LogRow(val seq: Long, val stamp: String, val level: String, val msg: String)

/**
 * 日志（二级页，整屏）。
 *
 * 关于页只留元信息，日志这类「要一直盯着刷」的内容单独成一页：它需要自动刷新、
 * 需要等宽排版、也需要能滚很长，塞在关于页里会把版本、适配列表都挤到后面去。
 *
 * 数据全部来自 MCP（小爱进程里的日志环），本页只读：清空仅清本页显示。
 *
 * 列表用 `LazyColumn`（不是 `Column` + `verticalScroll`）：后者会把 150 条全部组合+测量，
 * 跟可见与否无关；lazy 只组合视口内的那几行。所以整页必须是 lazy，不能再套外层滚动。
 */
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

    // 拉取结果 → 显示态，只算一次；滚动、重组都不再碰日期格式化。
    val rows = remember(entries) {
        entries.asReversed().map { LogRow(it.seq, timeOf(it.t), it.level, it.msg) }
    }

    val recordSummary = when {
        entries.isEmpty() -> ""
        loading -> "刷新中…"
        else -> "${entries.size} 条 · 新的在上面"
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 4.dp),
        // 行与行之间用官方 SegmentedGap；板块之间靠 SectionLabel 自身的 12dp 上边距隔开。
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
    ) {
        if (prefs == null) item { ServiceMissingCard() }

        item { SectionLabel("刷新与清理") }
        item {
            SectionCard(
                title = "自动刷新与手动刷新",
                subtitle = "自动每 3 秒拉一次；离开本页自动停止，不占小爱的资源",
                modifier = Modifier.padding(top = 6.dp),
            ) {
                SwitchRow(
                    headline = "自动刷新",
                    supporting = "关掉后只在你点「刷新」时更新",
                    checked = auto,
                    onCheckedChange = { auto = it },
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    // 官方 M3E 已不推荐 assist chip，紧凑动作改用它自己的 XS 按钮尺寸。
                    Button(
                        onClick = { tick++ },
                        modifier = Modifier.height(ButtonDefaults.ExtraSmallContainerHeight),
                        contentPadding = ButtonDefaults.ExtraSmallContentPadding,
                    ) { Text("刷新") }
                    Button(
                        onClick = {
                            // 只清本页显示。小爱进程里的日志环属于运行时状态，界面不该去改。
                            if (entries.isEmpty()) {
                                onMessage("没有可清空的日志")
                            } else {
                                entries = emptyList()
                                onMessage("已清空本页显示")
                            }
                        },
                        modifier = Modifier.height(ButtonDefaults.ExtraSmallContainerHeight),
                        contentPadding = ButtonDefaults.ExtraSmallContentPadding,
                    ) { Text("清空") }
                }
            }
        }

        item { SectionLabel("运行记录") }
        when {
            token.isEmpty() -> item {
                EmptyHint("还没有访问令牌，到「增强 → MCP」生成一个")
            }
            logError.isNotEmpty() -> item { EmptyHint(logError) }
            entries.isEmpty() && loading -> item { LoadingLine() }
            entries.isEmpty() -> item {
                EmptyHint("还没有日志。重启小爱后这里会出现安装与注入记录。")
            }
            else -> {
                item {
                    Text(
                        recordSummary,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
                    )
                }
                // key 用日志自身的序号（Long，可被 Bundle 保存），不用下标：
                // 新日志插到前面时，旧行不会因为下标变化被当成新 item 重建。
                itemsIndexed(rows, key = { _, r -> r.seq }) { index, row ->
                    LogItem(row, index, rows.size)
                }
            }
        }
    }
}

/** 一条日志 = 一个官方分段行：上方是「#序 时间 级别」，正文等宽。 */
@Composable
private fun LogItem(row: LogRow, index: Int, count: Int) {
    val levelColor = when (row.level) {
        "E" -> MaterialTheme.colorScheme.error
        "W" -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    SegmentedListItem(
        shapes = ListItemDefaults.segmentedShapes(index = index, count = count),
        colors = rowColors(),
        overlineContent = {
            Text(
                "#${row.seq}  ${row.stamp}  ${row.level}",
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                color = levelColor,
            )
        },
        content = {
            Text(
                row.msg,
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                color = MaterialTheme.colorScheme.onSurface,
            )
        },
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun LoadingLine() {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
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

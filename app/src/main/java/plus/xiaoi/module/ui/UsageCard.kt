/* SPDX-License-Identifier: GPL-3.0 */
package plus.xiaoi.module.ui

import android.content.SharedPreferences
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import plus.xiaoi.module.core.config.ModelPreferences

/**
 * 「用量」页：token 消耗与官方消耗。
 *
 * <p>三份数刻意分开显示，不合成一个「总花费」：</p>
 * <ul>
 *   <li><b>本地</b>：拦截层数到的 token（分模型、分 prompt/completion/reasoning）</li>
 *   <li><b>中转站账本</b>：上游 {@code /v1/usage} 的已用/剩余金额（最权威，只有总额）</li>
 *   <li><b>官方消耗估算</b>：账本增长值里减去本地已知的部分，只剩差额</li>
 * </ul>
 *
 * <p>为什么不合：三者的可信度和粒度都不一样，合成一个数会让人以为它精确。</p>
 */
@Composable
fun UsageCard(
    prefs: SharedPreferences,
    reloadKey: Int,
    onMessage: (String) -> Unit = {},
) {
    val token = prefs.getString(ModelPreferences.TOKEN, "").orEmpty()
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(true) }
    var localRows by remember { mutableStateOf<List<Map<*, *>>>(emptyList()) }
    var localTotal by remember { mutableStateOf(0L) }
    var officialRows by remember { mutableStateOf<List<Map<*, *>>>(emptyList()) }
    var upstreamUsed by remember { mutableStateOf(0.0) }
    var upstreamLeft by remember { mutableStateOf(-1.0) }
    var upstreamPlan by remember { mutableStateOf("") }
    var officialDelta by remember { mutableStateOf(0.0) }
    var error by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }

    suspend fun load(refresh: Boolean) {
        loading = true
        error = ""
        val data = BridgeRepo.usage(token, refresh)
        if (data == null) {
            error = if (token.isEmpty()) "需要先打开「MCP（能力桥）」" else "能力桥不可达"
            loading = false
            return
        }
        note = data["note"] as? String ?: ""
        val local = data["local"] as? List<*> ?: emptyList<Any?>()
        localRows = local.mapNotNull { it as? Map<*, *> }
        localTotal = localRows.sumOf { row ->
            val p = (row["promptTokens"] as? Number)?.toLong() ?: 0L
            val c = (row["completionTokens"] as? Number)?.toLong() ?: 0L
            val r = (row["reasoningTokens"] as? Number)?.toLong() ?: 0L
            p + c + r
        }
        officialRows = (data["official"] as? List<*> ?: emptyList<Any?>())
            .mapNotNull { it as? Map<*, *> }
        val up = data["upstream"] as? Map<*, *>
        upstreamUsed = (up?.get("used") as? Number)?.toDouble() ?: 0.0
        upstreamLeft = (up?.get("remaining") as? Number)?.toDouble() ?: -1.0
        upstreamPlan = up?.get("plan") as? String ?: ""
        val upErr = up?.get("error") as? String ?: ""
        if (upErr.isNotEmpty()) error = upErr
        officialDelta = (data["officialDeltaEstimate"] as? Number)?.toDouble() ?: 0.0
        loading = false
    }

    LaunchedEffect(token, reloadKey) { load(false) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionLabel("第三方模型（本地计数）")
        SectionCard(title = "本次累计", subtitle = if (loading) "读取中…" else "共 ${Numbers.tokens(localTotal)} tokens") {
            if (localRows.isEmpty()) {
                Text(
                    if (loading) "读取中…" else "还没有记录。说一句话就会产生用量。",
                    style = MaterialTheme.typography.bodyMedium,
                )
            } else {
                localRows.forEach { row ->
                    val model = row["model"] as? String ?: "(未知模型)"
                    val p = (row["promptTokens"] as? Number)?.toLong() ?: 0L
                    val c = (row["completionTokens"] as? Number)?.toLong() ?: 0L
                    val r = (row["reasoningTokens"] as? Number)?.toLong() ?: 0L
                    val cached = (row["cachedTokens"] as? Number)?.toLong() ?: 0L
                    val calls = (row["calls"] as? Number)?.toLong() ?: 0L
                    Text(
                        "$model · $calls 次\n" +
                            "输入 ${Numbers.tokens(p)} / 输出 ${Numbers.tokens(c)}" +
                            (if (r > 0) " / 思考 ${Numbers.tokens(r)}" else "") +
                            (if (cached > 0) "\n缓存命中 ${Numbers.tokens(cached)}" else ""),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }

        SectionLabel("官方模型（本地计数）")
        SectionCard(
            title = "本次累计",
            subtitle = if (officialRows.isEmpty()) "暂无记录"
            else "共 ${Numbers.tokens(officialRows.sumOf { row ->
                ((row["promptTokens"] as? Number)?.toLong() ?: 0L) +
                    ((row["completionTokens"] as? Number)?.toLong() ?: 0L) +
                    ((row["reasoningTokens"] as? Number)?.toLong() ?: 0L)
            })} tokens",
        ) {
            if (officialRows.isEmpty()) {
                Text(
                    "切到官方模型并说一句话后，这里会有计数（走同一个 LLM 客户端）。",
                    style = MaterialTheme.typography.bodyMedium,
                )
            } else {
                officialRows.forEach { row ->
                    val model = row["model"] as? String ?: "(官方模型)"
                    val p = (row["promptTokens"] as? Number)?.toLong() ?: 0L
                    val c = (row["completionTokens"] as? Number)?.toLong() ?: 0L
                    val r = (row["reasoningTokens"] as? Number)?.toLong() ?: 0L
                    val calls = (row["calls"] as? Number)?.toLong() ?: 0L
                    Text(
                        "$model · $calls 次\n" +
                            "输入 ${Numbers.tokens(p)} / 输出 ${Numbers.tokens(c)}" +
                            (if (r > 0) " / 思考 ${Numbers.tokens(r)}" else ""),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }

        SectionLabel("中转站账本")
        SectionCard(
            title = if (upstreamPlan.isEmpty()) "上游用量" else upstreamPlan,
            subtitle = if (upstreamUsed <= 0) "还没拉到账本" else "已用 ${Numbers.money(upstreamUsed)}" +
                (if (upstreamLeft >= 0) " · 剩余 ${Numbers.money(upstreamLeft)}" else ""),
        ) {
            Text(
                "账本只给整账号总额，分不到哪一次对话；但它含官方价，是最准的那个数。",
                style = MaterialTheme.typography.bodySmall,
            )
            Button(
                onClick = { scope.launch { load(true) } },
                enabled = !loading,
            ) { Text(if (loading) "拉取中…" else "从上游刷新") }
        }

        SectionLabel("官方消耗")
        SectionCard(
            title = "估算",
            subtitle = if (officialDelta <= 0) "暂无增量" else "≈ ${Numbers.money(officialDelta)}",
        ) {
            Text(
                "账本增长值反推的差额（含我们没数到的部分），不是精确账单。"
                    + "官方模型与第三方走同一个 LLM 客户端，本地计数在上面的「官方模型」卡片里。",
                style = MaterialTheme.typography.bodySmall,
            )
        }

        if (error.isNotEmpty()) {
            Text(error, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error)
        }
        if (note.isNotEmpty()) {
            Text(note, style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (token.isEmpty()) {
            Text("提示：打开「增强 → MCP（能力桥）」后这里才有数据。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/* SPDX-License-Identifier: GPL-3.0 */
package plus.xiaoi.module.ui

import android.content.SharedPreferences
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import plus.xiaoi.module.core.config.ModelPreferences

/**
 * 主页：只读状态。
 *
 * 板块 = 卡外小标题 + 一组「分段圆角」的行卡片（行间 2dp，首尾大圆角）。
 */
@Composable
fun HomeScreen(
    prefs: SharedPreferences?,
    reloadKey: Int,
    onOpenEnhance: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val token = prefs?.getString(ModelPreferences.TOKEN, "").orEmpty()
    var snapshot by remember { mutableStateOf<BridgeRepo.Snapshot?>(null) }

    LaunchedEffect(token, reloadKey) {
        snapshot = BridgeRepo.snapshot(token)
    }

    // 配置服务没连上时也要能进页面：只说明原因，不拿整屏挡住。
    if (prefs == null) {
        Column(
            modifier = modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ServiceWaitCard()
        }
        return
    }
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        when (val s = snapshot) {
            null -> LoadingCard()
            else -> if (!s.reachable) {
                EmptyState(
                    icon = Icons.Filled.Warning,
                    title = "能力桥不可达",
                    body = s.error.ifEmpty { "桥没开、令牌不对，或小爱进程还没启动。" },
                    action = { Button(onClick = onOpenEnhance) { Text("去增强页检查") } },
                )
            } else {
                ReadySections(s, onOpenEnhance)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun LoadingCard(text: String = "正在连接能力桥…") {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
        ),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(24.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            LoadingIndicator()
            Text(text, style = MaterialTheme.typography.bodyLarge)
        }
    }
}

@Composable
private fun ReadySections(s: BridgeRepo.Snapshot, onOpenEnhance: () -> Unit) {
    StatusBanner(
        ok = s.hooksOn,
        title = if (s.hooksOn) "模型重定向已生效" else "模型重定向未安装",
        body = if (s.hooksOn) "小爱的请求已指向你的端点"
        else "配置未启用、版本不适配，或内核不可用。到「增强」开启或补齐参数",
    )

    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        StatTile("${s.toolsReadonly.size}", "只读档工具", Modifier.weight(1f))
        StatTile("${s.toolsFull.size}", "完整档工具", Modifier.weight(1f))
    }

    val cfg = s.config
    InfoGroup {
        listOf(
            "能力桥端口" to "${s.port}",
            "Rust 内核" to s.coreVersion.ifEmpty { "?" },
            "配置写入" to if (s.prefsWritable) "可写" else "只读（hook 侧代理）",
            "当前模型" to (cfg?.get("model") as? String).orEmpty().ifEmpty { "（未填）" },
        )
    }

    InfoGroup {
        listOf(
            "启用重定向" to if (cfg?.get("enabled") == true) "是" else "否",
            "端点" to (cfg?.get("endpointHost") as? String).orEmpty().ifEmpty { "（未填）" },
            "API Key" to if (cfg?.get("apiKeySet") == true) "已设置 ${cfg["apiKeyChars"]} 字符"
            else "未设置",
            "请求头标识" to if (cfg?.get("marker") == true) "开" else "关",
            "提示词模式" to (cfg?.get("promptMode") as? String).orEmpty().ifEmpty { "append" },
        )
    }

    val prompt = s.prompt
    val ph = (prompt?.get("placeholders") as? List<*>)?.joinToString(" ") { it.toString() }
    InfoGroup {
        listOf(
            "提示词长度" to "${prompt?.get("chars")} / ${prompt?.get("maxChars")}",
            "注入出口" to "${prompt?.get("exitsInstalled")} 处已挂上",
            "实际命中" to "${prompt?.get("injectionHits")} 次",
            "占位符" to if (ph.isNullOrEmpty()) "未使用" else ph,
        )
    }

    val note = prompt?.get("note") as? String
    if (!note.isNullOrEmpty()) InfoBanner(note, Icons.Filled.Check)

    SectionLabel("工具清单")
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
        ),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text("只读档", style = MaterialTheme.typography.titleMedium)
            MonoText(s.toolsReadonly.joinToString("\n").ifEmpty { "（无）" })
            val extra = s.toolsFull.filterNot { s.toolsReadonly.contains(it) }
            if (extra.isNotEmpty()) {
                Text("完整档额外", style = MaterialTheme.typography.titleMedium)
                MonoText(extra.joinToString("\n"))
            }
        }
    }

    Spacer(Modifier.size(4.dp))
    Button(onClick = onOpenEnhance, modifier = Modifier.fillMaxWidth()) {
        Text("去增强页修改")
    }
}

/** 一个板块：小标题 + 分段圆角的行组（行间取官方 SegmentedGap）。 */
@Composable
private fun InfoGroup(rows: () -> List<Pair<String, String>>) {
    val list = rows()
    if (list.isEmpty()) return
    RowGroup {
        list.forEachIndexed { i, (title, value) ->
            InfoCard(i, list.size, title, value)
        }
    }
}

/** 状态横幅：normal 用 tonal 底；异常用中性底 + error 色的图标与标题。 */
@Composable
private fun StatusBanner(ok: Boolean, title: String, body: String) {
    val container = if (ok) MaterialTheme.colorScheme.secondaryContainer
    else MaterialTheme.colorScheme.surfaceContainerHighest
    val content = if (ok) MaterialTheme.colorScheme.onSecondaryContainer
    else MaterialTheme.colorScheme.onSurface
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = container, contentColor = content),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Icon(
                if (ok) Icons.Filled.Check else Icons.Filled.Warning,
                contentDescription = null,
                tint = if (ok) content else MaterialTheme.colorScheme.error,
                modifier = Modifier.size(28.dp),
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (ok) content else MaterialTheme.colorScheme.error,
                )
                Text(body, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

/** 数字卡。 */
@Composable
private fun StatTile(value: String, label: String, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
        ),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                value,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** 没连上配置服务时：先转 2 秒（框架绑定需要一点时间），再把原因写清楚。 */
@Composable
private fun ServiceWaitCard() {
    var waited by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(2000)
        waited = true
    }
    if (waited) ServiceMissingCard() else LoadingCard("正在连接配置服务…")
}
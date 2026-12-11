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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import plus.xiaoi.module.core.config.ModelPreferences

/**
 * 增强页。
 *
 * 每个功能只占一行：右侧开关管开关，开关左侧整行点进二级页。参数不在这里铺开。
 */
@Composable
fun EnhanceScreen(
    prefs: SharedPreferences,
    reloadKey: Int,
    onOpen: (Detail) -> Unit,
    modifier: Modifier = Modifier,
    onMessage: (String) -> Unit,
) {
    val token = prefs.getString(ModelPreferences.TOKEN, "").orEmpty()
    val cfg = remember(prefs, reloadKey) { ModelPreferences.decode(prefs.all) }

    var bridgeEnabled by remember { mutableStateOf(prefs.getBoolean(ModelPreferences.BRIDGE, false)) }
    var memorySummary by remember { mutableStateOf("读取中…") }
    var bridgeSummary by remember { mutableStateOf("检查中…") }

    LaunchedEffect(token, reloadKey) {
        if (token.isEmpty()) {
            memorySummary = "需要先在 MCP 里生成令牌"
            bridgeSummary = "未启用"
            return@LaunchedEffect
        }
        val mem = BridgeRepo.memory(token)
        memorySummary = if (mem.error.isNotEmpty()) mem.error
        else "${mem.sections.size} 个小节 · ${mem.chars} 字符"

        val snap = BridgeRepo.snapshot(token)
        bridgeSummary = if (snap.reachable) {
            "可达 · 端口 ${snap.port} · 只读档 ${snap.toolsReadonly.size} 个工具"
        } else {
            "不可达 · ${snap.error}"
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        SectionLabel("增强项")
        GroupedCard {
            SwitchEntry(
                icon = Icons.Filled.Star,
                title = "第三方大模型",
                subtitle = if (cfg.model.isBlank()) "未配置 · 点此填端点与模型"
                else "${cfg.model} · ${hostOf(cfg.baseUrl)}",
                checked = cfg.enabled,
                onCheckedChange = { on ->
                    if (on && (cfg.baseUrl.isBlank() || cfg.model.isBlank() || cfg.apiKey.isBlank())) {
                        onMessage("参数没填完，先进详情页补齐")
                    } else {
                        writeFlag(prefs, ModelPreferences.ENABLED, on)
                        onMessage(if (on) "已开启，重启小爱生效" else "已关闭，回到官方模型")
                    }
                },
                onOpen = { onOpen(Detail.Model) },
            )
            GroupDivider(60.dp)
            EntryRow(
                icon = Icons.Filled.List,
                title = "记忆",
                subtitle = memorySummary,
                onClick = { onOpen(Detail.Memory) },
            )
            GroupDivider(60.dp)
            SwitchEntry(
                icon = Icons.Filled.Settings,
                title = "MCP（能力桥）",
                subtitle = bridgeSummary,
                checked = bridgeEnabled,
                onCheckedChange = { on ->
                    bridgeEnabled = on
                    if (on && token.isBlank()) {
                        writeString(prefs, ModelPreferences.TOKEN, newToken())
                    }
                    writeFlag(prefs, ModelPreferences.BRIDGE, on)
                    onMessage(if (on) "已启用，重启小爱生效" else "已关闭")
                },
                onOpen = { onOpen(Detail.Mcp) },
            )
        }

        SectionLabel("规划中")
        GroupedCard {
            PlannedRow("Skill", "把常用指令打包成可复用技能；缺编排与存储")
            GroupDivider()
            PlannedRow("更多 Agent 能力", "代问小爱、多轮 session、待办卡片；需绑小爱 CLI 通道")
            GroupDivider()
            PlannedRow("设备动作", "通知、打开应用、超级岛；需先补幂等键与确认令牌")
        }
    }
}

@Composable
private fun PlannedRow(title: String, body: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 16.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(
                body,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** 全宽修饰（Row 里没有 fillMaxWidth 的隐式，这里显式写清楚）。 */
private fun Modifier.fillMaxWidthCompat(): Modifier = this.then(Modifier.fillMaxWidth())

/** 32 位十六进制随机令牌。 */
fun newToken(): String {
    val bytes = ByteArray(16)
    java.security.SecureRandom().nextBytes(bytes)
    val sb = StringBuilder(32)
    for (b in bytes) sb.append(String.format("%02x", b))
    return sb.toString()
}

/** 只取 host（协议 + 主机 + 端口），不显示路径。 */
private fun hostOf(url: String): String {
    if (url.isBlank()) return "未配置端点"
    val scheme = url.indexOf("://")
    val start = if (scheme >= 0) scheme + 3 else 0
    val end = url.indexOf('/', start)
    return if (end > 0) url.substring(0, end) else url
}

private fun writeFlag(prefs: SharedPreferences, key: String, value: Boolean) {
    runCatching {
        prefs.edit().putBoolean(key, value)
            .putLong(ModelPreferences.REV, System.currentTimeMillis())
            .commit()
    }
}

private fun writeString(prefs: SharedPreferences, key: String, value: String) {
    runCatching {
        prefs.edit().putString(key, value)
            .putLong(ModelPreferences.REV, System.currentTimeMillis())
            .commit()
    }
}

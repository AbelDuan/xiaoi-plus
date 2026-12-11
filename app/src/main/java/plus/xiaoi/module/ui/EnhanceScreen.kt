/* SPDX-License-Identifier: GPL-3.0 */
package plus.xiaoi.module.ui

import android.content.SharedPreferences
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
 * 增强页：一级只放「状态摘要 + 一键开关 + 入口」。
 *
 * 复杂参数（端点、密钥、提示词、记忆正文、令牌与工具清单）都在二级页，
 * 一级页扫一眼就能知道每块什么状态，也不会被表单淹没。
 *
 * 一键开关直接写 prefs：关掉永远安全；开启前只做最低限度的完整性检查
 * （端点/模型/密钥都在），真正耗时的端点探测留给二级页的「保存」。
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
        bridgeSummary = when {
            snap.reachable -> "可达 · 端口 ${snap.port} · 只读档 ${snap.toolsReadonly.size} 个工具"
            else -> "不可达 · ${snap.error}"
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // ---- 第三方大模型 ----
        SectionCard(title = "第三方大模型", subtitle = "把主对话指到你自己的 OpenAI 兼容端点") {
            SwitchRow(
                headline = "启用重定向",
                supporting = "关掉即回到小爱官方模型，已填内容保留",
                checked = cfg.enabled,
                onCheckedChange = { on ->
                    if (on && (cfg.baseUrl.isBlank() || cfg.model.isBlank() || cfg.apiKey.isBlank())) {
                        onMessage("参数没填完，先进「模型参数」补齐")
                    } else {
                        writeFlag(prefs, ModelPreferences.ENABLED, on)
                        onMessage(if (on) "已开启，重启小爱生效" else "已关闭，回到官方模型")
                    }
                },
            )
            SettingsEntry(
                title = "模型参数",
                summary = if (cfg.model.isBlank()) "未配置"
                else "${cfg.model} · ${hostOf(cfg.baseUrl)}",
                onClick = { onOpen(Detail.Model) },
            )
        }

        // ---- 记忆 ----
        SectionCard(title = "记忆", subtitle = "小爱按 ## 小节维护的 MEMORY.md") {
            SettingsEntry(
                title = "编辑记忆",
                summary = memorySummary,
                onClick = { onOpen(Detail.Memory) },
            )
        }

        // ---- MCP ----
        SectionCard(title = "MCP（能力桥）", subtitle = "让外部客户端读取并操作本模块") {
            SwitchRow(
                headline = "启用能力桥",
                supporting = "独立于重定向：重定向关着也能用",
                checked = bridgeEnabled,
                onCheckedChange = { on ->
                    bridgeEnabled = on
                    if (on && token.isBlank()) {
                        writeString(prefs, ModelPreferences.TOKEN, newToken())
                    }
                    writeFlag(prefs, ModelPreferences.BRIDGE, on)
                    onMessage(if (on) "已启用，重启小爱生效" else "已关闭")
                },
            )
            SettingsEntry(
                title = "令牌与工具",
                summary = bridgeSummary,
                onClick = { onOpen(Detail.Mcp) },
            )
        }

        PlannedCard()
    }
}

/**
 * 规划中的能力。
 *
 * 写出来是为了让「没有」成为可见的事实，而不是让用户以为藏在某个角落。
 * 每一项都对应已经打好的地基（协议层 / 翻译层），落地时不需要重做架构。
 */
@Composable
private fun PlannedCard() {
    SectionCard(title = "Skill · Agent · 设备动作", subtitle = "地基已就位，后续版本接入") {
        PlannedItem(
            "Skill",
            "把常用指令打包成可复用技能；协议层已有工具注册与档位，缺的是编排与存储。",
        )
        PlannedItem(
            "更多 Agent 能力",
            "代问小爱（让它执行一句话）、多轮 session、待办卡片；需要绑定小爱内部 CLI 通道。",
        )
        PlannedItem(
            "设备动作",
            "通知、打开应用、超级岛；需要先补幂等键与确认令牌，避免重复执行。",
        )
    }
}

@Composable
private fun PlannedItem(title: String, body: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        Text(
            body,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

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

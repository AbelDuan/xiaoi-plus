/* SPDX-License-Identifier: GPL-3.0 */
package plus.xiaoi.module.ui

import android.content.SharedPreferences
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.unit.dp
import plus.xiaoi.module.core.config.ModelPreferences

/**
 * 主页：只回答一个问题——现在什么状态。
 *
 * 这里刻意不放任何写操作：要改东西去「增强」。看和改分开，避免误触，
 * 也让这一页可以随便点开、不会改坏任何东西。
 */
@Composable
fun HomeScreen(
    prefs: SharedPreferences,
    reloadKey: Int,
    onOpenEnhance: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val token = prefs.getString(ModelPreferences.TOKEN, "").orEmpty()
    var snapshot by remember { mutableStateOf<BridgeRepo.Snapshot?>(null) }

    LaunchedEffect(token, reloadKey) {
        snapshot = BridgeRepo.snapshot(token)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val s = snapshot
        when {
            s == null -> LoadingBlock("正在连接能力桥…")
            !s.reachable -> DownBlock(s.error, onOpenEnhance)
            else -> ReadyBlock(s, onOpenEnhance)
        }
    }
}

@Composable
private fun LoadingBlock(text: String) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        CircularProgressIndicator()
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun DownBlock(error: String, onOpenEnhance: () -> Unit) {
    SectionCard(title = "能力桥不可达", subtitle = error, tone = CardTone.Warn) {
        Text(
            "桥没开、令牌不对，或小爱进程还没启动。到「增强 → MCP」确认开关与令牌，" +
                "保存后重启小爱生效。",
            style = MaterialTheme.typography.bodySmall,
        )
        Button(onClick = onOpenEnhance, modifier = Modifier.fillMaxWidth()) {
            Text("去增强页")
        }
    }
}

@Composable
private fun ReadyBlock(s: BridgeRepo.Snapshot, onOpenEnhance: () -> Unit) {
    SectionCard(
        title = "运行状态",
        subtitle = "能力桥端口 ${s.port} · 内核 ${s.coreVersion}",
    ) {
        StatusPill(s.hooksOn, "模型重定向已安装", "模型重定向未安装")
        StatusPill(
            s.prefsWritable,
            "配置可写（App 进程）",
            "配置只读（hook 侧代理）",
            warnOnFalse = false,
        )
        KeyValueRow("只读档工具", "${s.toolsReadonly.size} 个")
        KeyValueRow("完整档工具", "${s.toolsFull.size} 个")
    }

    val cfg = s.config
    SectionCard(title = "当前配置", subtitle = "密钥只显示长度，端点只显示 host") {
        if (cfg == null) {
            EmptyHint("读取失败")
        } else {
            KeyValueRow("启用重定向", if (cfg["enabled"] == true) "是" else "否")
            KeyValueRow("模型", (cfg["model"] as? String).orEmpty().ifEmpty { "（未填）" }, mono = true)
            KeyValueRow("端点", (cfg["endpointHost"] as? String).orEmpty().ifEmpty { "（未填）" })
            KeyValueRow(
                "API Key",
                if (cfg["apiKeySet"] == true) "已设置 ${cfg["apiKeyChars"]} 字符" else "未设置",
            )
            KeyValueRow("请求头标识", if (cfg["marker"] == true) "开" else "关")
            KeyValueRow("提示词模式", (cfg["promptMode"] as? String).orEmpty())
            Button(onClick = onOpenEnhance, modifier = Modifier.fillMaxWidth()) {
                Text("去增强页修改")
            }
        }
    }

    val prompt = s.prompt
    SectionCard(title = "提示词", subtitle = "占位符在注入那一刻渲染") {
        if (prompt == null) {
            EmptyHint("读取失败")
        } else {
            KeyValueRow("长度", "${prompt["chars"]} / ${prompt["maxChars"]}")
            KeyValueRow("注入出口", "${prompt["exitsInstalled"]} 处已挂上")
            KeyValueRow("实际命中", "${prompt["injectionHits"]} 次")
            val ph = (prompt["placeholders"] as? List<*>)?.joinToString(" ") { it.toString() }
            KeyValueRow("占位符", if (ph.isNullOrEmpty()) "未使用" else ph, mono = true)
            val note = prompt["note"] as? String
            if (!note.isNullOrEmpty()) {
                Text(
                    note,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    SectionCard(title = "工具清单", subtitle = "只读档 = 小爱自己看到的；完整档 = 本地客户端可用") {
        Text("只读档", style = MaterialTheme.typography.labelMedium)
        MonoText(s.toolsReadonly.joinToString("\n").ifEmpty { "（无）" })
        val extra = s.toolsFull.filterNot { s.toolsReadonly.contains(it) }
        if (extra.isNotEmpty()) {
            Text("完整档额外", style = MaterialTheme.typography.labelMedium)
            MonoText(extra.joinToString("\n"))
        }
    }
}

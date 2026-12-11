/* SPDX-License-Identifier: GPL-3.0 */
package plus.xiaoi.module.ui

import android.content.SharedPreferences
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.material3.Icon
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
 * 主页：只读状态。分成「状态横幅 → 两个数字卡 → 设备信息 → 当前配置 → 提示词 → 工具」。
 *
 * 分组卡里的每一行用细分割线隔开，板块标题放在卡外——和系统设置页的习惯一致。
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
            .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        when (val s = snapshot) {
            null -> LoadingSection()
            else -> if (!s.reachable) {
                DownSection(s.error, onOpenEnhance)
            } else {
                ReadySections(s, onOpenEnhance)
            }
        }
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun LoadingSection() {
    SectionLabel("状态")
    GroupedCard {
        Row(
            modifier = Modifier.fillMaxWidth().padding(24.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            androidx.compose.material3.LoadingIndicator()
            Text("正在连接能力桥…", style = MaterialTheme.typography.bodyLarge)
        }
    }
}

@Composable
private fun DownSection(error: String, onOpenEnhance: () -> Unit) {
    EmptyState(
        icon = Icons.Filled.Warning,
        title = "能力桥不可达",
        body = error.ifEmpty { "桥没开、令牌不对，或小爱进程还没启动。" },
        action = { Button(onClick = onOpenEnhance) { Text("去增强页检查") } },
    )
}

@Composable
private fun ReadySections(s: BridgeRepo.Snapshot, onOpenEnhance: () -> Unit) {
    // ---- 状态横幅 ----
    StatusBanner(
        ok = s.hooksOn,
        title = if (s.hooksOn) "模型重定向已生效" else "模型重定向未安装",
        body = if (s.hooksOn) "小爱的请求已指向你的端点"
        else "配置未启用、版本不适配，或内核不可用。到「增强」开启或补齐参数",
    )

    // ---- 两个数字 ----
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        StatTile("${s.toolsReadonly.size}", "只读档工具", Modifier.weight(1f))
        StatTile("${s.toolsFull.size}", "完整档工具", Modifier.weight(1f))
    }

    // ---- 设备信息 ----
    val cfg = s.config
    SectionLabel("设备信息")
    GroupedCard {
        InfoLine("能力桥端口", "${s.port}")
        GroupDivider()
        InfoLine("Rust 内核", s.coreVersion.ifEmpty { "?" })
        GroupDivider()
        InfoLine("配置写入", if (s.prefsWritable) "可写" else "只读（hook 侧代理）")
        GroupDivider()
        InfoLine("当前模型", (cfg?.get("model") as? String).orEmpty().ifEmpty { "（未填）" })
    }

    // ---- 当前配置 ----
    SectionLabel("当前配置")
    GroupedCard {
        InfoLine("启用重定向", if (cfg?.get("enabled") == true) "是" else "否")
        GroupDivider()
        InfoLine("端点", (cfg?.get("endpointHost") as? String).orEmpty().ifEmpty { "（未填）" })
        GroupDivider()
        InfoLine(
            "API Key",
            if (cfg?.get("apiKeySet") == true) "已设置 ${cfg["apiKeyChars"]} 字符" else "未设置",
        )
        GroupDivider()
        InfoLine("请求头标识", if (cfg?.get("marker") == true) "开" else "关")
        GroupDivider()
        InfoLine("提示词模式", (cfg?.get("promptMode") as? String).orEmpty())
    }

    // ---- 提示词 ----
    val prompt = s.prompt
    SectionLabel("提示词")
    GroupedCard {
        InfoLine("长度", "${prompt?.get("chars")} / ${prompt?.get("maxChars")}")
        GroupDivider()
        InfoLine("注入出口", "${prompt?.get("exitsInstalled")} 处已挂上")
        GroupDivider()
        InfoLine("实际命中", "${prompt?.get("injectionHits")} 次")
        val ph = (prompt?.get("placeholders") as? List<*>)?.joinToString(" ") { it.toString() }
        GroupDivider()
        InfoLine("占位符", if (ph.isNullOrEmpty()) "未使用" else ph)
    }
    val note = prompt?.get("note") as? String
    if (!note.isNullOrEmpty()) {
        androidx.compose.foundation.layout.Spacer(Modifier.padding(top = 6.dp))
        InfoBanner(note, Icons.Filled.Check)
    }

    // ---- 工具 ----
    SectionLabel("工具清单")
    GroupedCard {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text("只读档", style = MaterialTheme.typography.titleSmall)
            MonoText(s.toolsReadonly.joinToString("\n").ifEmpty { "（无）" })
            val extra = s.toolsFull.filterNot { s.toolsReadonly.contains(it) }
            if (extra.isNotEmpty()) {
                Text("完整档额外", style = MaterialTheme.typography.titleSmall)
                MonoText(extra.joinToString("\n"))
            }
        }
    }

    Button(
        onClick = onOpenEnhance,
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
    ) {
        Text("去增强页修改")
    }
}

/** 状态横幅：tonal 卡片，一眼看出装没装上。 */
@Composable
private fun StatusBanner(ok: Boolean, title: String, body: String) {
    // 正常态用次级容器色；异常态不铺满红底（太吵），改成中性底 + error 色的图标与标题，
    // 与系统设置页的做法一致：一眼能看出不对，但不抢整屏注意力。
    val container = if (ok) MaterialTheme.colorScheme.secondaryContainer
    else MaterialTheme.colorScheme.surfaceContainerHighest
    val content = if (ok) MaterialTheme.colorScheme.onSecondaryContainer
    else MaterialTheme.colorScheme.onSurface
    Card(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = container, contentColor = content),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(20.dp),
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
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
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

/**
 * 分组卡内的一行信息：**标题在上、值在下**，都左对齐。
 *
 * 参考稿（系统设置类应用）就是这么排的：左边标题右对齐数值的表格感不适用于
 * 「值可能很长且需要换行」的场景（比如一段模型名、一段包名）。
 */
@Composable
private fun InfoLine(title: String, value: String) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

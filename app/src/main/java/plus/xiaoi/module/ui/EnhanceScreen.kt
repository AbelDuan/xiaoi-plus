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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

/**
 * 增强页：所有「主动改动」都在这。
 *
 * 顺序按「用了马上就有效果」排：先换模型（最常用），再改记忆，最后接外部 MCP。
 * 还没实现的 Skill / Agent 单独一块写清楚「规划中」，不假装有。
 */
@Composable
fun EnhanceScreen(
    prefs: SharedPreferences,
    reloadKey: Int,
    modifier: Modifier = Modifier,
    onMessage: (String) -> Unit,
) {
    val context = LocalContext.current

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ModelCard(prefs = prefs, context = context, onMessage = onMessage)

        MemoryCard(prefs = prefs, reloadKey = reloadKey, onMessage = onMessage)

        BridgeCard(prefs = prefs, reloadKey = reloadKey, onMessage = onMessage)

        PlannedCard()
    }
}

/**
 * 规划中的能力。
 *
 * 这些写出来是为了让「没有」变成可见的事实，而不是让用户以为藏在某个角落。
 * 每一项都对应已经打好的地基（协议层 / 翻译层），落地时不需要重做架构。
 */
@Composable
private fun PlannedCard() {
    SectionCard(
        title = "Skill · Agent · 设备动作",
        subtitle = "地基已就位，界面在后续版本接入",
    ) {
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
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

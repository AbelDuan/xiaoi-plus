/* SPDX-License-Identifier: GPL-3.0 */
package plus.xiaoi.module.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AssistChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import plus.xiaoi.module.ConfigRelay
import plus.xiaoi.module.core.Contract
import plus.xiaoi.module.core.config.ModelPreferences

/**
 * 「增强 → MCP（能力桥）」。
 *
 * 这一页管的是「外部能不能连进来」：开关、令牌、端口、有哪些工具。
 * 它和模型重定向是两件事——桥关着，重定向照常工作；反过来也一样。
 */
@Composable
fun BridgeCard(
    prefs: SharedPreferences,
    reloadKey: Int,
    onMessage: (String) -> Unit,
) {
    val context = LocalContext.current
    var enabled by remember {
        mutableStateOf(prefs.getBoolean(ModelPreferences.BRIDGE, false))
    }
    var token by remember {
        mutableStateOf(prefs.getString(ModelPreferences.TOKEN, "").orEmpty())
    }
    var snapshot by remember { mutableStateOf<BridgeRepo.Snapshot?>(null) }

    LaunchedEffect(reloadKey, enabled, token) {
        snapshot = BridgeRepo.snapshot(token)
    }

    SectionCard(
        title = "MCP（能力桥）",
        subtitle = "让外部客户端（adb 转发 / 桌面 AI）读取并操作本模块",
    ) {
        SwitchRow(
            headline = "启用能力桥（8771）",
            supporting = "独立于模型重定向：重定向关着也能用",
            checked = enabled,
            onCheckedChange = { on ->
                enabled = on
                if (on && token.isBlank()) token = newToken()
                save(prefs, on, token)
                onMessage(if (on) "已启用，重启小爱生效" else "已关闭")
            },
        )

        if (enabled) {
            OutlinedTextField(
                value = token,
                onValueChange = {
                    token = it.trim()
                    save(prefs, true, token)
                },
                label = { Text("访问令牌") },
                singleLine = true,
                supportingText = { Text("注册到小爱时自动带上；外部客户端需带 Bearer") },
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AssistChip(
                    onClick = {
                        token = newToken()
                        save(prefs, true, token)
                        onMessage("令牌已更换，重启小爱生效")
                    },
                    label = { Text("重新生成") },
                )
                AssistChip(
                    onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE)
                            as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("xiaoi token", token))
                        onMessage("令牌已复制")
                    },
                    label = { Text("复制令牌") },
                )
            }
        }

        val s = snapshot
        StatusPill(
            s?.reachable == true,
            "桥可达 · 端口 ${s?.port ?: 0}",
            "桥不可达（未启用 / 未重启 / 令牌不符）",
            warnOnFalse = false,
        )
        KeyValueRow("能力桥（小爱进程）", "${Contract.BRIDGE_PORT}")
        KeyValueRow(
            "写 relay（App 进程）",
            if (ConfigRelay.port() > 0) "${ConfigRelay.port()} · 运行中" else "未运行",
        )

        if (s != null && s.reachable) {
            Text("只读档 ${s.toolsReadonly.size} 个工具", style = MaterialTheme.typography.labelMedium)
            MonoText(s.toolsReadonly.joinToString("\n"))
            val extra = s.toolsFull.filterNot { s.toolsReadonly.contains(it) }
            if (extra.isNotEmpty()) {
                Text("完整档额外", style = MaterialTheme.typography.labelMedium)
                MonoText(extra.joinToString("\n"))
            }
        }

        Text(
            "小爱自动注册用只读档：语音助手不该能改自己的配置。" +
                "模型 / 记忆 / 提示词的写类工具只在完整档（?profile=full）可用。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        MonoText(
            "adb forward tcp:19001 tcp:${Contract.BRIDGE_PORT}\n" +
                "curl -H 'Authorization: Bearer <令牌>' \\\n" +
                "  http://127.0.0.1:19001/health",
        )
    }
}

/** 32 位十六进制随机令牌。 */
private fun newToken(): String {
    val bytes = ByteArray(16)
    java.security.SecureRandom().nextBytes(bytes)
    val sb = StringBuilder(32)
    for (b in bytes) sb.append(String.format("%02x", b))
    return sb.toString()
}

/** 直接写 prefs（本进程就是写入方，不需要走 relay）。 */
private fun save(prefs: SharedPreferences, enabled: Boolean, token: String) {
    runCatching {
        prefs.edit()
            .putBoolean(ModelPreferences.BRIDGE, enabled)
            .putString(ModelPreferences.TOKEN, token)
            .putLong(ModelPreferences.REV, System.currentTimeMillis())
            .commit()
    }
}

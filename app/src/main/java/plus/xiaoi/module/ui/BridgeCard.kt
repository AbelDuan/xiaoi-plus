/* SPDX-License-Identifier: GPL-3.0 */
package plus.xiaoi.module.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
 * 这一页管的是「外部能不能连进来」：开关、令牌、端口、有哪些工具、怎么连。
 * 它和模型重定向是两件事——桥关着，重定向照常工作；反过来也一样。
 *
 * 全部塞在一张卡里既长又难扫，所以按动作切成五段（卡外小标题 + 卡内一组），
 * 顺序就是用户的思路：先开开关，再拿令牌，然后确认端口、看有哪些工具、最后连。
 * 令牌段整段跟着开关出现/消失——关着的时候重排令牌没有意义。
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

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionLabel("开关")
        SectionCard(
            title = "能力桥",
            subtitle = "让外部客户端（adb 转发 / 桌面 AI）读取并操作本模块",
        ) {
            SwitchRow(
                headline = "启用能力桥（8771）",
                supporting = "独立于模型重定向：重定向关着也能用",
                checked = enabled,
                onCheckedChange = { on ->
                    enabled = on
                    // 首次启用顺手生成令牌：否则用户开着桥却拿到一个连不上的空壳。
                    if (on && token.isBlank()) token = newToken()
                    save(prefs, on, token)
                    onMessage(if (on) "已启用，重启小爱生效" else "已关闭")
                },
            )
        }

        if (enabled) {
            SectionLabel("访问令牌")
            SectionCard(
                title = "令牌",
                subtitle = "注册到小爱时自动带上；外部客户端要带同样的 Bearer",
            ) {
                OutlinedTextField(
                    value = token,
                    onValueChange = {
                        token = it.trim()
                        save(prefs, true, token)
                    },
                    label = { Text("访问令牌") },
                    singleLine = true,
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
        }

        SectionLabel("端口")
        // 两个都是「连哪儿」的事实，用紧凑的信息行卡片并排贴近，不各占一张大卡。
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            InfoCard(rowPos(0, 2), "能力桥（小爱进程）", "${Contract.BRIDGE_PORT}")
            InfoCard(
                rowPos(1, 2),
                "写 relay（App 进程）",
                if (ConfigRelay.port() > 0) "${ConfigRelay.port()} · 运行中" else "未运行",
            )
        }

        SectionLabel("工具")
        SectionCard(
            title = "可用工具",
            subtitle = "桥可达时才列得出来",
        ) {
            val s = snapshot
            // 还没拿到快照时说「检查中」，别先闪一句「桥不可达」吓人。
            StatusPill(
                on = s?.reachable == true,
                onText = "桥可达 · 端口 ${s?.port ?: 0}",
                offText = if (s == null) "检查中…" else "桥不可达（未启用 / 未重启 / 令牌不符）",
                warnOnFalse = false,
            )
            if (s != null && s.reachable) {
                Text("只读档 ${s.toolsReadonly.size} 个工具", style = MaterialTheme.typography.labelMedium)
                MonoText(s.toolsReadonly.joinToString("\n"))
                val extra = s.toolsFull.filterNot { s.toolsReadonly.contains(it) }
                if (extra.isNotEmpty()) {
                    Text("完整档额外", style = MaterialTheme.typography.labelMedium)
                    MonoText(extra.joinToString("\n"))
                }
                Text(
                    "小爱自动注册用只读档：语音助手不该能改自己的配置。" +
                        "模型 / 记忆 / 提示词的写类工具只在完整档（?profile=full）可用。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                EmptyHint(if (s == null) "检查中…" else s.error.ifEmpty { "检查中…" })
            }
        }

        SectionLabel("外部客户端")
        SectionCard(
            title = "连接示例",
            subtitle = "先 adb 转发到本机，再按 MCP 协议调用",
        ) {
            MonoText(
                "adb forward tcp:19001 tcp:${Contract.BRIDGE_PORT}\n" +
                    "curl -H 'Authorization: Bearer <令牌>' \\\n" +
                    "  http://127.0.0.1:19001/health",
            )
        }
    }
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

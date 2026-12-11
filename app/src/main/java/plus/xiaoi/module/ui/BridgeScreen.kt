/* SPDX-License-Identifier: GPL-3.0 */
package plus.xiaoi.module.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
 * 能力桥：开关、令牌、端口、档位说明。
 *
 * 这一页每改一次都要「保存 + 重启小爱」才生效——配置是在小爱进程启动时读的。
 * 界面直接把这句话写在卡片里，而不是让用户自己猜。
 */
@Composable
fun BridgeScreen(
    prefs: SharedPreferences,
    reloadKey: Int,
    modifier: Modifier = Modifier,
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

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SectionCard(
            title = "能力桥",
            subtitle = "让小爱自己、以及 adb 转发后的本地客户端读取模块状态（只读档）",
        ) {
            ListItem(
                headlineContent = { Text("启用能力桥（8771）") },
                supportingContent = { Text("独立于模型重定向：重定向关着也能用") },
                trailingContent = {
                    Switch(
                        checked = enabled,
                        onCheckedChange = { on ->
                            enabled = on
                            val t = if (on && token.isBlank()) (0 until 16)
                                .joinToString("") {
                                    Integer.toHexString((Math.random() * 16).toInt())
                                } else token
                            token = t
                            save(prefs, on, t)
                            onMessage(if (on) "已启用，保存后重启小爱生效" else "已关闭")
                        },
                    )
                },
                tonalElevation = 0.dp,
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
                            val t = (0 until 16)
                                .joinToString("") {
                                    Integer.toHexString((Math.random() * 16).toInt())
                                }
                            token = t
                            save(prefs, true, t)
                            onMessage("令牌已更换，保存后重启小爱生效")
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

        SectionCard(title = "端口", subtitle = "两个服务端都只绑 127.0.0.1，跨设备请用 adb forward") {
            KeyValueRow("能力桥（小爱进程）", "8771 · 首选")
            KeyValueRow(
                "写 relay（App 进程）",
                if (ConfigRelay.port() > 0) "${ConfigRelay.port()} · 运行中" else "未运行",
            )
            val s = snapshot
            if (s != null && s.reachable) {
                KeyValueRow("实测端口", "${s.port}", mono = true)
            }
        }

        val s = snapshot
        SectionCard(title = "档位", subtitle = "默认只读；完整档必须显式 ?profile=full") {
            StatusPill(
                s?.reachable == true,
                "桥可达",
                "桥不可达（未启用 / 未重启 / 令牌不符）",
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
            } else {
                EmptyHint("连接上之后会显示各档位里的工具")
            }
            Text(
                "小爱自动注册用只读档：语音助手不该能改自己的配置。" +
                    "模型 / 标识 / 提示词的写类工具只在完整档可用。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        SectionCard(title = "外部客户端怎么连", subtitle = "adb forward + Bearer 令牌") {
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

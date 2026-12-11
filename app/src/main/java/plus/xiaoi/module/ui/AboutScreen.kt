/* SPDX-License-Identifier: GPL-3.0 */
package plus.xiaoi.module.ui

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import plus.xiaoi.module.core.Contract
import plus.xiaoi.module.hook.NativeCore

/** 关于：版本、已适配的小爱版本、许可。全部来自真实调用，不写死。 */
@Composable
fun AboutScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val apkVersion = remember(context) { versionName(context) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SectionCard(title = "版本") {
            KeyValueRow("APK", apkVersion, mono = true)
            KeyValueRow(
                "Rust 内核",
                NativeCore.version().ifEmpty { "未加载（${NativeCore.loadError()}）" },
                mono = true,
            )
            KeyValueRow("能力桥端口", "${Contract.BRIDGE_PORT}")
            KeyValueRow("写 relay 端口", "${Contract.RELAY_PORT}")
            KeyValueRow("MCP 协议", Contract.MCP_PROTOCOL, mono = true)
        }

        SectionCard(
            title = "已适配的小爱版本",
            subtitle = "小爱每次升级都重新混淆，版本对不上会拒绝安装（安全，但功能停摆）",
        ) {
            val list = NativeCore.safeSupportedList()
                .split(',')
                .map { it.trim() }
                .filter { it.isNotEmpty() }
            if (list.isEmpty()) {
                EmptyHint("内核未加载，读不到映射表")
            } else {
                list.forEach { v ->
                    Text("· $v", style = MaterialTheme.typography.bodyMedium)
                }
            }
        }

        SectionCard(title = "许可") {
            Text("模块与设置页：GPL-3.0", style = MaterialTheme.typography.bodyMedium)
            Text(
                "SDK（sdk-protocol / sdk-client）：Apache-2.0，可独立引用",
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                "派生于 libxposed modern API 102；不包含任何小爱官方代码或资源。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun versionName(context: Context): String = runCatching {
    context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "?"
}.getOrDefault("?")

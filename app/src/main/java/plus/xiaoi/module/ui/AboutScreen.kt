/* SPDX-License-Identifier: GPL-3.0 */
package plus.xiaoi.module.ui

import android.content.Context
import android.content.SharedPreferences
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import plus.xiaoi.module.core.Contract
import plus.xiaoi.module.core.SdkInfo
import plus.xiaoi.module.core.config.ModelPreferences
import plus.xiaoi.sdk.kernel.XiaoiCore

/**
 * 关于：版本、适配列表、数据入口（日志 / 导出）、作者与许可。
 *
 * 日志和导出都只是「入口行」，点进去才展开——关于页本身保持可扫读。
 */
@Composable
fun AboutScreen(
    prefs: SharedPreferences?,
    reloadKey: Int,
    modifier: Modifier = Modifier,
    onMessage: (String) -> Unit = {},
    onOpenDetail: (Detail) -> Unit = {},
) {
    val context = LocalContext.current
    val apkVersion = remember(context) { versionName(context) }
    // 映射表内容要跨 JNI 读，放到 remember 里，别每次重组都读一遍。
    val supportedList = remember { XiaoiCore.safeSupportedList() }
    val token = prefs?.getString(ModelPreferences.TOKEN, "").orEmpty()
    val scope = rememberCoroutineScope()
    var pendingExport by remember { mutableStateOf<String?>(null) }

    // 落盘交给系统的「创建文档」选择器：用户自己决定放哪，应用不需要存储权限。
    val saver = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/markdown"),
    ) { uri ->
        val text = pendingExport
        pendingExport = null
        if (uri != null && text != null) {
            scope.launch {
                val err = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openOutputStream(uri)?.use {
                            it.write(text.toByteArray())
                        } ?: throw IllegalStateException("无法打开目标文件")
                    }.exceptionOrNull()?.let { "写入失败：${it.message}" } ?: ""
                }
                onMessage(if (err.isEmpty()) "已导出" else err)
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (prefs == null) ServiceMissingCard()

        SectionLabel("版本")
        RowGroup {
            InfoCard(0, 4, "APK 版本", apkVersion)
            // 只有这一个对外版本。SDK 就是内核（协议 + 内核 + 宿主适配层一起发版），
            // 所以这里不再单列第二行「内核版本」——那会让用户以为有两样东西要分别升级。
            InfoCard(1, 4, "SDK 版本", SdkInfo.VERSION)
            InfoCard(2, 4, "MCP 端口", "${Contract.BRIDGE_PORT}")
            InfoCard(3, 4, "MCP 协议", Contract.MCP_PROTOCOL)
        }

        SectionLabel("已适配的小爱版本")
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.medium,
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            ),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                val list = supportedList
                    .split(',')
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                if (list.isEmpty()) {
                    Text(
                        "SDK 未加载，读不到适配表",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    list.forEach { v ->
                        Text(
                            v,
                            style = MaterialTheme.typography.bodyLarge.copy(
                                fontFamily = FontFamily.Monospace,
                            ),
                        )
                    }
                    Text(
                        "小爱每次升级都会重新混淆，版本对不上默认拒绝安装；" +
                            "确需尝试可在「增强 → 第三方大模型」打开手动安装。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        SectionLabel("数据")
        RowGroup {
            EntryCard(
                index = 0,
                count = 2,
                icon = XiaoiIcons.ReceiptLong,
                title = "日志",
                subtitle = "模块运行日志（进程内环形缓冲，最多 300 条）",
                onClick = { onOpenDetail(Detail.Logs) },
            )
            EntryCard(
                index = 1,
                count = 2,
                icon = XiaoiIcons.FileDownload,
                title = "导出数据",
                subtitle = "记忆 + 工具清单 + 能力状态（Markdown）",
                onClick = {
                    scope.launch {
                        val doc = Exporter.build(context, token)
                        if (doc.error.isNotEmpty()) {
                            onMessage(doc.error)
                        } else {
                            pendingExport = doc.content
                            saver.launch(doc.fileName)
                        }
                    }
                },
            )
        }

        SectionLabel("作者与许可")
        RowGroup {
            InfoCard(0, 2, "作者", "轩辕落雪")
            InfoCard(1, 2, "项目", "github.com/xuanyuanluoxue/xiaoi-plus")
        }
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.medium,
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            ),
        ) {
            Text(
                "模块与设置页 GPL-3.0；协议与客户端组件（sdk-protocol / sdk-client）" +
                    "Apache-2.0，可独立引用。基于 libxposed modern API 102，" +
                    "不包含任何小爱官方代码或资源。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(20.dp),
            )
        }

        SectionLabel("支持")
        RowGroup {
            // 只放一行入口：三个渠道（GitHub Sponsors / 爱发电 / 微信收款码）在二级页里，
            // 关于页本来就长，常驻三行会把版本与数据挤下去。
            EntryCard(
                index = 0,
                count = 1,
                icon = XiaoiIcons.VolunteerActivism,
                title = "支持小爱plus",
                subtitle = "GitHub Sponsors · 爱发电 · 微信收款码",
                onClick = { onOpenDetail(Detail.Support) },
            )
        }
    }
}

private fun versionName(context: Context): String = runCatching {
    context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "?"
}.getOrDefault("?")

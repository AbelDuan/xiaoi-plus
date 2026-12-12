/* SPDX-License-Identifier: GPL-3.0 */
package plus.xiaoi.module.ui

import android.content.SharedPreferences
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import plus.xiaoi.module.RootShell
import plus.xiaoi.module.core.config.ConfigProvider
import plus.xiaoi.module.hook.NativeCore

/**
 * 设置（二级页）。
 *
 * 现在只有一条真需求：**root 权限的检测与说明**——因为「重启超级小爱」要把
 * `com.miui.voiceassist` 强制停掉，普通应用没有这个权限，只能走 `su`。
 *
 * 检测是显式的（进来探一次 + 手动重探），不做「后台偷偷 su」：root 授权属于用户该知情、
 * 该控制的事，界面上必须能看见当前状态，而不是点了按钮才发现没权限。
 */
@Composable
fun SettingsScreen(
    prefs: SharedPreferences?,
    modifier: Modifier = Modifier,
    onMessage: (String) -> Unit = {},
    onRequestRestart: () -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var root by remember { mutableStateOf<RootShell.State>(RootShell.State.Checking) }
    var busy by remember { mutableStateOf(false) }

    fun probe() {
        scope.launch {
            busy = true
            root = RootShell.State.Checking
            root = RootShell.check()
            busy = false
        }
    }

    // 三样都要问系统（PackageManager / JNI），一律放到 IO 里做一次，
    // 组合期只读状态——首次进页面时这条最容易把主线程拖出 100ms。
    var targetVersion by remember { mutableStateOf("…") }
    var rootManager by remember { mutableStateOf<String?>(null) }
    var coreVersion by remember { mutableStateOf("…") }

    LaunchedEffect(Unit) {
        root = RootShell.check()
    }
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            coreVersion = NativeCore.version().ifEmpty { "未加载" }
            rootManager = RootShell.manager(context)
            targetVersion = runCatching {
                context.packageManager
                    .getPackageInfo(ConfigProvider.Scope.DEFAULT_TARGET, 0)
                    .versionName ?: "?"
            }.getOrDefault("未安装")
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SectionLabel("Root")
        SectionCard(
            title = "Root 权限",
            subtitle = "「重启超级小爱」要把 com.miui.voiceassist 强制停掉，普通应用做不到，只能走 su",
        ) {
            val granted = root is RootShell.State.Granted
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatusPill(
                    on = granted,
                    onText = "已授权",
                    offText = if (root is RootShell.State.Checking) "检测中…" else "未授权",
                    warnOnFalse = root is RootShell.State.Denied,
                )
            }
            when (val s = root) {
                RootShell.State.Checking -> EmptyHint("正在调用 su 确认身份…")
                is RootShell.State.Granted -> EmptyHint("su 返回：${s.who}")
                is RootShell.State.Denied -> {
                    EmptyHint(s.reason)
                    EmptyHint(
                        if (rootManager != null) {
                            "在「$rootManager」里给本应用授权：超级用户 → 添加应用 → 选「小爱plus」；" +
                                "如果管理器开了「隐藏 su / SUSFS」，还要对本应用放行。" +
                                "授权后回到这里点下面的按钮重试。"
                        } else {
                            "没检测到 root 管理器（KernelSU / Magisk / APatch），这台设备大概没 root，" +
                                "而重启小爱必须要 root。"
                        },
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { probe() }, enabled = !busy) {
                    Text(
                        when {
                            busy -> "检测中…"
                            root is RootShell.State.Denied -> "重试检测"
                            else -> "检测并申请授权"
                        },
                    )
                }
            }
            EmptyHint(
                "第一次授权会弹出 root 管理器的对话框，点「允许」并记住选择即可。" +
                    "未 root 的设备这里会显示「没有可用的 su」。",
            )
        }

        SectionLabel("动作")
        SectionCard(
            title = "重启超级小爱",
            subtitle = "等于把小爱进程杀掉；下次唤醒它会重新加载本模块（hook 也随之重装）",
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        scope.launch {
                            // 动手前再确认一次：授权可能在这期间被撤销。
                            busy = true
                            val st = RootShell.check()
                            root = st
                            busy = false
                            if (st is RootShell.State.Granted) {
                                // 真正的执行与确认框都在外壳（MainActivity），免得两处各写一遍。
                                onRequestRestart()
                            } else {
                                onMessage("还没有 root 授权，先在上面点「重试检测」")
                            }
                        }
                    },
                    enabled = !busy && root is RootShell.State.Granted,
                ) { Text("重启超级小爱") }
            }
            EmptyHint("重启后能力桥会短暂不可达，这是正常的——小爱没起来之前没有进程提供 8771。")
        }

        SectionLabel("目标")
        RowGroup {
            InfoCard(0, 2, "小爱包名", ConfigProvider.Scope.DEFAULT_TARGET)
            InfoCard(1, 2, "小爱版本", targetVersion)
        }

        SectionLabel("本模块")
        RowGroup {
            InfoCard(0, 2, "Rust 内核", coreVersion)
            InfoCard(1, 2, "配置服务", if (prefs == null) "未连接" else "已连接")
        }
    }
}

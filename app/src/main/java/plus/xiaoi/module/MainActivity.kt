/* SPDX-License-Identifier: GPL-3.0 */
package plus.xiaoi.module

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import plus.xiaoi.module.core.version.XiaoiVersion

/**
 * 骨架阶段的设置页：只显示版本映射表，用于确认模块能装、能启动。
 */
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Scaffold { padding ->
                    SkeletonScreen(Modifier.padding(padding))
                }
            }
        }
    }
}

@Composable
private fun SkeletonScreen(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("小爱 SDK · 骨架版", style = MaterialTheme.typography.headlineSmall)
        Text("模块已构建成功。", style = MaterialTheme.typography.bodyMedium)
        Text("已适配版本：", style = MaterialTheme.typography.titleSmall)

        XiaoiVersion.known().forEach { profile ->
            Text(
                "· ${profile.versionName} — ${profile.verified}",
                style = MaterialTheme.typography.bodySmall,
            )
        }

        Text(
            "下一步：安装到手机后，在框架里勾选作用域，「超级小爱」启动时会在日志里打印版本映射。",
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

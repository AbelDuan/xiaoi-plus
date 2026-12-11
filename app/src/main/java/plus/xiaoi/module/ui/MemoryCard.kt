/* SPDX-License-Identifier: GPL-3.0 */
package plus.xiaoi.module.ui

import android.content.SharedPreferences
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import plus.xiaoi.module.core.config.ModelPreferences

/**
 * 「增强 → 记忆」。
 *
 * 小爱的记忆是 `MEMORY.md`（按 `##` 小节组织）。这里只做两件事：
 * 看某个小节、往某个小节追加或整段替换。
 *
 * 写之前一定弹确认框——替换会覆盖整段内容，误点一次就丢了。
 * 服务端那层还有两步确认令牌，界面代持（人已经在敲字了，不再多按一次）。
 */
@Composable
fun MemoryCard(
    prefs: SharedPreferences,
    reloadKey: Int,
    onMessage: (String) -> Unit,
) {
    val token = prefs.getString(ModelPreferences.TOKEN, "").orEmpty()
    val scope = rememberCoroutineScope()

    var sections by remember { mutableStateOf<List<String>>(emptyList()) }
    var totalChars by remember { mutableStateOf(0) }
    var loadError by remember { mutableStateOf("") }
    var section by remember { mutableStateOf("") }
    var editor by remember { mutableStateOf("") }
    var loadingSection by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<Pair<String, String>?>(null) } // op to text

    suspend fun reload() {
        val m = BridgeRepo.memory(token)
        sections = m.sections
        totalChars = m.chars
        loadError = m.error
    }

    LaunchedEffect(token, reloadKey) { reload() }

    SectionCard(
        title = "记忆",
        subtitle = "小爱的 MEMORY.md（按 ## 小节）；写之前会确认",
    ) {
        if (loadError.isNotEmpty()) {
            EmptyHint(loadError)
            return@SectionCard
        }
        if (sections.isEmpty()) {
            EmptyHint("还没有记忆，或能力桥未启动")
            return@SectionCard
        }

        KeyValueRow("小节", "${sections.size} 个")
        KeyValueRow("总长度", "$totalChars 字符")

        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            sections.forEach { name ->
                FilterChip(
                    selected = name == section,
                    onClick = {
                        section = name
                        scope.launch {
                            loadingSection = true
                            val r = BridgeRepo.memorySection(token, name)
                            editor = r.text
                            loadingSection = false
                            if (r.error.isNotEmpty()) onMessage(r.error)
                        }
                    },
                    label = { Text(name) },
                )
            }
        }

        OutlinedTextField(
            value = section,
            onValueChange = { section = it },
            label = { Text("小节名") },
            singleLine = true,
            supportingText = { Text("点上面的标签直接载入；也可以手填一个小节名") },
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = editor,
            onValueChange = { editor = it },
            label = { Text("内容") },
            placeholder = { Text("- 这一行会被追加到该小节末尾") },
            minLines = 4,
            maxLines = 12,
            modifier = Modifier.fillMaxWidth(),
        )
        if (loadingSection) {
            Text("载入中…", style = MaterialTheme.typography.bodySmall)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    if (section.isBlank() || editor.isBlank()) {
                        onMessage("小节名和内容都不能为空")
                    } else {
                        pending = "append" to editor
                    }
                },
            ) { Text("追加") }
            OutlinedButton(
                onClick = {
                    if (section.isBlank() || editor.isBlank()) {
                        onMessage("小节名和内容都不能为空")
                    } else {
                        pending = "replace" to editor
                    }
                },
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = MaterialTheme.colorScheme.error,
                ),
            ) { Text("整段替换") }
        }
        Text(
            "追加：同段文字不会重复写入。替换：整段覆盖，原内容不再保留。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    pending?.let { (op, text) ->
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text(if (op == "append") "追加到「$section」？" else "替换「$section」整段？") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("${text.length} 字符", style = MaterialTheme.typography.bodySmall)
                    MonoText(text.take(300))
                    if (op == "replace") {
                        Text(
                            "会覆盖该小节原有内容，且没有撤销。",
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    pending = null
                    scope.launch {
                        val err = BridgeRepo.memoryWrite(token, op, section, text)
                        if (err == null) {
                            onMessage("已写入「$section」")
                            reload()
                        } else {
                            onMessage(err)
                        }
                    }
                }) { Text("确认") }
            },
            dismissButton = { TextButton(onClick = { pending = null }) { Text("取消") } },
        )
    }
}

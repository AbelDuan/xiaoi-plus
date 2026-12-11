/* SPDX-License-Identifier: GPL-3.0 */
package plus.xiaoi.module

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import plus.xiaoi.module.core.config.ModelPreferences
import plus.xiaoi.module.core.config.ConfigProvider
import plus.xiaoi.module.core.Contract
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import plus.xiaoi.module.hook.NativeCore
import plus.xiaoi.module.ui.theme.XiaoiTheme

/**
 * 设置页：模型重定向 + v0.2 增强能力。
 *
 * 布局刻意保持简单（单页、无导航），目标是「能改、能生效、能验证」，
 * 不是完整的信息架构。
 */
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            XiaoiTheme {
                Scaffold(
                    topBar = {
                        CenterAlignedTopAppBar(
                            title = { Text("小爱 SDK") },
                            colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                                containerColor = MaterialTheme.colorScheme.surface,
                            ),
                        )
                    },
                ) { padding ->
                    val prefs = (application as ModuleApplication).preferences
                    if (prefs == null) {
                        Text("等待 Vector / LSPosed 配置服务连接", Modifier.padding(padding).padding(20.dp))
                    } else key(prefs) {
                        val initial = remember { ModelPreferences.decode(prefs.all) }
                        ConfigScreen(
                        modifier = Modifier.padding(padding),
                        initial = ConfigDraft(
                            enabled = initial.enabled, baseUrl = initial.baseUrl, apiKey = initial.apiKey,
                            model = initial.model, marker = initial.marker,
                            promptText = initial.promptText, promptMode = initial.promptMode,
                            bridge = initial.bridge, token = initial.token,
                            rev = initial.cfgRev,
                        ),
                        onSave = { draft ->
                            // 校验与写入必须真执行；早期版本这里只返回了 lambda，导致永远「保存成功」。
                            val result = withContext(Dispatchers.IO) {
                                runCatching {
                                    val edit = prefs.edit()
                                    if (draft.enabled) {
                                        val info = packageManager.getPackageInfo(
                                            ConfigProvider.Scope.DEFAULT_TARGET, 0)
                                        require(NativeCore.safeIsSupported(info.versionName)) {
                                            "小爱版本 ${info.versionName} 未适配"
                                        }
                                        val uri = java.net.URI(draft.baseUrl)
                                        require(
                                            uri.scheme.equals("https", true) &&
                                                !uri.host.isNullOrBlank() &&
                                                uri.userInfo == null &&
                                                uri.fragment == null &&
                                                uri.query == null
                                        ) { "端点必须是 https 且不含账号/参数/锚点" }
                                        require(draft.model.isNotBlank()) { "请填写模型名" }

                                        // 预检：端点不可达时不写配置。否则小爱会全程无法对话，
                                        // 而用户只会看到「小爱坏了」，不知道该来关掉模块。
                                        when (val probe = EndpointProbe.check(draft.baseUrl)) {
                                            is EndpointProbe.Result.Fail ->
                                                throw IllegalArgumentException(
                                                    "${probe.reason}。为免小爱无法使用，本次未保存")
                                            EndpointProbe.Result.Ok -> Unit
                                        }

                                        edit.putString(ModelPreferences.TARGET_VERSION, info.versionName)
                                        edit.putString(
                                            ModelPreferences.TARGET_APK,
                                            requireNotNull(info.applicationInfo).sourceDir,
                                        )
                                    }
                                    require(draft.promptText.length <= PROMPT_MAX) {
                                        "提示词最多 $PROMPT_MAX 字符"
                                    }
                                    if (draft.bridge) {
                                        require(draft.token.isNotBlank()) {
                                            "启用能力桥前请先生成令牌"
                                        }
                                    }
                                    check(
                                        edit.putBoolean(ModelPreferences.ENABLED, draft.enabled)
                                            .putString(ModelPreferences.BASE_URL, draft.baseUrl)
                                            .putString(ModelPreferences.MODEL, draft.model)
                                            .putString(ModelPreferences.API_KEY, draft.apiKey)
                                            .putBoolean(ModelPreferences.MARKER, draft.marker)
                                            .putString(ModelPreferences.PROMPT_TEXT, draft.promptText)
                                            .putString(ModelPreferences.PROMPT_MODE, draft.promptMode)
                                            .putBoolean(ModelPreferences.BRIDGE, draft.bridge)
                                            .putString(ModelPreferences.TOKEN, draft.token)
                                            .putLong(ModelPreferences.REV, draft.rev)
                                            .commit()
                                    ) { "配置服务写入失败" }
                                }
                            }
                            result.fold(
                                onSuccess = { "" },
                                onFailure = { e ->
                                    when (e) {
                                        is java.net.URISyntaxException -> "端点格式无效"
                                        is IllegalArgumentException -> e.message ?: "参数无效"
                                        is IllegalStateException -> e.message ?: "写入失败"
                                        else -> "配置保存失败：${e.javaClass.simpleName}"
                                    }
                                },
                            )
                        },
                        // 救命通道：无论什么原因导致小爱异常，一键回到官方模型。
                        // 只关开关、保留已填内容，便于排查后再次开启。
                        onEmergencyStop = {
                            withContext(Dispatchers.IO) {
                                runCatching {
                                    prefs.edit()
                                        .putBoolean(ModelPreferences.ENABLED, false)
                                        .putLong(ModelPreferences.REV, System.currentTimeMillis())
                                        .commit()
                                }.isSuccess
                            }
                        },
                    )
                    }
                }
            }
        }
    }
}

/** 提示词长度上限：与协议契约同一份值，别在两处各写一个数字。 */
private val PROMPT_MAX = Contract.PROMPT_TEXT_MAX

/** 一次编辑的草稿。 */
private data class ConfigDraft(
    val enabled: Boolean,
    val baseUrl: String,
    val apiKey: String,
    val model: String,
    val marker: Boolean,
    val promptText: String,
    val promptMode: String,
    val bridge: Boolean,
    val token: String,
    val rev: Long,
)

/** 32 位十六进制随机令牌。 */
private fun newToken(): String {
    val bytes = ByteArray(16)
    java.security.SecureRandom().nextBytes(bytes)
    val sb = StringBuilder(32)
    for (b in bytes) sb.append(String.format("%02x", b))
    return sb.toString()
}

/**
 * 设置页的占位符预览（**仅供展示**）。
 *
 * 权威渲染在 Rust（`prompt::render`，一次性扫描、未知占位符原样保留）。
 * 这里用逐次 replace 图省事，极端输入下可能与 Rust 结果不同，但不影响真实注入。
 */
private fun previewPrompt(text: String, model: String): String {
    if (text.isBlank()) return ""
    val now = java.util.Date()
    val day = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.ROOT).format(now)
    val clock = java.text.SimpleDateFormat("HH:mm", java.util.Locale.ROOT).format(now)
    val device = "${android.os.Build.BRAND} ${android.os.Build.MODEL}".trim()
    return text
        .replace("{{date}}", day)
        .replace("{{time}}", clock)
        .replace("{{model}}", model)
        .replace("{{device}}", device)
}

@Composable
private fun ConfigScreen(
    modifier: Modifier = Modifier,
    initial: ConfigDraft,
    onSave: suspend (ConfigDraft) -> String,
    onEmergencyStop: suspend () -> Boolean,
) {
    var enabled by remember { mutableStateOf(initial.enabled) }
    var baseUrl by remember { mutableStateOf(initial.baseUrl) }
    var apiKey by remember { mutableStateOf(initial.apiKey) }
    var model by remember { mutableStateOf(initial.model) }
    var marker by remember { mutableStateOf(initial.marker) }
    var promptText by remember { mutableStateOf(initial.promptText) }
    var promptMode by remember { mutableStateOf(initial.promptMode) }
    var bridge by remember { mutableStateOf(initial.bridge) }
    var token by remember { mutableStateOf(initial.token) }
    var saved by remember { mutableStateOf(initial) }
    var saving by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf("") }

    val draft = ConfigDraft(
        enabled, baseUrl.trim(), apiKey.trim(), model.trim(), marker,
        promptText.trim(), promptMode, bridge, token.trim(), saved.rev,
    )
    val dirty = draft != saved

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(
            "v0.3 · 模型重定向 · 图片理解 · 提示词注入 · 能力桥",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        HorizontalDivider()

        // ---------------------------------------------------------- 总开关
        ListItem(
            headlineContent = { Text("启用重定向") },
            supportingContent = { Text("保存后重新启动小爱，开关与端点一起生效。") },
            trailingContent = {
                Switch(
                    checked = enabled,
                    onCheckedChange = {
                        enabled = it
                        message = "尚未保存"
                    },
                )
            },
        )

        HorizontalDivider()

        // ---------------------------------------------------------- 三项配置
        OutlinedTextField(
            value = baseUrl,
            onValueChange = { baseUrl = it },
            label = { Text("端点 Base URL") },
            placeholder = { Text("https://api.example.com/v1") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        OutlinedTextField(
            value = apiKey,
            onValueChange = { apiKey = it },
            label = { Text("API Key") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth(),
        )

        OutlinedTextField(
            value = model,
            onValueChange = { model = it },
            label = { Text("模型名") },
            placeholder = { Text("例如 deepseek-chat") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        HorizontalDivider()

        // ---------------------------------------------------------- v0.2 增强能力
        ListItem(
            headlineContent = { Text("请求头标识") },
            supportingContent = {
                Text("在 X-Model-Provider-Id 里标记为第三方模型，便于上游排查。")
            },
            trailingContent = {
                Switch(
                    checked = marker,
                    onCheckedChange = {
                        marker = it
                        message = "尚未保存"
                    },
                )
            },
        )

        ListItem(
            headlineContent = { Text("替换原生提示词") },
            supportingContent = {
                Text("关闭时追加到系统提示词末尾；开启后整段覆盖（风险更高）。")
            },
            trailingContent = {
                Switch(
                    checked = promptMode == "replace",
                    onCheckedChange = {
                        promptMode = if (it) "replace" else "append"
                        message = "尚未保存"
                    },
                    enabled = promptText.isNotBlank(),
                )
            },
        )

        OutlinedTextField(
            value = promptText,
            onValueChange = { promptText = it.take(PROMPT_MAX) },
            label = { Text("追加的系统提示词（可选）") },
            placeholder = { Text("例如：今天是 {{date}}，回答尽量简洁，先给结论。") },
            minLines = 3,
            maxLines = 8,
            supportingText = {
                Text("${promptText.length} / $PROMPT_MAX · 支持 {{date}} {{time}} {{model}} {{device}}")
            },
            modifier = Modifier.fillMaxWidth(),
        )

        // 预览只在设置页做展示用；真正渲染在 Rust 侧（一次性扫描，未知占位符保留）。
        // 这里多轮 replace 在极端输入下可能和 Rust 结果不一致，但只是给人看的。
        if (promptText.isNotBlank()) {
            val preview = previewPrompt(promptText, model)
            Card(colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant,
            )) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("注入预览", style = MaterialTheme.typography.labelMedium)
                    Text(preview, style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        HorizontalDivider()

        // ---------------------------------------------------------- 能力桥
        ListItem(
            headlineContent = { Text("启用能力桥（MCP 8771）") },
            supportingContent = {
                Text("让小爱自己（或 adb forward 后的外部客户端）读取模块状态、配置、日志与统计。只读，不会改任何设置。")
            },
            trailingContent = {
                Switch(
                    checked = bridge,
                    onCheckedChange = {
                        bridge = it
                        if (it && token.isBlank()) token = newToken()
                        message = "尚未保存"
                    },
                )
            },
        )

        if (bridge) {
            OutlinedTextField(
                value = token,
                onValueChange = { token = it.trim() },
                label = { Text("访问令牌") },
                singleLine = true,
                supportingText = {
                    Text("注册到小爱时自动带上；外部客户端需带 Authorization: Bearer <令牌>")
                },
                modifier = Modifier.fillMaxWidth(),
            )
            TextButton(
                onClick = {
                    token = newToken()
                    message = "令牌已更换，保存后生效（旧令牌立即失效）"
                },
            ) { Text("重新生成令牌") }
            Text(
                "保存并重启小爱后，模块会把自己写进小爱的「个人 MCP 服务」列表" +
                    "（127.0.0.1:端口，端口被占用会自动顺延）。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Button(
            onClick = {
                saving = true
                val pending = draft.copy(rev = saved.rev + 1)
                scope.launch {
                    try {
                        val error = onSave(pending)
                        if (error.isEmpty()) saved = pending
                        message = error.ifEmpty { "已保存（第 ${pending.rev} 版），重启小爱生效" }
                    } finally { saving = false }
                }
            },
            enabled = dirty && !saving,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(if (dirty) "保存" else "已保存")
        }

        if (message.isNotEmpty()) {
            Text(message, style = MaterialTheme.typography.bodySmall)
        }

        HorizontalDivider()

        // ---------------------------------------------------------- 救命通道
        Card(colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        )) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("小爱无法使用？", style = MaterialTheme.typography.titleSmall)
                Text(
                    "点下面的按钮回到官方模型。只关闭重定向，已填内容保留，排查后可再次开启。",
                    style = MaterialTheme.typography.bodySmall,
                )
                Button(
                    onClick = {
                        scope.launch {
                            val ok = onEmergencyStop()
                            if (ok) {
                                enabled = false
                                saved = saved.copy(enabled = false, rev = saved.rev + 1)
                                message = "已停用重定向，重启小爱后恢复官方模型"
                            } else {
                                message = "停用失败，请检查配置服务连接"
                            }
                        }
                    },
                    enabled = !saving,
                    // 救命按钮用 error 语义色：它只在「小爱已经坏了」时该被按下，
                    // 视觉上不能被当成普通主操作。
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("立即停用并恢复官方模型")
                }
            }
        }

        // ---------------------------------------------------------- 生效说明
        Card(colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        )) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("生效条件", style = MaterialTheme.typography.titleSmall)
                Text(
                    "· 模块需在 Vector / LSPosed 里启用并勾选「超级小爱」\n" +
                        "· 保存后重启小爱生效\n" +
                        "· 端点与模型都必须填写，缺一个不会改写\n" +
                        "· 保存前会先探测端点，连不上不会写入\n" +
                        "· 能力桥独立生效：即使重定向关着，只要桥开着就能查状态与日志",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }

        // ---------------------------------------------------------- 版本
        Card {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("已适配的小爱版本", style = MaterialTheme.typography.titleSmall)
                if (!NativeCore.available()) {
                    Text(
                        "Rust 内核未加载（${NativeCore.loadError()}）",
                        style = MaterialTheme.typography.bodySmall,
                    )
                } else {
                    NativeCore.safeSupportedList()
                        .split(',')
                        .filter { it.isNotBlank() }
                        .forEach { v ->
                            Text("· $v", style = MaterialTheme.typography.bodySmall)
                        }
                }
            }
        }
    }
}

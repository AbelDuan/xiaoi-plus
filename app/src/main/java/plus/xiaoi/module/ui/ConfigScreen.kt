/* SPDX-License-Identifier: GPL-3.0 */
package plus.xiaoi.module.ui

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import plus.xiaoi.module.EndpointProbe
import plus.xiaoi.module.core.Contract
import plus.xiaoi.module.core.config.ConfigProvider
import plus.xiaoi.module.core.config.ModelPreferences
import plus.xiaoi.module.core.config.TargetConfig
import plus.xiaoi.module.hook.NativeCore

/** 提示词上限：与协议契约同一份值。 */
private val PROMPT_MAX = Contract.PROMPT_TEXT_MAX

/** 一次编辑的草稿（不可变，用来判断 dirty）。 */
private data class Draft(
    val enabled: Boolean,
    val baseUrl: String,
    val apiKey: String,
    val model: String,
    val marker: Boolean,
    val promptText: String,
    val promptMode: String,
)

/**
 * 配置页：端点 / 密钥 / 模型 / 标识 / 提示词。
 *
 * 能力桥的开关与令牌在「能力桥」页——它们和重定向是两件事，混在一页会让人
 * 以为「关掉重定向 = 桥也关了」。
 */
@Composable
fun ConfigScreen(
    prefs: SharedPreferences,
    context: Context,
    modifier: Modifier = Modifier,
    onMessage: (String) -> Unit,
) {
    val initial = remember(prefs) { ModelPreferences.decode(prefs.all) }

    var enabled by remember { mutableStateOf(initial.enabled) }
    var baseUrl by remember { mutableStateOf(initial.baseUrl) }
    var apiKey by remember { mutableStateOf(initial.apiKey) }
    var model by remember { mutableStateOf(initial.model) }
    var marker by remember { mutableStateOf(initial.marker) }
    var promptText by remember { mutableStateOf(initial.promptText) }
    var promptMode by remember {
        mutableStateOf(
            if (initial.promptMode == TargetConfig.MODE_REPLACE) TargetConfig.MODE_REPLACE
            else TargetConfig.MODE_APPEND,
        )
    }
    var rev by remember { mutableLongStateOf(initial.cfgRev) }
    var saving by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    val draft = Draft(enabled, baseUrl.trim(), apiKey.trim(), model.trim(), marker,
        promptText.trim(), promptMode)
    val baseline = Draft(initial.enabled, initial.baseUrl, initial.apiKey, initial.model,
        initial.marker, initial.promptText,
        if (initial.promptMode == TargetConfig.MODE_REPLACE) TargetConfig.MODE_REPLACE
        else TargetConfig.MODE_APPEND)
    val dirty = draft != baseline

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SectionCard(
            title = "模型重定向",
            subtitle = "保存后重启小爱生效；端点探测不通时不会写入，避免小爱无法对话",
        ) {
            ListItem(
                headlineContent = { Text("启用重定向") },
                supportingContent = { Text("关掉即回到小爱官方模型，已填内容保留") },
                trailingContent = { Switch(checked = enabled, onCheckedChange = { enabled = it }) },
                tonalElevation = 0.dp,
            )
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
            ListItem(
                headlineContent = { Text("请求头标识") },
                supportingContent = { Text("在 X-Model-Provider-Id 里标记第三方模型") },
                trailingContent = { Switch(checked = marker, onCheckedChange = { marker = it }) },
                tonalElevation = 0.dp,
            )
        }

        SectionCard(
            title = "系统提示词",
            subtitle = "占位符 {{date}} {{time}} {{model}} {{device}} 在注入那一刻渲染",
        ) {
            ListItem(
                headlineContent = { Text("整段覆盖原生提示词") },
                supportingContent = { Text("关闭＝追加到末尾（推荐）；开启＝覆盖（风险更高）") },
                trailingContent = {
                    Switch(
                        checked = promptMode == TargetConfig.MODE_REPLACE,
                        onCheckedChange = {
                            promptMode = if (it) TargetConfig.MODE_REPLACE
                            else TargetConfig.MODE_APPEND
                        },
                        enabled = promptText.isNotBlank(),
                    )
                },
                tonalElevation = 0.dp,
            )
            OutlinedTextField(
                value = promptText,
                onValueChange = { promptText = it.take(PROMPT_MAX) },
                label = { Text("提示词正文（可选）") },
                placeholder = { Text("例如：今天是 {{date}}，回答尽量简洁。") },
                minLines = 3,
                maxLines = 8,
                supportingText = { Text("${promptText.length} / $PROMPT_MAX") },
                modifier = Modifier.fillMaxWidth(),
            )
            if (promptText.isNotBlank()) {
                val preview = remember(promptText, model) { previewPrompt(promptText, model) }
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    ),
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("注入预览", style = MaterialTheme.typography.labelMedium)
                        Text(preview, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }

        Button(
            onClick = {
                saving = true
                val nextRev = rev + 1
                scope.launch {
                    val error = persist(context, prefs, draft, nextRev)
                    if (error.isEmpty()) {
                        rev = nextRev
                        onMessage("已保存（第 $nextRev 版），重启小爱生效")
                    } else {
                        onMessage(error)
                    }
                    saving = false
                }
            },
            enabled = dirty && !saving,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(if (dirty) "保存" else "已保存")
        }

        SectionCard(
            title = "小爱无法使用？",
            tone = CardTone.Warn,
            subtitle = "只关闭重定向，已填内容保留，排查后可再开",
        ) {
            Button(
                onClick = {
                    scope.launch {
                        val ok = withContext(Dispatchers.IO) {
                            runCatching {
                                prefs.edit()
                                    .putBoolean(ModelPreferences.ENABLED, false)
                                    .putLong(ModelPreferences.REV, System.currentTimeMillis())
                                    .commit()
                            }.getOrDefault(false)
                        }
                        if (ok) {
                            enabled = false
                            rev += 1
                            onMessage("已停用重定向，重启小爱后恢复官方模型")
                        } else {
                            onMessage("停用失败，请检查配置服务连接")
                        }
                    }
                },
                enabled = !saving,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("立即停用并恢复官方模型")
            }
        }
    }
}

/**
 * 校验 + 探测 + 落盘。返回错误文案，空串表示成功。
 *
 * 顺序刻意固定：先把「会提交什么」全部验一遍（版本、协议、模型、端点可达），
 * 全部通过才写。半途失败只会写坏一半配置，而小爱的模型配置是全有全无的。
 */
private suspend fun persist(
    context: Context,
    prefs: SharedPreferences,
    d: Draft,
    rev: Long,
): String = withContext(Dispatchers.IO) {
    runCatching {
        val edit = prefs.edit()
        if (d.enabled) {
            val info = context.packageManager
                .getPackageInfo(ConfigProvider.Scope.DEFAULT_TARGET, 0)
            require(NativeCore.safeIsSupported(info.versionName)) {
                "小爱版本 ${info.versionName} 未适配"
            }
            val uri = java.net.URI(d.baseUrl)
            require(
                uri.scheme.equals("https", true) &&
                    !uri.host.isNullOrBlank() &&
                    uri.userInfo == null &&
                    uri.fragment == null &&
                    uri.query == null,
            ) { "端点必须是 https 且不含账号/参数/锚点" }
            require(d.model.isNotBlank()) { "请填写模型名" }
            require(d.apiKey.isNotBlank()) { "请填写 API Key" }
            when (val probe = EndpointProbe.check(d.baseUrl)) {
                is EndpointProbe.Result.Fail ->
                    throw IllegalArgumentException("${probe.reason}。为避免小爱无法对话，本次未保存")
                EndpointProbe.Result.Ok -> Unit
            }
            edit.putString(ModelPreferences.TARGET_VERSION, info.versionName)
            edit.putString(
                ModelPreferences.TARGET_APK,
                requireNotNull(info.applicationInfo).sourceDir,
            )
        }
        require(d.promptText.length <= PROMPT_MAX) { "提示词最多 $PROMPT_MAX 字符" }
        check(
            edit.putBoolean(ModelPreferences.ENABLED, d.enabled)
                .putString(ModelPreferences.BASE_URL, d.baseUrl)
                .putString(ModelPreferences.API_KEY, d.apiKey)
                .putString(ModelPreferences.MODEL, d.model)
                .putBoolean(ModelPreferences.MARKER, d.marker)
                .putString(ModelPreferences.PROMPT_TEXT, d.promptText)
                .putString(ModelPreferences.PROMPT_MODE, d.promptMode)
                .putLong(ModelPreferences.REV, rev)
                .commit(),
        ) { "配置服务写入失败" }
    }.fold(
        onSuccess = { "" },
        onFailure = { e ->
            when (e) {
                is java.net.URISyntaxException -> "端点格式无效"
                is IllegalArgumentException -> e.message ?: "参数无效"
                is IllegalStateException -> e.message ?: "写入失败"
                else -> "保存失败：${e.javaClass.simpleName}"
            }
        },
    )
}

/** 设置页的占位符预览（仅展示；权威渲染在 Rust，一次性扫描）。 */
private fun previewPrompt(text: String, model: String): String {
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

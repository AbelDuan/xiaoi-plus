/* SPDX-License-Identifier: GPL-3.0 */
package plus.xiaoi.module.ui

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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

/** 草稿（不可变，用于判断 dirty）。 */
private data class Draft(
    val enabled: Boolean,
    val baseUrl: String,
    val apiKey: String,
    val model: String,
    val marker: Boolean,
    val promptText: String,
    val promptMode: String,
    val force: Boolean,
)

/**
 * 「增强 → 第三方大模型」。
 *
 * 保存顺序是刻意的：版本 → 协议 → 模型/密钥 → 端点探测，全部通过才写。
 * 半途失败只会写坏一半配置，而小爱的模型配置是全有全无的。
 */
@Composable
fun ModelCard(
    prefs: SharedPreferences,
    context: Context,
    onMessage: (String) -> Unit,
) {
    val initial = remember(prefs) { ModelPreferences.decode(prefs.all) }

    var enabled by remember { mutableStateOf(initial.enabled) }
    var baseUrl by remember { mutableStateOf(initial.baseUrl) }
    var apiKey by remember { mutableStateOf(initial.apiKey) }
    var model by remember { mutableStateOf(initial.model) }
    var marker by remember { mutableStateOf(initial.marker) }
    // 安装策略，不在 TargetConfig 快照里：未适配版本是否允许「手动尝试」。
    var force by remember {
        mutableStateOf(prefs.getBoolean(ModelPreferences.FORCE_UNSUPPORTED, false))
    }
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
        promptText.trim(), promptMode, force)
    val baseline = Draft(initial.enabled, initial.baseUrl, initial.apiKey, initial.model,
        initial.marker, initial.promptText,
        if (initial.promptMode == TargetConfig.MODE_REPLACE) TargetConfig.MODE_REPLACE
        else TargetConfig.MODE_APPEND, prefs.getBoolean(ModelPreferences.FORCE_UNSUPPORTED, false))
    val dirty = draft != baseline

    // 分组标题在卡外、卡片之间 12dp；一页只有一个主操作（保存）。
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionLabel("模型")

        SectionCard(
            title = "第三方大模型",
            subtitle = "小爱 ${targetVersionLabel(context)} · 保存后重启小爱生效",
        ) {
            SwitchRow(
                headline = "启用重定向",
                supporting = "关掉即回到小爱官方模型，已填内容保留",
                checked = enabled,
                onCheckedChange = { enabled = it },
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
            SwitchRow(
                headline = "请求头标识",
                supporting = "在 X-Model-Provider-Id 里标记第三方模型",
                checked = marker,
                onCheckedChange = { marker = it },
            )
            SwitchRow(
                headline = "未适配版本手动安装",
                supporting = "小爱升级后映射可能失效。打开后用最新一条已适配的混淆名去尝试；" +
                    "名字没变就能直接用，变了的槽位会各自失败并记日志（不会乱 hook）",
                checked = force,
                onCheckedChange = { force = it },
            )
        }

        SectionLabel("系统提示词")

        SectionCard(
            title = "系统提示词",
            subtitle = "占位符 {{date}} {{time}} {{model}} {{device}} 在注入那一刻渲染",
        ) {
            SwitchRow(
                headline = "整段覆盖原生提示词",
                supporting = "关闭＝追加到末尾（推荐）；开启＝覆盖（风险更高）",
                checked = promptMode == TargetConfig.MODE_REPLACE,
                onCheckedChange = {
                    promptMode = if (it) TargetConfig.MODE_REPLACE else TargetConfig.MODE_APPEND
                },
                enabled = promptText.isNotBlank(),
            )
            OutlinedTextField(
                value = promptText,
                onValueChange = { promptText = it.take(PROMPT_MAX) },
                label = { Text("提示词正文（可选）") },
                placeholder = { Text("例如：今天是 {{date}}，回答尽量简洁。") },
                minLines = 3,
                maxLines = 8,
                supportingText = {
                    Text("${promptText.length} / $PROMPT_MAX · 支持 {{date}} {{time}} {{model}} {{device}}")
                },
                modifier = Modifier.fillMaxWidth(),
            )
            if (promptText.isNotBlank()) {
                val preview = remember(promptText, model) { previewPrompt(promptText, model) }
                // 预览只是「注入后长什么样」的示意，底色比卡片再降一级才分得开。
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    ),
                    shape = MaterialTheme.shapes.large,
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            "注入预览",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(preview, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }

        // 页面级主操作：放在卡片外，全宽；险操作不跟它并排。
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

        SectionLabel("危险操作")

        SectionCard(title = "恢复官方模型", tone = CardTone.Warn) {
            Text(
                "停用只改开关：端点、密钥、提示词都会保留，随时可以再打开。" +
                    "停用后重启小爱即回到官方模型。",
                style = MaterialTheme.typography.bodyMedium,
            )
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

/** 校验 + 探测 + 落盘。返回错误文案，空串表示成功。 */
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
            // 未适配版本默认拒绝；用户显式打开「手动安装」才放行（用最新映射去试）。
            require(NativeCore.safeIsSupported(info.versionName) || d.force) {
                "小爱版本 ${info.versionName} 未适配；如确实要试，" +
                    "打开「未适配版本手动安装」后再保存"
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
                .putBoolean(ModelPreferences.FORCE_UNSUPPORTED, d.force)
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

/** 卡片副标题里显示的目标版本与适配状态。 */
@Composable
private fun targetVersionLabel(context: Context): String = remember {
    runCatching {
        val info = context.packageManager
            .getPackageInfo(ConfigProvider.Scope.DEFAULT_TARGET, 0)
        val ok = NativeCore.safeIsSupported(info.versionName)
        "${info.versionName}（${if (ok) "已适配" else "未适配"}）"
    }.getOrDefault("未安装")
}
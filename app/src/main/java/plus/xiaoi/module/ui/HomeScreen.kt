/* SPDX-License-Identifier: GPL-3.0 */
package plus.xiaoi.module.ui

import android.content.SharedPreferences
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import plus.xiaoi.module.core.SdkInfo
import plus.xiaoi.module.core.config.ModelPreferences

/**
 * 主页：三个板块。
 *
 * <ol>
 *   <li>系统信息 + 当前模块核心信息（状态、模型、开关、调用量）</li>
 *   <li>GitHub 帮助（仓库 / 问题反馈）</li>
 *   <li>贡献人员（先只有作者）+「参与贡献」</li>
 * </ol>
 *
 * 刻意不再显示的东西（都还能在别处查到，或本来就没人看）：
 * 工具清单、只读/完整档工具数、提示词遥测、Rust 内核版本（移到「关于」）。
 */
@Composable
fun HomeScreen(
    prefs: SharedPreferences?,
    reloadKey: Int,
    onOpenEnhance: () -> Unit,
    modifier: Modifier = Modifier,
    onMessage: (String) -> Unit = {},
) {
    val token = prefs?.getString(ModelPreferences.TOKEN, "").orEmpty()
    var snapshot by remember { mutableStateOf<BridgeRepo.Snapshot?>(null) }
    var usage by remember { mutableStateOf<Map<*, *>?>(null) }

    LaunchedEffect(token, reloadKey) {
        snapshot = BridgeRepo.snapshot(token)
        usage = BridgeRepo.usage(token, false)
    }

    // 配置服务没连上时也要能进页面：只说明原因，不拿整屏挡住。
    if (prefs == null) {
        Column(
            modifier = modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ServiceWaitCard()
            Spacer(Modifier.size(8.dp))
            GithubSection()
            Spacer(Modifier.size(8.dp))
            ContributorsSection()
        }
        return
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        when (val s = snapshot) {
            null -> LoadingCard()
            else -> if (!s.reachable) {
                EmptyState(
                    icon = Icons.Filled.Warning,
                    title = "能力桥不可达",
                    body = s.error.ifEmpty { "桥没开、令牌不对，或小爱进程还没启动。" },
                    action = { Button(onClick = onOpenEnhance) { Text("去增强页检查") } },
                )
            } else {
                SystemSection(s, usage, token, onOpenEnhance, onMessage)
            }
        }
        Spacer(Modifier.size(8.dp))
        GithubSection()
        Spacer(Modifier.size(8.dp))
        ContributorsSection()
    }
}

// ---------------------------------------------------------------- 板块一：系统信息

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SystemSection(
    s: BridgeRepo.Snapshot,
    usage: Map<*, *>?,
    token: String,
    onOpenEnhance: () -> Unit,
    onMessage: (String) -> Unit,
) {
    // 服务端报的 enabled 快照；热切换后立刻跟着变（不用重新拉整份快照）
    val cfg = s.config
    var enabled by remember(s) { mutableStateOf(cfg?.get("enabled") == true) }
    var switching by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    StatusBanner(
        ok = s.hooksOn && enabled,
        title = when {
            !s.hooksOn -> "模型重定向未安装"
            enabled -> "模型重定向已生效"
            else -> "已切回官方模型"
        },
        body = when {
            !s.hooksOn -> "配置未启用、版本不适配，或内核不可用。到「增强」开启或补齐参数"
            enabled -> "小爱的请求正走第三方端点；关掉开关立刻回到官方模型，不用重启小爱"
            else -> "第三方配置已保存、hook 也装着；打开开关立刻切回第三方模型，不用重启小爱"
        },
    )

    val model = (cfg?.get("model") as? String).orEmpty()
    val endpoint = (cfg?.get("endpointHost") as? String).orEmpty()

    RowGroup {
        InfoCard(
            0, 3,
            "当前模型",
            when {
                !enabled && model.isNotEmpty() -> "$model（已切回官方）"
                model.isNotEmpty() -> model
                else -> "（未配置）"
            },
        )
        InfoCard(1, 3, "端点", endpoint.ifEmpty { "（未配置）" })
        InfoCard(
            2, 3,
            "能力桥",
            if (s.prefsWritable) "端口 ${s.port} · 可写" else "端口 ${s.port} · 不可写",
        )
    }

    // 一键切换：改的是配置里的 enabled，每条请求现读，所以立刻生效；hook 始终装着，
    // 关掉时 safeOverride 返回 null → 走官方模型。这也是「不用重启小爱」的实现方式。
    if (model.isNotEmpty()) {
        SwitchRow(
            headline = "使用第三方模型",
            supporting = "关闭后立刻回到小爱官方模型，已填配置保留",
            checked = enabled,
            enabled = !switching,
            onCheckedChange = { on ->
                switching = true
                scope.launch {
                    val err = BridgeRepo.setEnabled(token, on)
                    switching = false
                    if (err == null) {
                        enabled = on
                        onMessage(if (on) "已切回第三方模型，立即生效" else "已切回官方模型，立即生效")
                    } else {
                        onMessage("切换失败：$err")
                    }
                }
            },
        )
    }

    // 调用量：三方 / 官方分开。
    // 第三方 = local（我们挂到的 usage，按「当时是否启用第三方」分桶）；
    // 官方 = official（同上，走官方模型时的 usage）；没有真数时回落账本差值估算。
    val localTokens = localTotal(usage)
    val localCalls = localCalls(usage)
    val officialTokens = officialTotal(usage)
    val officialCalls = officialCalls(usage)
    val officialDelta = (usage?.get("officialDeltaEstimate") as? Number)?.toDouble() ?: 0.0
    SectionLabel("调用量")
    RowGroup {
        InfoCard(
            0, 2,
            "第三方模型",
            if (localCalls > 0) "${Numbers.calls(localCalls)} 次 · ${Numbers.tokens(localTokens)} tokens"
            else "暂无记录",
        )
        InfoCard(
            1, 2,
            "官方模型",
            when {
                officialCalls > 0 ->
                    "${Numbers.calls(officialCalls)} 次 · ${Numbers.tokens(officialTokens)} tokens"
                officialDelta > 0 -> "≈ ${Numbers.money(officialDelta)}（估算）"
                else -> "暂无记录"
            },
        )
    }

    Spacer(Modifier.size(4.dp))
    Button(onClick = onOpenEnhance, modifier = Modifier.fillMaxWidth()) {
        Text(if (enabled) "去增强页修改" else "去增强页开启第三方模型")
    }
}

/** 某个来源的 token 总数（`local` 第三方 / `official` 官方）。 */
private fun bucketTotal(usage: Map<*, *>?, bucket: String): Long {
    val rows = usage?.get(bucket) as? List<*> ?: return 0L
    var total = 0L
    rows.forEach { row ->
        val m = row as? Map<*, *> ?: return@forEach
        total += (m["promptTokens"] as? Number)?.toLong() ?: 0L
        total += (m["completionTokens"] as? Number)?.toLong() ?: 0L
        total += (m["reasoningTokens"] as? Number)?.toLong() ?: 0L
    }
    return total
}

/** 某个来源的调用次数。 */
private fun bucketCalls(usage: Map<*, *>?, bucket: String): Long {
    val rows = usage?.get(bucket) as? List<*> ?: return 0L
    var calls = 0L
    rows.forEach { row ->
        val m = row as? Map<*, *> ?: return@forEach
        calls += (m["calls"] as? Number)?.toLong() ?: 0L
    }
    return calls
}

private fun localTotal(usage: Map<*, *>?): Long = bucketTotal(usage, "local")

private fun localCalls(usage: Map<*, *>?): Long = bucketCalls(usage, "local")

private fun officialTotal(usage: Map<*, *>?): Long = bucketTotal(usage, "official")

private fun officialCalls(usage: Map<*, *>?): Long = bucketCalls(usage, "official")

// ---------------------------------------------------------------- 板块二：GitHub

@Composable
private fun GithubSection() {
    val context = LocalContext.current
    SectionLabel("帮助与反馈")
    RowGroup {
        EntryCard(
            0, 2,
            Icons.Filled.Info,
            "项目主页",
            "github.com/xuanyuanluoxue/xiaoi-plus",
        ) { Links.openRepo(context) }
        EntryCard(
            1, 2,
            Icons.Filled.Warning,
            "问题反馈",
            "新建 Issue，把日志和复现步骤附上",
        ) { Links.openNewIssue(context) }
    }
}

// ---------------------------------------------------------------- 板块三：贡献人员

@Composable
private fun ContributorsSection() {
    val context = LocalContext.current
    SectionLabel("贡献人员")
    RowGroup {
        ContributorRow(
            index = 0,
            count = 1,
            name = "轩辕落雪",
            role = "作者 / 维护者",
            url = Links.GITHUB_PROFILE,
        ) { Links.openProfile(context) }
    }
    Button(onClick = { Links.openRepo(context) }, modifier = Modifier.fillMaxWidth()) {
        Text("参与贡献")
    }
}

// ---------------------------------------------------------------- 小部件

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun LoadingCard(text: String = "正在连接能力桥…") {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
        ),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(24.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            LoadingIndicator()
            Text(text, style = MaterialTheme.typography.bodyLarge)
        }
    }
}

/** 状态横幅：正常用 tonal 底；异常用中性底 + error 色的图标与标题。 */
@Composable
private fun StatusBanner(ok: Boolean, title: String, body: String) {
    val container = if (ok) MaterialTheme.colorScheme.secondaryContainer
    else MaterialTheme.colorScheme.surfaceContainerHighest
    val content = if (ok) MaterialTheme.colorScheme.onSecondaryContainer
    else MaterialTheme.colorScheme.onSurface
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = container, contentColor = content),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Icon(
                if (ok) Icons.Filled.Check else Icons.Filled.Warning,
                contentDescription = null,
                tint = if (ok) content else MaterialTheme.colorScheme.error,
                modifier = Modifier.size(28.dp),
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (ok) content else MaterialTheme.colorScheme.error,
                )
                Text(body, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

/** 没连上配置服务时：先转 2 秒（框架绑定需要一点时间），再把原因写清楚。 */
@Composable
private fun ServiceWaitCard() {
    var waited by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(2000)
        waited = true
    }
    if (waited) ServiceMissingCard() else LoadingCard("正在连接配置服务…")
}

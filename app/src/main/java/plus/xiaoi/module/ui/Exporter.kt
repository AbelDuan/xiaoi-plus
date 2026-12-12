/* SPDX-License-Identifier: GPL-3.0 */
package plus.xiaoi.module.ui

import android.content.Context
import android.os.Build
import androidx.annotation.WorkerThread
import plus.xiaoi.module.core.Contract
import plus.xiaoi.module.hook.NativeCore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 导出：把小爱的记忆、工具清单与能力状态拼成一份 Markdown。
 *
 * 为什么导出这几样：记忆是「小爱对你的了解」，工具与能力是「模块能做什么」。
 * 换机、排障、备份、或者想看清楚模型到底能拿到什么，都靠这份文件。
 *
 * 数据全部走能力桥（`?profile=full`），不直接读小爱私有目录——界面在自己的进程里，
 * 读不到那些文件；走桥还能顺带证明桥是通的。
 *
 * 纯字符串拼接，不写盘：落盘交给系统的「创建文档」选择器，用户自己决定放哪。
 */
object Exporter {

    /** 生成结果。{@code error} 非空时 {@code content} 为空。 */
    data class Doc(val fileName: String, val content: String, val error: String)

    @WorkerThread
    suspend fun build(context: Context, token: String): Doc {
        val snap = BridgeRepo.snapshot(token)
        if (!snap.reachable) {
            return Doc(
                "", "",
                if (token.isBlank()) "先在「增强 → MCP」生成令牌" else "能力桥不可达：${snap.error}",
            )
        }

        val now = Date()
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(now)
        val human = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT).format(now)
        val sb = StringBuilder(8 * 1024)

        sb.line("# 小爱plus 导出")
        sb.line()
        sb.line("> 导出时间：$human · 格式：Markdown")
        sb.line()

        environment(sb, context, snap)
        capabilities(sb, snap)
        tools(sb, token)
        memory(sb, token, "MEMORY", "记忆（MEMORY.md）")
        memory(sb, token, "OUTLINE", "记忆摘要（outline.md）")

        return Doc("xiaoi-plus-export-$stamp.md", sb.toString(), "")
    }

    // ------------------------------------------------------------- 各段

    private fun environment(sb: StringBuilder, context: Context, snap: BridgeRepo.Snapshot) {
        sb.line("## 1. 环境")
        sb.line()
        sb.line("- 应用：小爱plus ${appVersion(context)}")
        // 版本不写死：SDK 版本直接读常量，界面与导出口径一致
        sb.line("- SDK：${plus.xiaoi.module.core.SdkInfo.display()}")
        sb.line(
            "- 设备：${Build.BRAND} ${Build.MODEL}（Android ${Build.VERSION.RELEASE} / " +
                "API ${Build.VERSION.SDK_INT}）",
        )
        sb.line("- 架构：${Build.SUPPORTED_ABIS.joinToString(", ")}")
        sb.line("- 小爱：${targetVersion(context)}")
        sb.line("- Rust 内核：${NativeCore.version().ifEmpty { "未加载（${NativeCore.loadError()}）" }}")
        sb.line("- 已适配的小爱版本：${NativeCore.safeSupportedList().ifEmpty { "（读不到）" }}")
        sb.line("- MCP 协议：${Contract.MCP_PROTOCOL}")
        sb.line()
    }

    private fun capabilities(sb: StringBuilder, snap: BridgeRepo.Snapshot) {
        sb.line("## 2. 能力状态")
        sb.line()
        sb.line("| 项 | 值 |")
        sb.line("|---|---|")
        sb.line("| 模型重定向 | ${if (snap.hooksOn) "已安装" else "未安装"} |")
        sb.line("| 配置写入 | ${if (snap.prefsWritable) "可写" else "只读（hook 侧代理）"} |")
        sb.line("| 能力桥端口 | ${snap.port} |")
        sb.line("| 只读档工具数 | ${snap.toolsReadonly.size} |")
        sb.line("| 完整档工具数 | ${snap.toolsFull.size} |")
        sb.line()

        val cfg = snap.config
        if (cfg != null) {
            sb.line("### 当前配置（密钥已脱敏）")
            sb.line()
            sb.line("- 启用：${if (cfg["enabled"] == true) "是" else "否"}")
            sb.line("- 模型：${(cfg["model"] as? String).orEmpty().ifEmpty { "（未填）" }}")
            sb.line("- 端点：${(cfg["endpointHost"] as? String).orEmpty().ifEmpty { "（未填）" }}")
            sb.line(
                "- API Key：" +
                    if (cfg["apiKeySet"] == true) "已设置 ${cfg["apiKeyChars"]} 字符" else "未设置",
            )
            sb.line("- 请求头标识：${if (cfg["marker"] == true) "开" else "关"}")
            sb.line("- 提示词模式：${(cfg["promptMode"] as? String).orEmpty()}")
            sb.line()
        }

        val prompt = snap.prompt
        if (prompt != null) {
            sb.line("### 系统提示词")
            sb.line()
            sb.line("- 长度：${prompt["chars"]} / ${prompt["maxChars"]}")
            sb.line("- 注入出口：${prompt["exitsInstalled"]} 处")
            sb.line("- 实际命中：${prompt["injectionHits"]} 次")
            val ph = (prompt["placeholders"] as? List<*>)?.joinToString(" ") { it.toString() }
            if (!ph.isNullOrEmpty()) sb.line("- 占位符：$ph")
            sb.line()
        }
    }

    private suspend fun tools(sb: StringBuilder, token: String) {
        sb.line("## 3. 工具清单")
        sb.line()
        sb.line("只读档是**小爱自己**能看到的；完整档额外部分是本地客户端（含本设置页）可用的。")
        sb.line()

        val ro = BridgeRepo.tools(token, null)
        sb.line("### 只读档（${ro.size}）")
        sb.line()
        ro.forEach { sb.line("- `${it.name}` — ${it.description.ifEmpty { "（无描述）" }}") }
        sb.line()

        val full = BridgeRepo.tools(token, "full")
        val extra = full.filterNot { f -> ro.any { it.name == f.name } }
        if (extra.isNotEmpty()) {
            sb.line("### 完整档额外（${extra.size}）")
            sb.line()
            extra.forEach { sb.line("- `${it.name}` — ${it.description.ifEmpty { "（无描述）" }}") }
            sb.line()
        }
    }
    private suspend fun memory(sb: StringBuilder, token: String, file: String, title: String) {
        sb.line("## ${if (file == "MEMORY") 4 else 5}. $title")
        sb.line()
        val summary = BridgeRepo.memory(token, file)
        if (summary.error.isNotEmpty()) {
            sb.line("> 读取失败：${summary.error}")
            sb.line()
            return
        }
        if (summary.sections.isEmpty()) {
            sb.line("> 没有内容")
            sb.line()
            return
        }
        sb.line("共 ${summary.sections.size} 个小节、${summary.chars} 字符。")
        sb.line()
        for (section in summary.sections) {
            val one = BridgeRepo.memorySection(token, section, file)
            sb.line("### $section")
            sb.line()
            sb.line(one.text.ifEmpty { "（空）" })
            sb.line()
        }
    }

    // ------------------------------------------------------------- 小工具

    private fun StringBuilder.line(s: String = "") {
        append(s).append('\n')
    }

    private fun appVersion(context: Context): String = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "?"
    }.getOrDefault("?")

    private fun targetVersion(context: Context): String = runCatching {
        val info = context.packageManager
            .getPackageInfo(plus.xiaoi.module.core.config.ConfigProvider.Scope.DEFAULT_TARGET, 0)
        "${info.versionName}（${if (NativeCore.safeIsSupported(info.versionName)) "已适配" else "未适配"}）"
    }.getOrDefault("未安装")
}

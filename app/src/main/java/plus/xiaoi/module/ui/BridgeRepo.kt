/* SPDX-License-Identifier: GPL-3.0 */
package plus.xiaoi.module.ui

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import plus.xiaoi.module.Json
import plus.xiaoi.module.core.Contract
import plus.xiaoi.sdk.BridgeClient
import plus.xiaoi.sdk.HttpTransport

/**
 * 界面唯一的数据入口：全部走能力桥的 HTTP 接口。
 *
 * <p>为什么 UI 不直接读内部状态：设置页跑在自己的进程里，读不到小爱进程里的
 * hook 状态、日志环、注入计数。桥就是为这个场景存在的——界面和外部客户端
 * 用的是同一套接口，所以「界面显示正常」本身就是桥可用的一条证据。</p>
 *
 * <p>所有调用都在 IO 线程，且失败只返回数据（带上原因），不抛异常——网络/服务端
 * 不在是常态（小爱没起、桥没开），界面要能安静降级。</p>
 */
object BridgeRepo {

    private const val HOST = "127.0.0.1"

    /** 一次概览所需的全部数据。 */
    data class Snapshot(
        val reachable: Boolean,
        val error: String,
        val hooksOn: Boolean,
        val prefsWritable: Boolean,
        val port: Int,
        val coreVersion: String,
        val toolsReadonly: List<String>,
        val toolsFull: List<String>,
        val config: Map<*, *>?,
        val prompt: Map<*, *>?,
    ) {
        companion object {
            fun down(error: String) = Snapshot(
                reachable = false, error = error, hooksOn = false, prefsWritable = false,
                port = 0, coreVersion = "", toolsReadonly = emptyList(),
                toolsFull = emptyList(), config = null, prompt = null,
            )
        }
    }

    data class LogEntry(val seq: Long, val t: Long, val level: String, val msg: String)

    data class Logs(val entries: List<LogEntry>, val lastSeq: Long, val error: String)

    data class Memory(val sections: List<String>, val chars: Int, val text: String, val error: String)

    /** 单个小节的内容。 */
    data class MemorySection(val found: Boolean, val text: String, val error: String)

    /**
     * 写记忆：自动完成「先拿确认令牌 → 再执行」两步。
     *
     * 界面里已经是人在敲字、人在点按钮，意图明确，所以由界面代持令牌；
     * 协议上的两步确认照旧执行，不绕过服务端的闸门。
     *
     * @return null 表示成功，否则是错误文案
     */
    suspend fun memoryWrite(
        token: String,
        op: String,
        section: String,
        text: String,
    ): String? = withContext(Dispatchers.IO) {
        if (token.isEmpty()) return@withContext "未配置访问令牌"
        val args = mapOf<String, Any?>("op" to op, "section" to section, "text" to text)
        val first = tool(token, "xiaoai_memory", args, "full")
            ?: return@withContext "请求失败（能力桥未启动？）"
        val confirm = first["confirmToken"] as? String
        if (confirm.isNullOrEmpty()) {
            // 服务端可能直接执行（策略变化），也可能返回了错误
            if (first["ok"] == true) return@withContext null
            return@withContext (first["error"] as? String) ?: "写入被拒绝"
        }
        val second = tool(token, "xiaoai_memory", args + mapOf("confirmToken" to confirm), "full")
            ?: return@withContext "执行失败"
        if (second["ok"] == true) return@withContext null
        return@withContext (second["error"] as? String) ?: "写入失败"
    }

    suspend fun memorySection(
        token: String,
        section: String,
        file: String = "MEMORY",
        limit: Int = Contract.MEMORY_GET_LIMIT_MAX,
    ): MemorySection =
        withContext(Dispatchers.IO) {
            if (token.isEmpty()) return@withContext MemorySection(false, "", "未配置访问令牌")
            val data = tool(
                token, "xiaoai_memory",
                mapOf<String, Any?>(
                    "op" to "get", "section" to section, "file" to file, "limit" to limit,
                ), "full",
            ) ?: return@withContext MemorySection(false, "", "读取失败（需要完整档）")
            MemorySection(
                found = data["found"] == true,
                text = (data["text"] as? String).orEmpty(),
                error = "",
            )
        }


    suspend fun snapshot(token: String): Snapshot = withContext(Dispatchers.IO) {
        if (token.isEmpty()) return@withContext Snapshot.down("未配置访问令牌")
        val health = runCatching {
            BridgeClient.of(HOST, Contract.BRIDGE_PORT, token).health()
        }.getOrElse { return@withContext Snapshot.down(it.javaClass.simpleName) }
        if (!health.reachable) {
            return@withContext Snapshot.down(health.error.ifEmpty { "能力桥未启动（code=${health.code}）" })
        }

        val readonly = toolNames(token, null)
        val full = toolNames(token, "full")
        val config = tool(token, "xiaoai_config", null, null)
        val prompt = tool(token, "xiaoai_prompt", null, null)

        Snapshot(
            reachable = true,
            error = "",
            hooksOn = "on" == health.hooks,
            prefsWritable = "rw" == health.prefs,
            port = health.port,
            coreVersion = health.version,
            toolsReadonly = readonly,
            toolsFull = full,
            config = config,
            prompt = prompt,
        )
    }

    suspend fun logs(token: String, limit: Int, since: Long): Logs = withContext(Dispatchers.IO) {
        if (token.isEmpty()) return@withContext Logs(emptyList(), since, "未配置访问令牌")
        val body = runCatching {
            BridgeClient.of(HOST, Contract.BRIDGE_PORT, token).logs(limit, since)
        }.getOrNull() ?: return@withContext Logs(emptyList(), since, "能力桥未启动")

        val parsed = runCatching { Json.read(body) as? Map<*, *> }.getOrNull()
            ?: return@withContext Logs(emptyList(), since, "响应不是合法 JSON")
        val rows = parsed["entries"] as? List<*> ?: emptyList<Any?>()
        val out = rows.mapNotNull { row ->
            val m = row as? Map<*, *> ?: return@mapNotNull null
            LogEntry(
                seq = (m["seq"] as? Number)?.toLong() ?: 0L,
                t = (m["t"] as? Number)?.toLong() ?: 0L,
                level = m["level"] as? String ?: "I",
                msg = m["msg"] as? String ?: "",
            )
        }
        Logs(out, (parsed["lastSeq"] as? Number)?.toLong() ?: since, "")
    }

    suspend fun memory(token: String, file: String = "MEMORY"): Memory = withContext(Dispatchers.IO) {
        if (token.isEmpty()) return@withContext Memory(emptyList(), 0, "", "未配置访问令牌")
        val data = tool(token, "xiaoai_memory", mapOf<String, Any?>("op" to "get", "file" to file), "full")
            ?: return@withContext Memory(emptyList(), 0, "", "读取失败（需要 ?profile=full）")
        val secs = (data["sections"] as? List<*>)?.mapNotNull { it as? String } ?: emptyList()
        val preview = data["preview"] as? List<*> ?: emptyList<Any?>()
        val sb = StringBuilder()
        for (row in preview) {
            val m = row as? Map<*, *> ?: continue
            sb.append("## ").append(m["section"] as? String ?: "").append('\n')
            sb.append(m["text"] as? String ?: "").append("\n\n")
        }
        Memory(secs, (data["chars"] as? Number)?.toInt() ?: 0, sb.toString().trim(), "")
    }

    // ------------------------------------------------------------- 内部

    /** 工具名 + 描述（导出用）。 */
    data class ToolInfo(val name: String, val description: String)
    suspend fun tools(token: String, profile: String?): List<ToolInfo> =
        withContext(Dispatchers.IO) {
            val res = mcp(token, profile, "tools/list", null) ?: return@withContext emptyList()
            val list = res["tools"] as? List<*> ?: return@withContext emptyList()
            list.mapNotNull { row ->
                val m = row as? Map<*, *> ?: return@mapNotNull null
                val n = m["name"] as? String ?: return@mapNotNull null
                ToolInfo(n, (m["description"] as? String).orEmpty())
            }
        }
    private fun toolNames(token: String, profile: String?): List<String> {
        val res = mcp(token, profile, "tools/list", null) ?: return emptyList()
        val tools = res["tools"] as? List<*> ?: return emptyList()
        return tools.mapNotNull { (it as? Map<*, *>)?.get("name") as? String }
    }

    private fun tool(
        token: String,
        name: String,
        args: Map<String, Any?>?,
        profile: String?,
    ): Map<*, *>? {
        val params = Json.obj()
        params["name"] = name
        if (args != null) params["arguments"] = args
        val res = mcp(token, profile, "tools/call", params) ?: return null
        val content = res["content"] as? List<*> ?: return null
        val text = ((content.firstOrNull() as? Map<*, *>)?.get("text") as? String) ?: return null
        return runCatching { Json.read(text) as? Map<*, *> }.getOrNull()
    }

    private fun mcp(
        token: String,
        profile: String?,
        method: String,
        params: Map<String, Any?>?,
    ): Map<*, *>? {
        val body = Json.obj()
        body["jsonrpc"] = "2.0"
        body["id"] = 1
        body["method"] = method
        if (params != null) body["params"] = params

        val path = if (profile == null) "/mcp" else "/mcp?profile=$profile"
        val r = runCatching {
            HttpTransport("http://$HOST:${Contract.BRIDGE_PORT}", token, 1200, 4000)
                .postJson(path, Json.write(body))
        }.getOrNull() ?: return null
        if (!r.ok()) return null
        val parsed = runCatching { Json.read(r.body) as? Map<*, *> }.getOrNull() ?: return null
        return parsed["result"] as? Map<*, *>
    }
}

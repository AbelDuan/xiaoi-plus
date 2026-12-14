/* SPDX-License-Identifier: Apache-2.0 */
package plus.xiaoi.sdk;

import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

import plus.xiaoi.module.Json;
import plus.xiaoi.module.core.ToolCatalog;

/**
 * MCP JSON-RPC 2.0 客户端（纯 JVM，零依赖）。
 *
 * <p>只实现 MCP Streamable HTTP 的最小子集：{@code initialize} / {@code ping} /
 * {@code tools/list} / {@code tools/call}。足够驱动任何兼容的服务端，
 * 包括本项目的 8771 MCP。</p>
 *
 * <p>设计取向：**不抛异常**。网络失败、HTTP 非 2xx、JSON-RPC error
 * 统一收敛成 {@link Result}，调用方用 if 判断而不是 try/catch。</p>
 */
public final class McpClient {

    /** 本客户端实现的协议版本。 */
    public static final String PROTOCOL = "2025-03-26";

    private final HttpTransport http;
    private final AtomicLong ids = new AtomicLong();

    public McpClient(HttpTransport http) {
        if (http == null) throw new IllegalArgumentException("http 不能为空");
        this.http = http;
    }

    /** 便于日志排查：只暴露端点，不含 token。 */
    @Override
    public String toString() {
        return "McpClient(" + http.baseUrl() + ")";
    }

    /** 便捷构造：{@code http://host:port}。 */
    public static McpClient of(String host, int port, String token) {
        return new McpClient(new HttpTransport("http://" + host + ":" + port, token));
    }

    // ------------------------------------------------------------- 标准方法

    /** {@code initialize}：返回服务端的协议版本与 serverInfo。 */
    public Result initialize() {
        Map<String, Object> params = Json.obj();
        params.put("protocolVersion", PROTOCOL);
        return call("initialize", params);
    }

    /** {@code ping}：探活，不需要任何参数。 */
    public Result ping() {
        return call("ping", null);
    }

    /** {@code tools/list}：返回 {@code tools} 数组（服务端默认档位）。 */
    public Result toolsList() {
        return toolsList(null);
    }

    /**
     * {@code tools/list}（指定档位）。
     *
     * @param profile {@code readonly} / {@code full}；null 或空串用服务端默认（只读）
     */
    public Result toolsList(String profile) {
        return call("tools/list", null, profile);
    }

    /**
     * {@code tools/call}（服务端默认档位）。
     *
     * @param tool 工具名
     * @param args 参数对象；null 视为空对象
     */
    public Result toolsCall(String tool, Map<String, Object> args) {
        return toolsCall(tool, args, null);
    }

    /**
     * {@code tools/call}（指定档位）。
     *
     * <p>写类工具（记忆写、热切换模型）只在 {@code full} 档存在，用默认档调用会拿到
     * 「工具不存在」——所以写操作必须显式传 {@code ToolCatalog.PROFILE_FULL}。</p>
     */
    public Result toolsCall(String tool, Map<String, Object> args, String profile) {
        if (tool == null || tool.trim().length() == 0) {
            return Result.failure(0, "missing tool name", null);
        }
        Map<String, Object> params = Json.obj();
        params.put("name", tool.trim());
        params.put("arguments", args == null ? Json.obj() : args);
        return call("tools/call", params, profile);
    }

    /** {@code tools/call} 的字符串参数重载；参数不是合法 JSON 对象时返回失败。 */
    public Result toolsCall(String tool, String argsJson) {
        return toolsCall(tool, argsJson, null);
    }

    /** {@code tools/call} 的字符串参数重载（指定档位）。 */
    public Result toolsCall(String tool, String argsJson, String profile) {
        Object v;
        try {
            v = Json.read(argsJson == null || argsJson.trim().length() == 0 ? "{}" : argsJson);
        } catch (Throwable t) {
            return Result.failure(0, "arguments is not valid JSON", null);
        }
        if (!(v instanceof Map)) {
            return Result.failure(0, "arguments must be a JSON object", null);
        }
        @SuppressWarnings("unchecked")
        Map<String, Object> m = (Map<String, Object>) v;
        return toolsCall(tool, m, profile);
    }

    // ------------------------------------------------------------- 传输

    /**
     * 发一条 JSON-RPC 请求。
     *
     * <p>返回 {@link Result}，其 {@code result} 字段是响应里的 {@code result} 对象；
     * 出现 {@code error} 时 {@code ok=false} 且 {@code code} 是 JSON-RPC 错误码
     * （负数），便于区分「协议错误」与「HTTP 错误」（正数）。</p>
     */
    public Result call(String method, Map<String, Object> params) {
        return call(method, params, null);
    }

    /**
     * 发一条 JSON-RPC 请求（指定档位）。
     *
     * @param profile {@code readonly} / {@code full}；null 或空串走 {@code /mcp}
     */
    public Result call(String method, Map<String, Object> params, String profile) {
        if (method == null || method.trim().length() == 0) {
            return Result.failure(0, "missing method", null);
        }

        Map<String, Object> req = Json.obj();
        req.put("jsonrpc", "2.0");
        req.put("id", ids.incrementAndGet());
        req.put("method", method.trim());
        if (params != null) req.put("params", params);

        HttpTransport.Response r = http.postJson(ToolCatalog.mcpPath(profile), Json.write(req));
        if (r.unreachable()) {
            return Result.failure(0, "unreachable: " + r.body, null);
        }
        if (!r.ok()) {
            return Result.failure(r.code, "HTTP " + r.code + " " + r.body, null);
        }

        Object parsed;
        try {
            parsed = Json.read(r.body);
        } catch (Throwable t) {
            return Result.failure(-32700, "parse error", r.body);
        }
        if (!(parsed instanceof Map)) {
            return Result.failure(-32700, "response is not a JSON object", r.body);
        }
        Map<?, ?> m = (Map<?, ?>) parsed;

        Object err = m.get("error");
        if (err instanceof Map) {
            Map<?, ?> e = (Map<?, ?>) err;
            Object code = e.get("code");
            Object msg = e.get("message");
            int c = code instanceof Number ? ((Number) code).intValue() : -32603;
            return Result.failure(c, msg == null ? "unknown error" : String.valueOf(msg), r.body);
        }

        Object result = m.get("result");
        if (!(result instanceof Map)) {
            return Result.failure(-32603, "response has no result object", r.body);
        }
        @SuppressWarnings("unchecked")
        Map<String, Object> rm = (Map<String, Object>) result;
        return Result.success(rm, r.body);
    }

    // ------------------------------------------------------------- 结果

    /** 一次 JSON-RPC 调用的结果。 */
    public static final class Result {
        public final boolean ok;
        /** JSON-RPC 错误码（负数）或 HTTP 状态码（正数）；0 表示连接失败。 */
        public final int code;
        public final String error;
        /** {@code result} 对象；失败时为 null。 */
        public final Map<String, Object> result;
        /** 原始响应体，便于排查。 */
        public final String raw;

        private Result(boolean ok, int code, String error,
                       Map<String, Object> result, String raw) {
            this.ok = ok;
            this.code = code;
            this.error = error == null ? "" : error;
            this.result = result;
            this.raw = raw == null ? "" : raw;
        }

        static Result success(Map<String, Object> result, String raw) {
            return new Result(true, 0, "", result, raw);
        }

        static Result failure(int code, String error, String raw) {
            return new Result(false, code, error, null, raw);
        }

        /** 取 {@code result} 里的一个字符串字段。 */
        public String str(String key) {
            return result == null ? "" : Json.optString(result, key, "");
        }

        /**
         * 把工具结果里的 {@code content[0].text} 解析成 JSON 对象。
         *
         * <p>MCP 的工具统一把结构化结果放在 MCP content 的第一段文本里，
         * 调用方几乎总是想直接拿那个对象。解析失败、不是对象、没有 content 时返回 null，
         * 不抛异常（与整个客户端「不抛」的约定一致）。</p>
         */
        public Map<String, Object> toolPayload() {
            if (result == null) return null;
            Object content = result.get("content");
            if (!(content instanceof java.util.List)) return null;
            java.util.List<?> list = (java.util.List<?>) content;
            if (list.isEmpty()) return null;
            Object first = list.get(0);
            if (!(first instanceof Map)) return null;
            Object text = ((Map<?, ?>) first).get("text");
            if (!(text instanceof String)) return null;
            try {
                Object parsed = Json.read((String) text);
                if (!(parsed instanceof Map)) return null;
                @SuppressWarnings("unchecked")
                Map<String, Object> m = (Map<String, Object>) parsed;
                return m;
            } catch (Throwable t) {
                return null;
            }
        }

        @Override
        public String toString() {
            return ok ? ("ok " + (result == null ? "{}" : result.keySet())) : ("error[" + code + "] " + error);
        }
    }
}

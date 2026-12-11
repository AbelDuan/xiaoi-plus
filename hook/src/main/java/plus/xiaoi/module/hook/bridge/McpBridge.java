/* SPDX-License-Identifier: GPL-3.0 */
package plus.xiaoi.module.hook.bridge;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import java.util.Map;

import plus.xiaoi.module.Json;
import plus.xiaoi.module.core.Contract;

/**
 * MCP 协议的纯逻辑层：一个请求体进，一个响应体出（纯 JVM，无 I/O）。
 *
 * <p>为什么把协议处理从 socket 里拆出来：HTTP 解析、线程、超时这些容易在真机上
 * 出问题，但协议语义（方法分发、参数校验、错误码）必须能被单测覆盖。分开之后，
 * {@link BridgeServer} 只负责搬运字节，这里可以对着字符串断言。</p>
 *
 * <p>工具本身的数据由 {@link Tools} 提供——宿主要给什么就实现什么，
 * 协议层不关心它是读配置还是读日志。</p>
 *
 * <p><b>只读</b>：这一版只暴露四个只读工具，没有任何会改配置/控制设备的能力，
 * 所以不需要确认令牌、幂等键与审计。加写操作必须先补这三样。</p>
 */
public final class McpBridge {

    public static final String SERVER_NAME = "xiaoi-plus";

    /** 四个只读工具的数据来源。 */
    public interface Tools {
        /** 核心 hook 是否完整生效（health 的 hooks= 字段）。 */
        boolean hooksActive();

        Map<String, Object> status();

        Map<String, Object> config();

        Map<String, Object> logs(int limit, long since);

        Map<String, Object> stats(int days);
    }

    /** initialize 返回的 instructions：告诉模型这组工具怎么用。 */
    static final String INSTRUCTIONS =
            "这是本机小米超级小爱（XiaoAI）的模块诊断接口，只读。"
            + "先调 xiaoai_status 看模块是否生效、桥端口与已适配版本；"
            + "xiaoai_config 看当前生效配置（端点/模型/提示词，密钥已脱敏）；"
            + "xiaoai_logs 看最近运行日志（按 seq 增量拉取）；"
            + "xiaoai_stats 看本桥被调用次数。"
            + "所有工具都不会修改任何配置，也不会控制设备。";

    private final Tools tools;
    private final StatsCounter stats;
    private final String token;
    private final String version;

    public McpBridge(Tools tools, StatsCounter stats, String token, String version) {
        if (tools == null) throw new IllegalArgumentException("tools 不能为空");
        this.tools = tools;
        this.stats = stats;
        this.token = token == null ? "" : token;
        this.version = version == null ? "" : version;
    }

    /**
     * 处理一条 JSON-RPC 2.0 请求。
     *
     * @return 响应体；通知（没有 id）返回 {@code null}，调用方应回 202 空响应
     */
    public String handle(String body) {
        Object parsed;
        try {
            parsed = Json.read(body);
        } catch (Throwable t) {
            return error(null, -32700, "请求体不是合法 JSON");
        }
        if (!(parsed instanceof Map)) {
            return error(null, -32600, "只接受单个 JSON-RPC 请求对象");
        }
        Map<?, ?> req = (Map<?, ?>) parsed;
        Object id = req.get("id");
        String method = Json.optString(req, "method", "");
        if (method.length() == 0) {
            return error(id, -32600, "缺少 method");
        }
        // 通知：不产生响应
        if (!req.containsKey("id")) {
            return null;
        }
        if ("initialize".equals(method)) {
            return result(id, initializeResult());
        }
        if ("ping".equals(method)) {
            return result(id, Json.obj());
        }
        if ("tools/list".equals(method)) {
            return result(id, toolsListResult());
        }
        if ("tools/call".equals(method)) {
            return callTool(id, req.get("params"));
        }
        return error(id, -32601, "未知方法 " + method);
    }

    /** 工具清单（给 /health 报数量用）。 */
    public int toolCount() {
        return 4;
    }

    /** {@code GET /logs} 的响应体。不计入调用统计（统计只算 MCP tools/call）。 */
    public String logsJson(int limit, long since) {
        return Json.write(tools.logs(limit, since));
    }

    /** {@code GET /stats} 的响应体。 */
    public String statsJson(int days) {
        return Json.write(tools.stats(days));
    }

    /**
     * 校验 {@code Authorization} 头。
     *
     * <p>空令牌一律拒绝：宁可服务起不来，也不要开一个无鉴权的本地端口。</p>
     */
    public boolean authorized(String headerValue) {
        if (token.length() == 0 || headerValue == null) return false;
        byte[] expect = ("Bearer " + token).getBytes(StandardCharsets.UTF_8);
        byte[] actual = headerValue.trim().getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(expect, actual);
    }

    /** {@code GET /health} 的纯文本体。保持 k=v 短值，便于客户端正则解析。 */
    public String healthString(int port) {
        return "ok"
                + " port=" + port
                + " auth=token"
                + " tools=" + toolCount()
                + " agent=down"
                + " hooks=" + (tools.hooksActive() ? "on" : "off")
                + " version=" + (version.length() == 0 ? "?" : version);
    }

    // ------------------------------------------------------------- 结果构造

    private Map<String, Object> initializeResult() {
        Map<String, Object> r = Json.obj();
        r.put("protocolVersion", Contract.MCP_PROTOCOL);
        Map<String, Object> caps = Json.obj();
        Map<String, Object> toolsCap = Json.obj();
        toolsCap.put("listChanged", Boolean.FALSE);
        caps.put("tools", toolsCap);
        r.put("capabilities", caps);
        Map<String, Object> info = Json.obj();
        info.put("name", SERVER_NAME);
        info.put("version", version.length() == 0 ? "0" : version);
        r.put("serverInfo", info);
        r.put("instructions", INSTRUCTIONS);
        return r;
    }

    private Map<String, Object> toolsListResult() {
        Map<String, Object> r = Json.obj();
        List<Object> list = Json.arr();
        list.add(tool("xiaoai_status",
                "探活：返回模块内核版本、hook 是否生效、能力桥端口、鉴权状态与已适配的小爱版本。"
                        + "排查「模块到底装上了没」时第一个调它。",
                schema()));
        list.add(tool("xiaoai_config",
                "读取当前生效配置：端点（只给 host）、API Key 是否已设置及长度、模型名、请求头标识、"
                        + "提示词模式与长度。密钥永远不返回明文。",
                schema()));
        list.add(tool("xiaoai_logs",
                "读取模块运行日志（进程内环形缓冲，最多保留 300 条）。"
                        + "since 传上一次拿到的最大 seq 可增量拉取。",
                logsSchema()));
        list.add(tool("xiaoai_stats",
                "能力桥自身的调用统计：按天聚合、按工具分桶。"
                        + "注意这是「工具被调用次数」，不是小爱的模型请求次数。",
                statsSchema()));
        r.put("tools", list);
        return r;
    }

    private String callTool(Object id, Object paramsObj) {
        if (!(paramsObj instanceof Map)) {
            return error(id, -32602, "缺少 params 或类型不对");
        }
        Map<?, ?> params = (Map<?, ?>) paramsObj;
        String name = Json.optString(params, "name", "");
        if (name.length() == 0) {
            return error(id, -32602, "缺少工具名");
        }
        Map<?, ?> args = params.get("arguments") instanceof Map
                ? (Map<?, ?>) params.get("arguments") : null;

        Map<String, Object> data;
        if ("xiaoai_status".equals(name)) {
            data = tools.status();
        } else if ("xiaoai_config".equals(name)) {
            data = tools.config();
        } else if ("xiaoai_logs".equals(name)) {
            int limit = (int) clamp(Json.optLong(args, "limit", Contract.LOGS_LIMIT_DEFAULT),
                    1, Contract.LOGS_LIMIT_MAX);
            long since = Math.max(0L, Json.optLong(args, "since", 0L));
            data = tools.logs(limit, since);
        } else if ("xiaoai_stats".equals(name)) {
            int days = (int) clamp(Json.optLong(args, "days", Contract.STATS_DAYS_DEFAULT),
                    1, Contract.STATS_DAYS_MAX);
            data = tools.stats(days);
        } else {
            return error(id, -32602, "未知工具 " + name);
        }
        if (stats != null) {
            stats.record(name, System.currentTimeMillis());
        }
        return result(id, toolResult(data));
    }

    /** MCP 的 tools/call 结果：正文放在 content[0].text 里，内容是 JSON 串。 */
    private static Map<String, Object> toolResult(Map<String, Object> data) {
        Map<String, Object> r = Json.obj();
        List<Object> content = Json.arr();
        Map<String, Object> text = Json.obj();
        text.put("type", "text");
        text.put("text", Json.write(data == null ? Json.obj() : data));
        content.add(text);
        r.put("content", content);
        r.put("isError", Boolean.FALSE);
        return r;
    }

    private static String result(Object id, Map<String, Object> result) {
        Map<String, Object> r = Json.obj();
        r.put("jsonrpc", "2.0");
        r.put("id", id);
        r.put("result", result);
        return Json.write(r);
    }

    private static String error(Object id, int code, String message) {
        Map<String, Object> r = Json.obj();
        r.put("jsonrpc", "2.0");
        r.put("id", id);
        Map<String, Object> e = Json.obj();
        e.put("code", code);
        e.put("message", message);
        r.put("error", e);
        return Json.write(r);
    }

    private static Map<String, Object> tool(String name, String description,
                                            Map<String, Object> inputSchema) {
        Map<String, Object> t = Json.obj();
        t.put("name", name);
        t.put("description", description);
        t.put("inputSchema", inputSchema);
        return t;
    }

    private static Map<String, Object> schema() {
        Map<String, Object> s = Json.obj();
        s.put("type", "object");
        s.put("properties", Json.obj());
        return s;
    }

    private static Map<String, Object> logsSchema() {
        Map<String, Object> s = schema();
        Map<String, Object> props = Json.obj();
        props.put("limit", intProp(1, Contract.LOGS_LIMIT_MAX,
                "条数上限，默认 " + Contract.LOGS_LIMIT_DEFAULT));
        props.put("since", intProp(0, Long.MAX_VALUE, "只返回 seq 比它大的日志，0 表示不限"));
        s.put("properties", props);
        return s;
    }

    private static Map<String, Object> statsSchema() {
        Map<String, Object> s = schema();
        Map<String, Object> props = Json.obj();
        props.put("days", intProp(1, Contract.STATS_DAYS_MAX,
                "统计天数，默认 " + Contract.STATS_DAYS_DEFAULT));
        s.put("properties", props);
        return s;
    }

    private static Map<String, Object> intProp(long min, long max, String desc) {
        Map<String, Object> p = Json.obj();
        p.put("type", "integer");
        p.put("minimum", min);
        p.put("maximum", max);
        p.put("description", desc);
        return p;
    }

    private static long clamp(long v, long min, long max) {
        return v < min ? min : (v > max ? max : v);
    }
}

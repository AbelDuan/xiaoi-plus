/* SPDX-License-Identifier: Apache-2.0 */
package plus.xiaoi.sdk.server;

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
 * 出问题，但协议语义（方法分发、错误码、档位过滤、工具执行）必须能被单测覆盖。
 * 分开之后 {@link BridgeServer} 只负责搬运字节。</p>
 *
 * <p>工具本身由 {@link ToolRegistry} 登记，本类不认识任何具体的工具名——宿主想暴露什么
 * 就登记什么。服务端级信息（探活、说明、/logs、/stats）由 {@link Host} 提供。</p>
 *
 * <h2>权限</h2>
 *
 * <p>每个工具自己声明是否只读（{@link McpTool#readonly()}）。只读档（默认）只暴露只读工具；
 * 写类必须显式 {@code ?profile=full}。语音助手自动注册时用只读档——它不该能改自己的配置。</p>
 *
 * <h2>写操作</h2>
 *
 * <p>两步确认（先签发令牌、带令牌回来才执行）由工具自己用 {@link McpTool.Context#gate}
 * 实现，本类只负责把 {@link McpTool.ParamException} 翻成 {@code -32602}。</p>
 */
public final class McpBridge {

    private final ToolRegistry registry;
    private final Host host;
    private final StatsCounter stats;
    private final WriteGate gate;
    private final String token;

    public McpBridge(ToolRegistry registry, Host host, StatsCounter stats, String token) {
        this(registry, host, stats, new WriteGate(), token);
    }

    public McpBridge(ToolRegistry registry, Host host, StatsCounter stats, WriteGate gate,
                     String token) {
        if (registry == null) throw new IllegalArgumentException("registry 不能为空");
        if (host == null) throw new IllegalArgumentException("host 不能为空");
        this.registry = registry;
        this.host = host;
        this.stats = stats;
        this.gate = gate == null ? new WriteGate() : gate;
        this.token = token == null ? "" : token;
    }

    // ------------------------------------------------------------- 入口

    /** 只读档入口（测试与兼容用）。 */
    public String handle(String body) {
        return handle(body, ToolProfile.READONLY_PROFILE);
    }

    /**
     * 处理一条 JSON-RPC 2.0 请求。
     *
     * @param profile 本次请求的档位（由 URL 的 {@code ?profile=} 决定）
     * @return 响应体；通知（没有 id）返回 {@code null}，调用方应回 202 空响应
     */
    public String handle(String body, ToolProfile profile) {
        ToolProfile p = profile == null ? ToolProfile.READONLY_PROFILE : profile;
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
        if (!req.containsKey("id")) {
            return null;
        }
        if ("initialize".equals(method)) {
            return result(id, initializeResult(p));
        }
        if ("ping".equals(method)) {
            return result(id, Json.obj());
        }
        if ("tools/list".equals(method)) {
            return result(id, toolsListResult(p));
        }
        if ("tools/call".equals(method)) {
            return callTool(id, req.get("params"), p);
        }
        return error(id, -32601, "未知方法 " + method);
    }

    /** 当前档位下的工具数（health 的 tools= 字段）。 */
    public int toolCount(ToolProfile profile) {
        return registry.visible(profile).size();
    }

    /** {@code GET /logs} 的响应体。不计入调用统计（统计只算 MCP tools/call）。 */
    public String logsJson(int limit, long since) {
        return Json.write(host.logs(limit, since));
    }

    /** {@code GET /stats} 的响应体。 */
    public String statsJson(int days) {
        return Json.write(host.stats(days));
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
    public String healthString(int port, ToolProfile profile) {
        ToolProfile p = profile == null ? ToolProfile.READONLY_PROFILE : profile;
        String extra = host.extraHealth();
        return "ok"
                + " port=" + port
                + " auth=token"
                + " tools=" + toolCount(p)
                + " profile=" + p.name()
                + (extra == null || extra.length() == 0 ? "" : " " + extra)
                + " hooks=" + (host.hooksActive() ? "on" : "off")
                + " prefs=" + (host.writable() ? "rw" : "ro")
                + " version=" + (host.serverVersion().length() == 0
                        ? "?" : host.serverVersion());
    }

    /** 审计快照（给宿主的 status 工具用）。 */
    public WriteGate gate() {
        return gate;
    }

    // ------------------------------------------------------------- 结果构造

    private Map<String, Object> initializeResult(ToolProfile profile) {
        Map<String, Object> r = Json.obj();
        r.put("protocolVersion", Contract.MCP_PROTOCOL);
        Map<String, Object> caps = Json.obj();
        Map<String, Object> toolsCap = Json.obj();
        toolsCap.put("listChanged", Boolean.FALSE);
        caps.put("tools", toolsCap);
        r.put("capabilities", caps);
        Map<String, Object> info = Json.obj();
        info.put("name", host.serverName());
        String v = host.serverVersion();
        info.put("version", v.length() == 0 ? "0" : v);
        r.put("serverInfo", info);
        r.put("instructions", host.instructions(profile.isFull()));
        return r;
    }

    private Map<String, Object> toolsListResult(ToolProfile profile) {
        Map<String, Object> r = Json.obj();
        List<Object> list = Json.arr();
        for (McpTool t : registry.visible(profile)) {
            Map<String, Object> row = Json.obj();
            row.put("name", t.name());
            row.put("description", t.description());
            row.put("inputSchema", t.inputSchema());
            list.add(row);
        }
        r.put("tools", list);
        return r;
    }

    private String callTool(Object id, Object paramsObj, ToolProfile profile) {
        if (!(paramsObj instanceof Map)) {
            return error(id, -32602, "缺少 params 或类型不对");
        }
        Map<?, ?> params = (Map<?, ?>) paramsObj;
        String name = Json.optString(params, "name", "");
        if (name.length() == 0) {
            return error(id, -32602, "缺少工具名");
        }
        McpTool tool = registry.find(name);
        if (tool == null) {
            return error(id, -32602, "未知工具 " + name);
        }
        if (!tool.readonly() && !profile.isFull()) {
            return error(id, -32602, "工具 " + name + " 不在 " + profile.name()
                    + " 档位内；需要 ?profile=" + ToolProfile.FULL);
        }
        Map<String, Object> args = Json.obj();
        if (params.get("arguments") instanceof Map) {
            Map<?, ?> raw = (Map<?, ?>) params.get("arguments");
            for (Map.Entry<?, ?> e : raw.entrySet()) {
                if (e.getKey() != null) args.put(String.valueOf(e.getKey()), e.getValue());
            }
        }

        Map<String, Object> data;
        try {
            data = tool.call(new McpTool.Context(gate, host.serverVersion(), profile.isFull()), args);
        } catch (McpTool.ParamException e) {
            return error(id, -32602, e.getMessage());
        } catch (Throwable t) {
            // 工具炸了也不能把整个服务带走：如实回报，不假装成功
            String msg = t.getClass().getSimpleName()
                    + (t.getMessage() == null ? "" : ": " + t.getMessage());
            return error(id, -32603, "工具执行失败：" + msg);
        }
        if (stats != null) {
            stats.record(name, System.currentTimeMillis());
        }
        return Json.write(toolOk(id, data));
    }

    /** 把工具返回的 Map 包成 MCP 的 {@code content[].text} 结果对象。 */
    public static Map<String, Object> toolOk(Object id, Map<String, Object> data) {
        Map<String, Object> r = Json.obj();
        List<Object> content = Json.arr();
        Map<String, Object> text = Json.obj();
        text.put("type", "text");
        text.put("text", Json.write(data == null ? Json.obj() : data));
        content.add(text);
        r.put("content", content);
        r.put("isError", Boolean.FALSE);
        return resultMap(id, r);
    }

    private static Map<String, Object> resultMap(Object id, Map<String, Object> result) {
        Map<String, Object> r = Json.obj();
        r.put("jsonrpc", "2.0");
        r.put("id", id);
        r.put("result", result);
        return r;
    }

    private static String result(Object id, Map<String, Object> result) {
        return Json.write(resultMap(id, result));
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

    /** 「需要确认」的响应体：工具与宿主都可能要用，所以公开。 */
    public static Map<String, Object> confirmation(WriteGate.Ticket t, Map<String, Object> preview) {
        Map<String, Object> m = Json.obj();
        m.put("needsConfirmation", Boolean.TRUE);
        m.put("confirmToken", t.token);
        m.put("expiresInMs", Contract.CONFIRM_TTL_MS);
        m.put("action", t.action);
        m.put("preview", preview);
        m.put("hint", "把 confirmToken 作为参数再调一次同一工具才会真正执行");
        return m;
    }
}

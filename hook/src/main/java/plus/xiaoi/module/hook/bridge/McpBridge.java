/* SPDX-License-Identifier: GPL-3.0 */
package plus.xiaoi.module.hook.bridge;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import plus.xiaoi.module.Json;
import plus.xiaoi.module.core.Contract;

/**
 * MCP 协议的纯逻辑层：一个请求体进，一个响应体出（纯 JVM，无 I/O）。
 *
 * <p>为什么把协议处理从 socket 里拆出来：HTTP 解析、线程、超时这些容易在真机上
 * 出问题，但协议语义（方法分发、参数校验、错误码、profile 过滤、确认令牌）必须
 * 能被单测覆盖。分开之后 {@link BridgeServer} 只负责搬运字节。</p>
 *
 * <p>工具本身的数据由 {@link Tools} 提供——宿主要给什么就实现什么，
 * 协议层不关心它是读配置还是读文件。</p>
 *
 * <h3>权限</h3>
 *
 * <p>每个工具声明自己属于哪个 {@link ToolProfile}。只读档（默认）只有
 * status / config / logs / stats / prompt；记忆类与写类必须 {@code ?profile=full}。
 * 小爱自动注册时用的是只读档——语音助手不该能改自己的配置。</p>
 *
 * <h3>写操作</h3>
 *
 * <p>所有写操作走 {@link WriteGate}：先签发确认令牌（带参数指纹），带令牌回来才
 * 执行，并留审计。参数变了令牌就作废，防止「确认 A 却执行 B」。</p>
 */
public final class McpBridge {

    public static final String SERVER_NAME = "xiaoi-plus";

    // ------------------------------------------------------------- 工具名
    public static final String T_STATUS = "xiaoai_status";
    public static final String T_CONFIG = "xiaoai_config";
    public static final String T_LOGS = "xiaoai_logs";
    public static final String T_STATS = "xiaoai_stats";
    public static final String T_PROMPT = "xiaoai_prompt";
    public static final String T_MEMORY = "xiaoai_memory";
    public static final String T_SWITCH_MODEL = "xiaoai_switch_model";

    /** 工具的数据来源。 */
    public interface Tools {
        /** 核心 hook 是否完整生效（health 的 hooks= 字段）。 */
        boolean hooksActive();

        /** 配置是否可写（health 的 prefs= 字段）。false 时配置写一律降级。 */
        boolean prefsWritable();

        Map<String, Object> status();

        Map<String, Object> config();

        Map<String, Object> logs(int limit, long since);

        Map<String, Object> stats(int days);

        /** 系统提示词现状（含注入命中次数）。 */
        Map<String, Object> prompt();

        /** 读记忆小节。 */
        Map<String, Object> memoryRead(String file, String section, int limit);

        /** 追加到记忆小节（幂等由实现保证）。 */
        Map<String, Object> memoryAppend(String file, String section, String text);

        /** 整体替换记忆小节。 */
        Map<String, Object> memoryReplace(String file, String section, String text);
        /** 写配置（经 App 进程 relay）；返回 {ok, applied[], note} 或 {ok:false, error}。 */
        Map<String, Object> configWrite(List<ConfigWrite.Op> ops);
    }

    /** 一个工具的静态定义。 */
    private static final class Spec {
        final String name;
        final String description;
        final boolean readonly;
        final Map<String, Object> schema;

        Spec(String name, String description, boolean readonly, Map<String, Object> schema) {
            this.name = name;
            this.description = description;
            this.readonly = readonly;
            this.schema = schema;
        }
    }

    private static final List<Spec> SPECS = buildSpecs();

    private final Tools tools;
    private final StatsCounter stats;
    private final String token;
    private final String version;
    private final WriteGate gate;

    public McpBridge(Tools tools, StatsCounter stats, String token, String version) {
        this(tools, stats, new WriteGate(), token, version);
    }

    public McpBridge(Tools tools, StatsCounter stats, WriteGate gate, String token, String version) {
        if (tools == null) throw new IllegalArgumentException("tools 不能为空");
        this.tools = tools;
        this.stats = stats;
        this.gate = gate == null ? new WriteGate() : gate;
        this.token = token == null ? "" : token;
        this.version = version == null ? "" : version;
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
        int n = 0;
        for (Spec s : SPECS) {
            if (allowed(profile, s)) n++;
        }
        return n;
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
    public String healthString(int port, ToolProfile profile) {
        ToolProfile p = profile == null ? ToolProfile.READONLY_PROFILE : profile;
        return "ok"
                + " port=" + port
                + " auth=token"
                + " tools=" + toolCount(p)
                + " profile=" + p.name()
                + " agent=down"
                + " hooks=" + (tools.hooksActive() ? "on" : "off")
                + " prefs=" + (tools.prefsWritable() ? "rw" : "ro")
                + " version=" + (version.length() == 0 ? "?" : version);
    }

    /** 审计快照（给 {@code xiaoai_status} 的完整档用）。 */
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
        info.put("name", SERVER_NAME);
        info.put("version", version.length() == 0 ? "0" : version);
        r.put("serverInfo", info);
        r.put("instructions", profile.isFull() ? INSTRUCTIONS_FULL : INSTRUCTIONS_READONLY);
        return r;
    }

    private Map<String, Object> toolsListResult(ToolProfile profile) {
        Map<String, Object> r = Json.obj();
        List<Object> list = Json.arr();
        for (Spec s : SPECS) {
            if (!allowed(profile, s)) continue;
            Map<String, Object> t = Json.obj();
            t.put("name", s.name);
            t.put("description", s.description);
            t.put("inputSchema", s.schema);
            list.add(t);
        }
        r.put("tools", list);
        return r;
    }

    private boolean allowed(ToolProfile profile, Spec s) {
        ToolProfile p = profile == null ? ToolProfile.READONLY_PROFILE : profile;
        return s.readonly || p.isFull();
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
        Spec spec = find(name);
        if (spec == null) {
            return error(id, -32602, "未知工具 " + name);
        }
        if (!allowed(profile, spec)) {
            return error(id, -32602, "工具 " + name + " 不在 " + profile.name()
                    + " 档位内；需要 ?profile=" + ToolProfile.FULL);
        }
        Map<?, ?> args = params.get("arguments") instanceof Map
                ? (Map<?, ?>) params.get("arguments") : null;

        String response;
        if (T_STATUS.equals(name)) {
            response = toolOk(id, tools.status());
        } else if (T_CONFIG.equals(name)) {
            response = toolOk(id, tools.config());
        } else if (T_LOGS.equals(name)) {
            int limit = (int) clamp(Json.optLong(args, "limit", Contract.LOGS_LIMIT_DEFAULT),
                    1, Contract.LOGS_LIMIT_MAX);
            response = toolOk(id, tools.logs(limit, Math.max(0L, Json.optLong(args, "since", 0L))));
        } else if (T_STATS.equals(name)) {
            int days = (int) clamp(Json.optLong(args, "days", Contract.STATS_DAYS_DEFAULT),
                    1, Contract.STATS_DAYS_MAX);
            response = toolOk(id, tools.stats(days));
        } else if (T_PROMPT.equals(name)) {
            response = toolOk(id, tools.prompt());
        } else if (T_MEMORY.equals(name)) {
            response = memory(id, args);
        } else if (T_SWITCH_MODEL.equals(name)) {
            response = switchModel(id, args);
        } else {
            return error(id, -32602, "工具未实现 " + name);
        }
        if (response != null && stats != null) {
            stats.record(name, System.currentTimeMillis());
        }
        return response;
    }

    // ------------------------------------------------------------- 记忆

    private String memory(Object id, Map<?, ?> args) {
        String file = MemoryDoc.normalizeFile(Json.optString(args, "file", "MEMORY"));
        if (file == null) {
            return error(id, -32602, "file 只能是 MEMORY 或 OUTLINE");
        }
        String op = Json.optString(args, "op", "get").trim().toLowerCase(java.util.Locale.ROOT);
        String section = Json.optString(args, "section", "").trim();
        if (section.length() > Contract.MEMORY_SECTION_MAX) {
            return error(id, -32602, "小节名超过 " + Contract.MEMORY_SECTION_MAX + " 字");
        }

        if ("get".equals(op) || op.length() == 0) {
            int limit = (int) clamp(
                    Json.optLong(args, "limit", Contract.MEMORY_GET_LIMIT_DEFAULT),
                    1, Contract.MEMORY_GET_LIMIT_MAX);
            return toolOk(id, tools.memoryRead(file, section, limit));
        }

        boolean append = "append".equals(op);
        if (!append && !"replace".equals(op)) {
            return error(id, -32602, "op 只能是 get / append / replace");
        }
        if (section.length() == 0) {
            return error(id, -32602, "写记忆必须指定 section");
        }
        String text = Json.optString(args, "text", "");
        if (text.trim().length() == 0) {
            return error(id, -32602, "text 不能为空");
        }
        int bytes = text.getBytes(StandardCharsets.UTF_8).length;
        if (bytes > Contract.MEMORY_APPEND_MAX_BYTES) {
            return error(id, -32602, "单次写入 " + bytes + " 字节，超过上限 "
                    + Contract.MEMORY_APPEND_MAX_BYTES);
        }

        String action = append ? "memory.append" : "memory.replace";
        String payload = file + "|" + section + "|" + text;
        long now = System.currentTimeMillis();

        String given = Json.optString(args, "confirmToken", "");
        if (given.length() == 0) {
            WriteGate.Ticket t = gate.issue(action, payload, now);
            Map<String, Object> preview = Json.obj();
            preview.put("file", file);
            preview.put("section", section);
            preview.put("op", op);
            preview.put("bytes", bytes);
            preview.put("chars", text.length());
            return toolOk(id, confirmation(t, preview));
        }
        WriteGate.Ticket t = gate.redeem(given, action, payload, now);
        if (t == null) {
            return error(id, -32602,
                    "确认令牌无效、已过期或参数已改变；请重新调用获取新令牌");
        }
        Map<String, Object> data = append
                ? tools.memoryAppend(file, section, text)
                : tools.memoryReplace(file, section, text);
        boolean ok = !Boolean.FALSE.equals(data.get("ok"));
        gate.audit(action, ok ? "executed" : "failed",
                file + " / " + section + " / " + bytes + " 字节");
        return toolOk(id, data);
    }

    // ------------------------------------------------------------- 配置写

    /**
     * 热切换模型 / 标识 / 提示词。
     *
     * <p>参数结构与 relay 的请求体是同一套语义，走 {@link ConfigWrite} 校验——
     * 这样「工具放行但 relay 拒绝」的不一致不可能发生。</p>
     */
    private String switchModel(Object id, Map<?, ?> args) {
        Map<String, Object> req = Json.obj();
        List<Object> ops = Json.arr();

        if (args != null) {
            if (Json.has(args, "model")) {
                ops.add(op(ConfigWrite.K_MODEL, Json.optString(args, "model", "")));
            }
            if (Json.has(args, "marker")) {
                Map<String, Object> row = Json.obj();
                row.put("key", ConfigWrite.K_MARKER);
                row.put("value", Json.optBoolean(args, "marker", false));
                ops.add(row);
            }
            if (Json.has(args, "promptText")) {
                ops.add(op(ConfigWrite.K_PROMPT_TEXT, Json.optString(args, "promptText", "")));
            }
            if (Json.has(args, "promptMode")) {
                ops.add(op(ConfigWrite.K_PROMPT_MODE, Json.optString(args, "promptMode", "")));
            }
            // 0.3.1：从「只换模型」扩展成「写配置」。敏感项只有本机 full 档能写，
            // 见 ConfigWrite 里的 SENSITIVE 与 allowSensitive。
            if (Json.has(args, "endpoint")) {
                ops.add(op(ConfigWrite.K_BASE_URL, Json.optString(args, "endpoint", "")));
            }
            if (Json.has(args, "apiKey")) {
                ops.add(op(ConfigWrite.K_API_KEY, Json.optString(args, "apiKey", "")));
            }
            if (Json.has(args, "enabled")) {
                ops.add(boolOp(ConfigWrite.K_ENABLED, Json.optBoolean(args, "enabled", false)));
            }
            if (Json.has(args, "vision")) {
                ops.add(boolOp(ConfigWrite.K_VISION, Json.optBoolean(args, "vision", true)));
            }
            if (Json.has(args, "forceUnsupported")) {
                ops.add(boolOp(ConfigWrite.K_FORCE,
                        Json.optBoolean(args, "forceUnsupported", false)));
            }
        }
        if (ops.isEmpty()) {
            // 通道自身的开关/凭据：不是「忘了参数」，而是刻意拒绝——说清楚，别让人以为是拼错。
            if (Json.has(args, "bridge") || Json.has(args, "token")) {
                return error(id, -32602,
                        "能力桥开关与令牌存在 App 侧 prefs，桥里改不了"
                                + "（从通道里改通道本身，第一次关掉就再没人能打开）");
            }
            return error(id, -32602,
                    "至少提供一个字段：model / endpoint / apiKey / enabled / vision / "
                    + "forceUnsupported / marker / promptText / promptMode");
        }

        req.put("ops", ops);
        // full 档 = 本机可信调用方：允许写端点/密钥/开关/令牌
        ConfigWrite.Plan plan = ConfigWrite.parseObject(req, true);
        if (!plan.ok) {
            return error(id, -32602, plan.error);
        }

        String action = "config.write";
        String payload = fingerprint(plan.ops);
        long now = System.currentTimeMillis();

        String given = Json.optString(args, "confirmToken", "");
        if (given.length() == 0) {
            Map<String, Object> preview = Json.obj();
            List<Object> keys = Json.arr();
            for (ConfigWrite.Op op : plan.ops) {
                keys.add(op.key);
            }
            preview.put("keys", keys);
            preview.put("payload", payload);
            preview.put("note", "端点 / API Key / 开关只有本机完整档能改；"
                    + "能力桥开关与令牌存在 App 侧，桥里改不了");
            return toolOk(id, confirmation(gate.issue(action, payload, now), preview));
        }
        if (gate.redeem(given, action, payload, now) == null) {
            return error(id, -32602, "确认令牌无效、已过期或参数已改变；请重新调用获取新令牌");
        }

        Map<String, Object> data = tools.configWrite(plan.ops);
        boolean ok = !Boolean.FALSE.equals(data.get("ok"));
        gate.audit(action, ok ? "executed" : "failed", payload);
        return toolOk(id, data);
    }

    private static Map<String, Object> boolOp(String key, boolean value) {
        Map<String, Object> row = Json.obj();
        row.put("key", key);
        row.put("value", Boolean.valueOf(value));
        return row;
    }

    private static Map<String, Object> op(String key, String value) {
        Map<String, Object> row = Json.obj();
        row.put("key", key);
        row.put("value", value);
        return row;
    }

    /** 参数指纹：确认令牌绑定的一组键值，参数一变就作废。 */
    private static String fingerprint(List<ConfigWrite.Op> ops) {
        StringBuilder sb = new StringBuilder();
        for (ConfigWrite.Op op : ops) {
            if (sb.length() > 0) sb.append(';');
            sb.append(op.fingerprint());
        }
        return sb.toString();
    }

    private static Map<String, Object> confirmation(WriteGate.Ticket t, Map<String, Object> preview) {        Map<String, Object> m = Json.obj();
        m.put("needsConfirmation", Boolean.TRUE);
        m.put("confirmToken", t.token);
        m.put("expiresInMs", Contract.CONFIRM_TTL_MS);
        m.put("action", t.action);
        m.put("preview", preview);
        m.put("hint", "把 confirmToken 作为参数再调一次同一工具才会真正执行");
        return m;
    }

    // ------------------------------------------------------------- 工具表

    private static Spec find(String name) {
        for (Spec s : SPECS) {
            if (s.name.equals(name)) return s;
        }
        return null;
    }

    private static List<Spec> buildSpecs() {
        List<Spec> list = new ArrayList<Spec>();
        list.add(new Spec(T_STATUS,
                "探活：返回模块内核版本、hook 是否生效、配置是否可写、能力桥端口、鉴权与已适配版本。"
                        + "排查「模块到底装上了没」时第一个调它。",
                true, emptySchema()));
        list.add(new Spec(T_CONFIG,
                "读取当前生效配置：端点（只给 host）、API Key 是否已设置及长度、模型名、请求头标识、"
                        + "提示词模式与长度。密钥永不返回明文。",
                true, emptySchema()));
        list.add(new Spec(T_LOGS,
                "读取模块运行日志（进程内环形缓冲，最多 300 条）。since 传上次的最大 seq 可增量拉取。",
                true, logsSchema()));
        list.add(new Spec(T_STATS,
                "能力桥自身调用统计：按天聚合、按工具分桶。这是「工具被调用次数」，不是模型请求次数。",
                true, statsSchema()));
        list.add(new Spec(T_PROMPT,
                "系统提示词现状：模式（append/replace）、正文、长度、占位符、已挂上的注入出口数、"
                        + "实际注入命中次数与最近一次时间。修改提示词只能在手机 App 里做。",
                true, emptySchema()));
        list.add(new Spec(T_MEMORY,
                "读写小爱的记忆文档（MEMORY.md 全文 / outline.md 摘要）。按 ## 小节操作："
                        + "op=get 读、op=append 追加（同文字不重复写）、op=replace 整段替换。"
                        + "写操作需要两步：先不带 confirmToken 调用拿令牌，再带令牌执行。",
                false, memorySchema()));
        list.add(new Spec(T_SWITCH_MODEL,
                "写配置：模型 / 端点 / API Key / 开关 / 标识 / 视觉 / 提示词，只改传了的字段。"
                        + "写完立即生效（getter 每次读当前配置，不用重启小爱）。"
                        + "端点、密钥与开关只有本机完整档（?profile=full）能写；"
                        + "能力桥开关与令牌存在 App 侧，本接口不接受。"
                        + "写操作需要两步：先不带 confirmToken 调用拿令牌，再带令牌执行。",
                false, switchSchema()));
        return list;
    }

    private String toolOk(Object id, Map<String, Object> data) {
        Map<String, Object> r = Json.obj();
        List<Object> content = Json.arr();
        Map<String, Object> text = Json.obj();
        text.put("type", "text");
        text.put("text", Json.write(data == null ? Json.obj() : data));
        content.add(text);
        r.put("content", content);
        r.put("isError", Boolean.FALSE);
        return result(id, r);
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

    // ------------------------------------------------------------- schema

    private static Map<String, Object> emptySchema() {
        Map<String, Object> s = Json.obj();
        s.put("type", "object");
        s.put("properties", Json.obj());
        return s;
    }

    private static Map<String, Object> logsSchema() {
        Map<String, Object> s = emptySchema();
        Map<String, Object> props = Json.obj();
        props.put("limit", intProp(1, Contract.LOGS_LIMIT_MAX,
                "条数上限，默认 " + Contract.LOGS_LIMIT_DEFAULT));
        props.put("since", intProp(0, Long.MAX_VALUE, "只返回 seq 比它大的日志，0 表示不限"));
        s.put("properties", props);
        return s;
    }

    private static Map<String, Object> statsSchema() {
        Map<String, Object> s = emptySchema();
        Map<String, Object> props = Json.obj();
        props.put("days", intProp(1, Contract.STATS_DAYS_MAX,
                "统计天数，默认 " + Contract.STATS_DAYS_DEFAULT));
        s.put("properties", props);
        return s;
    }

    private static Map<String, Object> memorySchema() {
        Map<String, Object> s = emptySchema();
        Map<String, Object> props = Json.obj();
        props.put("file", enumProp("MEMORY=完整记忆（MEMORY.md），OUTLINE=注入用摘要（outline.md）",
                "MEMORY", "OUTLINE"));
        props.put("op", enumProp("get=读（默认），append=追加，replace=整段替换",
                "get", "append", "replace"));
        props.put("section", strProp("小节名，例如「基本信息」；op=get 时不填则返回小节列表"));
        props.put("text", strProp("要写入的内容（append/replace 必填，上限 "
                + Contract.MEMORY_APPEND_MAX_BYTES + " 字节）"));
        props.put("limit", intProp(1, Contract.MEMORY_GET_LIMIT_MAX,
                "op=get 时每个小节最多返回多少条，默认 " + Contract.MEMORY_GET_LIMIT_DEFAULT));
        props.put("confirmToken", strProp("写操作的确认令牌（第一次调用返回，第二次带回）"));
        s.put("properties", props);
        s.put("required", Json.arr());
        return s;
    }

    private static Map<String, Object> switchSchema() {
        Map<String, Object> s = emptySchema();
        Map<String, Object> props = Json.obj();
        props.put("model", strProp("新模型名（上限 " + Contract.MODEL_MAX + " 字）"));
        props.put("marker", boolProp("是否在请求头标记第三方模型"));
        props.put("promptText", strProp("新的系统提示词（上限 "
                + Contract.PROMPT_TEXT_MAX + " 字，空串表示清空）"));
        props.put("promptMode", enumProp("append=追加到原生提示词末尾，replace=整段覆盖",
                "append", "replace"));
        props.put("endpoint", strProp("新的 OpenAI 兼容端点（https，只允许本机完整档写）"));
        props.put("apiKey", strProp("新的 API Key（只允许本机完整档写）"));
        props.put("enabled", boolProp("重定向总开关（只允许本机完整档写）"));
        props.put("vision", boolProp("是否让第三方模型拿到图片"));
        props.put("forceUnsupported", boolProp("未适配的小爱版本是否仍尝试安装 hook"));
        props.put("confirmToken", strProp("写操作的确认令牌（第一次调用返回，第二次带回）"));
        s.put("properties", props);
        return s;
    }

    private static Map<String, Object> boolProp(String desc) {
        Map<String, Object> p = Json.obj();
        p.put("type", "boolean");
        p.put("description", desc);
        return p;
    }

    private static Map<String, Object> intProp(long min, long max, String desc) {
        Map<String, Object> p = Json.obj();
        p.put("type", "integer");
        p.put("minimum", min);
        p.put("maximum", max);
        p.put("description", desc);
        return p;
    }

    private static Map<String, Object> strProp(String desc) {
        Map<String, Object> p = Json.obj();
        p.put("type", "string");
        p.put("description", desc);
        return p;
    }

    private static Map<String, Object> enumProp(String desc, String... values) {        Map<String, Object> p = strProp(desc);
        List<Object> list = Json.arr();
        if (values != null) {
            for (String v : values) list.add(v);
        }
        p.put("enum", list);
        return p;
    }

    private static long clamp(long v, long min, long max) {
        return v < min ? min : (v > max ? max : v);
    }

    // ------------------------------------------------------------- 说明文案

    static final String INSTRUCTIONS_READONLY =
            "这是本机小米超级小爱（XiaoAI）的模块诊断接口，只读档。"
            + "xiaoai_status 看模块是否生效与配置可否写入；xiaoai_config 看当前配置（密钥已脱敏）；"
            + "xiaoai_logs 看运行日志；xiaoai_stats 看本桥调用次数；"
            + "xiaoai_prompt 看系统提示词与注入命中情况。"
            + "本档位不含任何写操作。";

    static final String INSTRUCTIONS_FULL =
            "这是本机小米超级小爱（XiaoAI）的模块接口，完整档（含写操作）。"
            + "只读工具：xiaoai_status / xiaoai_config / xiaoai_logs / xiaoai_stats / xiaoai_prompt。"
            + "记忆工具：xiaoai_memory 按小节读写 MEMORY.md 与 outline.md。"
            + "配置工具：xiaoai_switch_model 写模型/端点/密钥/开关/标识/视觉/提示词，写完立即生效。"
            + "所有写操作都必须先拿确认令牌（两步调用）。"
            + "能力桥开关与令牌存在 App 侧，本接口不接受（通道不能改自己的开关）。";
}

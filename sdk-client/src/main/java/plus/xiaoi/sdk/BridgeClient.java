/* SPDX-License-Identifier: Apache-2.0 */
package plus.xiaoi.sdk;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * MCP 客户端：在 {@link McpClient} 之上补上宿主专属的只读端点。
 *
 * <p>分工：</p>
 * <ul>
 *   <li>{@link McpClient} —— 通用 MCP（JSON-RPC 2.0），任何端点都能用</li>
 *   <li>{@code BridgeClient} —— 加上本项目的 {@code GET /health|/logs|/stats}，
 *       以及「工具名列表」「设备动作是否可用」这类便捷判断</li>
 * </ul>
 *
 * <p>为什么不把这些塞进 {@code McpClient}：{@code /health} 返回的是纯文本
 * {@code k=v} 串，不是 MCP 协议的一部分。混进去会让通用客户端变成宿主专用。</p>
 *
 * <p><b>不抛异常</b>：与 {@link McpClient} 一致，失败用返回值表达
 * （{@code null} 或 {@link Health#reachable} 为 false）。</p>
 */
public final class BridgeClient {

    private final HttpTransport http;
    private final McpClient mcp;

    public BridgeClient(HttpTransport http) {
        if (http == null) throw new IllegalArgumentException("http 不能为空");
        this.http = http;
        this.mcp = new McpClient(http);
    }

    /** 便捷构造：{@code http://host:port}。 */
    public static BridgeClient of(String host, int port, String token) {
        return new BridgeClient(new HttpTransport("http://" + host + ":" + port, token));
    }

    /** 便捷构造：本机默认端口（{@code Contract.BRIDGE_PORT}）。 */
    public static BridgeClient loopback(String token) {
        return of("127.0.0.1", plus.xiaoi.module.core.Contract.BRIDGE_PORT, token);
    }

    /** 底层通用 MCP 客户端，需要直接用 JSON-RPC 时取它。 */
    public McpClient mcp() {
        return mcp;
    }

    // ------------------------------------------------------------- 探活

    /**
     * {@code GET /health}。
     *
     * <p>服务端返回纯文本键值串：
     * {@code ok facade=true port=8771 auth=token tools=24 agent=ipc version=0.2.0}。
     * 401 表示 token 不对；连接失败（{@code code=0}）表示没起来或端口不对。</p>
     */
    public Health health() {
        return Health.from(http.get("/health"));
    }

    // ------------------------------------------------------------- 只读端点

    /**
     * {@code GET /logs?limit=N&since=S}。
     *
     * @param limit 条数；上限见 {@code Contract.LOGS_LIMIT_MAX}
     * @param since 只返回 seq 大于该值的日志；0 表示不限
     * @return 响应体；失败（含 401）返回 {@code null}
     */
    public String logs(int limit, long since) {
        StringBuilder p = new StringBuilder("/logs?limit=").append(limit);
        if (since > 0) p.append("&since=").append(since);
        HttpTransport.Response r = http.get(p.toString());
        return r.ok() ? r.body : null;
    }

    /**
     * {@code GET /logs?source=file&limit=N}：读落盘历史（含轮转），
     * 用于补内存环形缓冲之外的部分。失败返回 {@code null}。
     */
    public String logFile(int limit) {
        HttpTransport.Response r = http.get("/logs?source=file&limit=" + limit);
        return r.ok() ? r.body : null;
    }

    /**
     * {@code GET /stats?days=N}：按天的调用量统计。
     *
     * @param days 天数；上限见 {@code Contract.STATS_DAYS_MAX}
     * @return 响应体；失败返回 {@code null}
     */
    public String stats(int days) {
        HttpTransport.Response r = http.get("/stats?days=" + days);
        return r.ok() ? r.body : null;
    }

    // ------------------------------------------------------------- 便捷判断

    /** 工具名列表；连不上或没有工具时返回空列表。 */
    public List<String> toolNames() {
        List<String> out = new ArrayList<String>();
        McpClient.Result r = mcp.toolsList();
        if (!r.ok || r.result == null) return out;
        Object tools = r.result.get("tools");
        if (!(tools instanceof List)) return out;
        for (Object t : (List<?>) tools) {
            if (t instanceof Map) {
                Object n = ((Map<?, ?>) t).get("name");
                if (n != null) out.add(String.valueOf(n));
            }
        }
        return out;
    }

    /**
     * 设备动作是否可用。
     *
     * <p>服务端在 {@code /health} 用 {@code agent=ipc|down} 表示 App 进程
     * （动作面）是否在线：{@code down} 时调用设备动作会返回 {@code AGENT_UNAVAILABLE}。</p>
     */
    public boolean deviceActionsAvailable() {
        return "ipc".equals(health().agent);
    }

    // ------------------------------------------------------------- 值类型

    /** {@code /health} 的解析结果。 */
    public static final class Health {
        /** false = 没连上（{@code code=0}）或非 2xx；其余字段无意义。 */
        public final boolean reachable;
        /** HTTP 状态码；0 = 连接失败。 */
        public final int code;
        /** 失败原因（连接异常类名或响应体）；成功时为空串。 */
        public final String error;

        public final boolean facade;
        public final boolean cli;
        public final int port;
        public final String auth;
        public final int tools;
        /** {@code ipc} = 设备动作可用；{@code down} = App 进程没起。 */
        public final String agent;
        /** 核心 hook 是否真的装上了：{@code on} / {@code off}。 */
        public final String hooks;
        /** 配置能不能写：{@code rw} / {@code ro}（hook 侧通常是 ro）。 */
        public final String prefs;
        /** 本次请求的工具档位：{@code readonly} / {@code full}。 */
        public final String profile;
        public final String version;
        /** 原始响应体，便于排查。 */
        public final String raw;

        private Health(boolean reachable, int code, String error, boolean facade, boolean cli,
                       int port, String auth, int tools, String agent, String hooks,
                       String prefs, String profile, String version, String raw) {
            this.reachable = reachable;
            this.code = code;
            this.error = error == null ? "" : error;
            this.facade = facade;
            this.cli = cli;
            this.port = port;
            this.auth = auth == null ? "" : auth;
            this.tools = tools;
            this.agent = agent == null ? "" : agent;
            this.hooks = hooks == null ? "" : hooks;
            this.prefs = prefs == null ? "" : prefs;
            this.profile = profile == null ? "" : profile;
            this.version = version == null ? "" : version;
            this.raw = raw == null ? "" : raw;
        }

        static Health unreachable(int code, String error) {
            return new Health(false, code, error, false, false, 0, "", 0,
                    "", "", "", "", "", "");
        }

        static Health from(HttpTransport.Response r) {
            if (r == null) return unreachable(0, "no response");
            if (r.unreachable()) return unreachable(0, r.body);
            if (!r.ok()) return unreachable(r.code, r.body);

            Map<String, String> kv = parseKeyValue(r.body);
            return new Health(true, r.code, "", bool(kv.get("facade")), bool(kv.get("cli")),
                    intOf(kv.get("port")), kv.get("auth"), intOf(kv.get("tools")),
                    kv.get("agent"), kv.get("hooks"), kv.get("prefs"), kv.get("profile"),
                    kv.get("version"), r.body);
        }

        /** 设备动作是否可用（App 进程在线）。 */
        public boolean deviceActionsAvailable() {
            return "ipc".equals(agent);
        }

        /**
         * 解析 {@code k=v k=v} 形式的健康串。
         *
         * <p>按空格切分后取第一个 {@code =}；没有等号的裸标记（如 {@code ok}）
         * 记为 {@code "true"}。当前服务端所有字段都是无空格短值，够用。</p>
         */
        public static Map<String, String> parseKeyValue(String body) {
            Map<String, String> out = new LinkedHashMap<String, String>();
            if (body == null) return out;
            for (String part : body.trim().split("\\s+")) {
                if (part.length() == 0) continue;
                int i = part.indexOf('=');
                if (i <= 0) {
                    out.put(part, "true");
                    continue;
                }
                out.put(part.substring(0, i), part.substring(i + 1));
            }
            return out;
        }

        private static boolean bool(String v) {
            return "true".equalsIgnoreCase(v);
        }

        private static int intOf(String v) {
            try {
                return v == null ? 0 : Integer.parseInt(v.trim());
            } catch (Throwable t) {
                return 0;
            }
        }

        @Override
        public String toString() {
            if (!reachable) return "unreachable(code=" + code + ", " + error + ")";
            return "ok port=" + port + " tools=" + tools + " agent=" + agent
                    + " version=" + version;
        }
    }
}

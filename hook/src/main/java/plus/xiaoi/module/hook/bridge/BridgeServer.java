/* SPDX-License-Identifier: GPL-3.0 */
package plus.xiaoi.module.hook.bridge;

import java.io.IOException;
import java.net.Socket;
import java.util.Map;

import plus.xiaoi.module.core.Contract;

/**
 * 能力桥的 HTTP 路由层（8771）。
 *
 * <p>生命周期（监听、接受、超时、线程池）在 {@link HttpServer}；这里只做三件事：
 * 验令牌、按路径路由、把请求交给 {@link McpBridge}。</p>
 *
 * <p>档位由 URL 的 {@code ?profile=} 决定——默认只读，写类/记忆类必须显式
 * {@code ?profile=full}。小爱注册时用的是显式只读档。</p>
 */
public final class BridgeServer extends HttpServer {

    /** 对外日志出口（Android 侧接到 XposedModule.log）。 */
    public interface Sink {
        void log(String msg);
    }

    private final McpBridge bridge;
    private final LogRing log;
    private final Sink sink;

    public BridgeServer(McpBridge bridge, LogRing log, Sink sink, int preferredPort) {
        super("能力桥", preferredPort);
        if (bridge == null) throw new IllegalArgumentException("bridge 不能为空");
        this.bridge = bridge;
        this.log = log;
        this.sink = sink;
    }

    @Override
    public synchronized int start() {
        int p = super.start();
        if (p > 0) {
            note("工具：只读档 " + bridge.toolCount(ToolProfile.READONLY_PROFILE)
                    + " 个，完整档 " + bridge.toolCount(ToolProfile.FULL_PROFILE) + " 个");
        }
        return p;
    }

    @Override
    protected void handle(Socket socket, HttpIo.Request req) throws IOException {
        if (!bridge.authorized(req.header("authorization"))) {
            HttpIo.respond(socket, 401, "text/plain; charset=utf-8", "unauthorized");
            return;
        }
        String path = req.path();
        Map<String, String> query = req.query();
        ToolProfile profile = ToolProfile.parse(query.get("profile"));

        if ("/health".equals(path)) {
            HttpIo.respond(socket, 200, "text/plain; charset=utf-8",
                    bridge.healthString(port(), profile));
            return;
        }
        if ("/logs".equals(path)) {
            int limit = (int) clamp(intOf(query.get("limit"), Contract.LOGS_LIMIT_DEFAULT),
                    1, Contract.LOGS_LIMIT_MAX);
            long since = Math.max(0L, longOf(query.get("since"), 0L));
            HttpIo.respond(socket, 200, "application/json; charset=utf-8",
                    bridge.logsJson(limit, since));
            return;
        }
        if ("/stats".equals(path)) {
            int days = (int) clamp(intOf(query.get("days"), Contract.STATS_DAYS_DEFAULT),
                    1, Contract.STATS_DAYS_MAX);
            HttpIo.respond(socket, 200, "application/json; charset=utf-8",
                    bridge.statsJson(days));
            return;
        }
        if ("/mcp".equals(path)) {
            if (!"POST".equals(req.method)) {
                HttpIo.respond(socket, 405, "text/plain; charset=utf-8", "method not allowed");
                return;
            }
            String body = bridge.handle(req.body, profile);
            if (body == null) {
                HttpIo.respond(socket, 202, "text/plain; charset=utf-8", "");
            } else {
                HttpIo.respond(socket, 200, "application/json; charset=utf-8", body);
            }
            return;
        }
        HttpIo.respond(socket, 404, "text/plain; charset=utf-8", "not found");
    }

    /**
     * 日志只交给 sink：Bridge 的 sink 同时写环形缓冲与 logcat。
     * 这里再写一次缓冲会让每条日志在 {@code xiaoai_logs} 里出现两遍（实测踩过）。
     */
    @Override
    protected void log(String msg) {
        note(msg);
    }

    private void note(String msg) {
        if (sink != null) {
            try {
                sink.log(msg);
                return;
            } catch (Throwable ignored) {
            }
        }
        if (log != null) {
            log.record("I", msg, System.currentTimeMillis());
        }
    }

    private static long intOf(String v, long def) {
        try {
            return v == null ? def : Long.parseLong(v.trim());
        } catch (Throwable t) {
            return def;
        }
    }

    private static long longOf(String v, long def) {
        return intOf(v, def);
    }

    private static long clamp(long v, long min, long max) {
        return v < min ? min : (v > max ? max : v);
    }
}

/* SPDX-License-Identifier: GPL-3.0 */
package plus.xiaoi.module.hook.bridge;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import plus.xiaoi.module.core.Contract;

/**
 * 能力桥的 HTTP 传输层：监听、解析、鉴权、回包（纯 JVM）。
 *
 * <p><b>只绑回环地址</b>（{@code 127.0.0.1}）：小爱就在同一台设备上，
 * 局域网没有任何访问需求。要跨设备用，走 {@code adb forward} 隧道即可——
 * 这比开 {@code 0.0.0.0} 安全得多，也不需要额外的「只允许局域网」开关。</p>
 *
 * <p>协议面刻意做到最小：HTTP/1.1、{@code Connection: close}、只认
 * {@code Content-Length}，不支持 chunked、keep-alive、TLS。够 MCP 客户端用，
 * 也就不用背一整个 HTTP 服务器的复杂度。</p>
 *
 * <p>所有异常都不得抛出去：能力桥是诊断工具，它自己崩掉会让「排查为什么
 * 不生效」变成「为什么连不上」。</p>
 */
public final class BridgeServer {

    /** 对外日志出口（Android 侧接到 XposedModule.log）。 */
    public interface Sink {
        void log(String msg);
    }

    /** 端口被占用时顺延的次数。 */
    private static final int PORT_TRIES = 10;
    /** 单个连接的读超时：客户端不把请求发完就不要一直占着线程。 */
    private static final int SOCKET_TIMEOUT_MS = 8000;
    private static final int POOL_SIZE = 4;

    private final McpBridge bridge;
    private final LogRing log;
    private final Sink sink;
    private final int preferredPort;

    private ServerSocket server;
    private ExecutorService pool;
    private volatile boolean running;
    private volatile int port;

    public BridgeServer(McpBridge bridge, LogRing log, Sink sink, int preferredPort) {
        if (bridge == null) throw new IllegalArgumentException("bridge 不能为空");
        this.bridge = bridge;
        this.log = log;
        this.sink = sink;
        this.preferredPort = preferredPort > 0 ? preferredPort : Contract.BRIDGE_PORT;
    }

    /**
     * 启动监听。
     *
     * @return 实际端口；{@code -1} 表示没起来（端口全被占）
     */
    public synchronized int start() {
        if (running) return port;
        for (int i = 0; i < PORT_TRIES; i++) {
            int candidate = preferredPort + i;
            ServerSocket s = null;
            try {
                s = new ServerSocket();
                s.setReuseAddress(true);
                // 明确绑 IPv4 回环：小爱的个人 MCP 服务写的是 127.0.0.1，
                // InetAddress.getLoopbackAddress() 在 Android 上返回 ::1，
                // 那样 IPv4 客户端会连不上（实测报 Failed to connect to /127.0.0.1:8771）。
                s.bind(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), candidate), 16);
                server = s;
                port = candidate;
                break;
            } catch (Throwable t) {
                closeQuietly(s);
            }
        }
        if (server == null) {
            note("能力桥没有可用端口（" + preferredPort + "–"
                    + (preferredPort + PORT_TRIES - 1) + " 都被占用）");
            return -1;
        }

        pool = Executors.newFixedThreadPool(POOL_SIZE, r -> {
            Thread t = new Thread(r, "xiaoi-bridge-io");
            t.setDaemon(true);
            return t;
        });
        running = true;
        Thread accept = new Thread(this::acceptLoop, "xiaoi-bridge-accept");
        accept.setDaemon(true);
        accept.start();
        note("能力桥已监听 127.0.0.1:" + port + "（只读档 "
                + bridge.toolCount(ToolProfile.READONLY_PROFILE) + " 个工具，完整档 "
                + bridge.toolCount(ToolProfile.FULL_PROFILE) + " 个）");
        return port;
    }

    /** 停止监听并释放端口。可重复调用。 */
    public synchronized void stop() {
        running = false;
        closeQuietly(server);
        server = null;
        if (pool != null) {
            pool.shutdownNow();
            pool = null;
        }
        port = 0;
    }

    public boolean running() {
        return running;
    }

    public int port() {
        return port;
    }

    // ------------------------------------------------------------- 接受连接

    private void acceptLoop() {
        while (running) {
            Socket socket = null;
            try {
                socket = server.accept();
                final Socket client = socket;
                ExecutorService p = pool;
                if (p == null) {
                    closeQuietly(client);
                    return;
                }
                p.execute(() -> handleQuietly(client));
            } catch (Throwable t) {
                closeQuietly(socket);
                if (!running) return;
                // 单次 accept 失败不影响后续；只记一次类名，避免刷屏
                noteOnce("accept", "accept 失败（已忽略）：" + t.getClass().getSimpleName());
            }
        }
    }

    private void handleQuietly(Socket socket) {
        try {
            socket.setSoTimeout(SOCKET_TIMEOUT_MS);
            handle(socket);
        } catch (Throwable t) {
            // 客户端提前断开、超时都会到这里；不记日志，否则正常断连也会刷屏
        } finally {
            closeQuietly(socket);
        }
    }

    private void handle(Socket socket) throws IOException {
        InputStream in = new BufferedInputStream(socket.getInputStream());
        Request req = readRequest(in);
        if (req == null) {
            respond(socket, 400, "text/plain; charset=utf-8", "bad request");
            return;
        }
        if (!bridge.authorized(req.header("authorization"))) {
            respond(socket, 401, "text/plain; charset=utf-8", "unauthorized");
            return;
        }

        String target = req.target;
        int q = target.indexOf('?');
        String path = q < 0 ? target : target.substring(0, q);
        Map<String, String> query = q < 0 ? new LinkedHashMap<String, String>()
                : parseQuery(target.substring(q + 1));
        // 档位由 URL 决定：默认只读，写类/记忆类必须显式 ?profile=full
        ToolProfile profile = ToolProfile.parse(query.get("profile"));

        if ("/health".equals(path)) {
            respond(socket, 200, "text/plain; charset=utf-8",
                    bridge.healthString(port, profile));
            return;
        }
        if ("/logs".equals(path)) {
            int limit = (int) clamp(intOf(query.get("limit"), Contract.LOGS_LIMIT_DEFAULT),
                    1, Contract.LOGS_LIMIT_MAX);
            long since = Math.max(0L, longOf(query.get("since"), 0L));
            respond(socket, 200, "application/json; charset=utf-8",
                    bridge.logsJson(limit, since));
            return;
        }
        if ("/stats".equals(path)) {
            int days = (int) clamp(intOf(query.get("days"), Contract.STATS_DAYS_DEFAULT),
                    1, Contract.STATS_DAYS_MAX);
            respond(socket, 200, "application/json; charset=utf-8", bridge.statsJson(days));
            return;
        }
        if ("/mcp".equals(path)) {
            if (!"POST".equals(req.method)) {
                respond(socket, 405, "text/plain; charset=utf-8", "method not allowed");
                return;
            }
            String body = bridge.handle(req.body, profile);
            if (body == null) {
                respond(socket, 202, "text/plain; charset=utf-8", "");
            } else {
                respond(socket, 200, "application/json; charset=utf-8", body);
            }
            return;
        }
        respond(socket, 404, "text/plain; charset=utf-8", "not found");
    }

    // ------------------------------------------------------------- HTTP 解析

    /** 一条请求（只保留路由需要的部分）。 */
    private static final class Request {
        final String method;
        final String target;
        final Map<String, String> headers;
        final String body;

        Request(String method, String target, Map<String, String> headers, String body) {
            this.method = method;
            this.target = target;
            this.headers = headers;
            this.body = body;
        }

        String header(String name) {
            return headers.get(name);
        }
    }

    /** 读一个完整请求；任何不合法都返回 null（由调用方回 400）。 */
    private static Request readRequest(InputStream in) {
        int headerLimit = Contract.MAX_HEADER_LINE * Contract.MAX_HEADER_LINES;
        ByteArrayOutputStream head = new ByteArrayOutputStream(1024);
        int matched = 0;
        try {
            while (head.size() < headerLimit) {
                int b = in.read();
                if (b < 0) return null;
                head.write(b);
                // 依次匹配 \r\n\r\n 或 \n\n
                if (b == '\n') {
                    matched++;
                    if (matched == 2) break;
                } else if (b != '\r') {
                    matched = 0;
                }
            }
        } catch (Throwable t) {
            return null;
        }
        if (head.size() >= headerLimit) return null;

        String[] lines = new String(head.toByteArray(), StandardCharsets.ISO_8859_1)
                .split("\r?\n");
        if (lines.length == 0) return null;
        String[] first = lines[0].trim().split(" +");
        if (first.length < 3) return null;

        Map<String, String> headers = new LinkedHashMap<String, String>();
        for (int i = 1; i < lines.length; i++) {
            String line = lines[i];
            if (line.length() == 0) continue;
            int colon = line.indexOf(':');
            if (colon <= 0) continue;
            headers.put(line.substring(0, colon).trim().toLowerCase(java.util.Locale.ROOT),
                    line.substring(colon + 1).trim());
        }

        int length = 0;
        String cl = headers.get("content-length");
        if (cl != null) {
            try {
                length = Integer.parseInt(cl.trim());
            } catch (Throwable t) {
                return null;
            }
        }
        if (length < 0 || length > Contract.MAX_BODY_BYTES) return null;

        String body = "";
        if (length > 0) {
            byte[] buf = new byte[length];
            int read = 0;
            try {
                while (read < length) {
                    int n = in.read(buf, read, length - read);
                    if (n < 0) return null;
                    read += n;
                }
            } catch (Throwable t) {
                return null;
            }
            body = new String(buf, StandardCharsets.UTF_8);
        }
        return new Request(first[0].toUpperCase(java.util.Locale.ROOT), first[1], headers, body);
    }

    private static Map<String, String> parseQuery(String raw) {
        Map<String, String> out = new LinkedHashMap<String, String>();
        for (String part : raw.split("&")) {
            if (part.length() == 0) continue;
            int eq = part.indexOf('=');
            if (eq <= 0) {
                out.put(part, "");
            } else {
                out.put(part.substring(0, eq), part.substring(eq + 1));
            }
        }
        return out;
    }

    // ------------------------------------------------------------- 回包

    private static void respond(Socket socket, int code, String contentType, String body)
            throws IOException {
        byte[] bytes = body == null ? new byte[0] : body.getBytes(StandardCharsets.UTF_8);
        String head = "HTTP/1.1 " + code + " " + reason(code) + "\r\n"
                + "Content-Type: " + contentType + "\r\n"
                + "Content-Length: " + bytes.length + "\r\n"
                + "Cache-Control: no-store\r\n"
                + "Connection: close\r\n\r\n";
        OutputStream out = socket.getOutputStream();
        out.write(head.getBytes(StandardCharsets.ISO_8859_1));
        out.write(bytes);
        out.flush();
    }

    private static String reason(int code) {
        switch (code) {
            case 200: return "OK";
            case 202: return "Accepted";
            case 400: return "Bad Request";
            case 401: return "Unauthorized";
            case 404: return "Not Found";
            case 405: return "Method Not Allowed";
            case 413: return "Payload Too Large";
            default: return "Error";
        }
    }

    // ------------------------------------------------------------- 小工具

    private void note(String msg) {
        // 只交给 sink：Bridge 的 sink 同时写环形缓冲与 logcat。
        // 这里再写一次缓冲会让每条日志在 xiaoai_logs 里出现两遍（实测踩过）。
        if (sink != null) {
            try {
                sink.log(msg);
            } catch (Throwable ignored) {
            }
        } else if (log != null) {
            log.record("I", msg, System.currentTimeMillis());
        }
    }

    private void noteOnce(String key, String msg) {
        if (sSeen.add(key)) note(msg);
    }

    /** 只在进程内记一次的前缀集合。 */
    private static final java.util.Set<String> sSeen =
            java.util.concurrent.ConcurrentHashMap.newKeySet();

    private static void closeQuietly(java.io.Closeable c) {
        if (c == null) return;
        try {
            c.close();
        } catch (Throwable ignored) {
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

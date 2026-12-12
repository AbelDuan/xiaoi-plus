/* SPDX-License-Identifier: Apache-2.0 */
package plus.xiaoi.example;

import java.util.Map;

import plus.xiaoi.module.Json;
import plus.xiaoi.sdk.server.BridgeServer;
import plus.xiaoi.sdk.server.Host;
import plus.xiaoi.sdk.server.McpBridge;
import plus.xiaoi.sdk.server.McpTool;
import plus.xiaoi.sdk.server.StatsCounter;
import plus.xiaoi.sdk.server.ToolRegistry;

/**
 * 一个可运行的最小示例：用 SDK 起一个 MCP 服务端，挂两个自己的工具。
 *
 * <p>它模拟「第三方 Xposed 模块」最常做的事：</p>
 * <ol>
 *   <li>定义工具（{@link McpTool}）——名字、说明、参数 schema、执行；</li>
 *   <li>登记进 {@link ToolRegistry}；</li>
 *   <li>实现 {@link Host}（服务端级信息：探活、说明、/logs、/stats）；</li>
 *   <li>用 {@link McpBridge} + {@link BridgeServer} 起端口。</li>
 * </ol>
 *
 * <p>跑法（纯 JVM，不需要 Android/模拟器）：</p>
 * <pre>
 * java -cp build/classes plus.xiaoi.example.DemoServer
 * </pre>
 *
 * <p>真正的 Xposed 模块还要多做两件事：把 {@code libxiaoi_jni.so} 的 AAR
 * （{@code sdk-native}）带上、以及在自己的 {@code onPackageReady} 里用
 * {@code sdk-xiaoi} 的 {@code Negotiation} 决定本进程装不装 hook。见
 * {@code docs/sdk-integration.md}。</p>
 */
public final class DemoServer {

    /** 端口用 0：让系统分配，示例不会跟真实服务抢 8771。 */
    private static final int PORT = 0;
    private static final String TOKEN = "demo-token";

    public static void main(String[] args) throws Exception {
        ToolRegistry registry = ToolRegistry.of(new PingTool(), new EchoTool());
        DemoHost host = new DemoHost("0.1.0");
        McpBridge bridge = new McpBridge(registry, host, new StatsCounter(), TOKEN);

        BridgeServer server = new BridgeServer(bridge, null, msg -> { }, PORT);
        int port = server.start();
        if (port <= 0) {
            System.out.println("FAIL 服务端没起来");
            return;
        }
        try {
            String base = "http://127.0.0.1:" + port;
            String init = Http.post(base + "/mcp", TOKEN,
                    "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\"}");
            String list = Http.post(base + "/mcp", TOKEN,
                    "{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"tools/list\"}");
            String listFull = Http.post(base + "/mcp?profile=full", TOKEN,
                    "{\"jsonrpc\":\"2.0\",\"id\":5,\"method\":\"tools/list\"}");
            String call = Http.post(base + "/mcp", TOKEN,
                    "{\"jsonrpc\":\"2.0\",\"id\":3,\"method\":\"tools/call\",\"params\":"
                            + "{\"name\":\"demo_ping\",\"arguments\":{}}}");
            String denied = Http.post(base + "/mcp", "wrong",
                    "{\"jsonrpc\":\"2.0\",\"id\":4,\"method\":\"ping\"}");

            System.out.println("initialize: " + init);
            System.out.println("tools/list（只读档）: " + list);
            System.out.println("tools/list（完整档）: " + listFull);
            System.out.println("tools/call: " + call);
            System.out.println("bad token: " + denied);

            boolean ok = init.contains("demo-server")
                    && list.contains("demo_ping")
                    // 只读档不该看到写类工具：这正是 profile 的意义
                    && !list.contains("demo_echo")
                    && listFull.contains("demo_ping") && listFull.contains("demo_echo")
                    && call.contains("pong")
                    && denied.startsWith("401");
            System.out.println(ok ? "OK" : "FAIL 结果不符合预期");
        } finally {
            server.stop();
        }
    }

    // ------------------------------------------------------------- 两个工具

    /** 只读工具：探活。 */
    static final class PingTool implements McpTool {
        @Override
        public String name() {
            return "demo_ping";
        }

        @Override
        public String description() {
            return "示例工具：返回 pong 与服务端版本，用来验证链路是否通。";
        }

        @Override
        public boolean readonly() {
            return true;
        }

        @Override
        public Map<String, Object> inputSchema() {
            Map<String, Object> s = Json.obj();
            s.put("type", "object");
            s.put("properties", Json.obj());
            return s;
        }

        @Override
        public Map<String, Object> call(Context ctx, Map<String, Object> args) {
            Map<String, Object> m = Json.obj();
            m.put("pong", Boolean.TRUE);
            m.put("version", ctx.version);
            return m;
        }
    }

    /** 完整档工具：回显（写类工具与只读工具的差别只在 readonly=false）。 */
    static final class EchoTool implements McpTool {
        @Override
        public String name() {
            return "demo_echo";
        }

        @Override
        public String description() {
            return "示例工具：原样返回 text 参数（完整档工具，需要 ?profile=full）。";
        }

        @Override
        public boolean readonly() {
            return false;
        }

        @Override
        public Map<String, Object> inputSchema() {
            Map<String, Object> s = Json.obj();
            Map<String, Object> props = Json.obj();
            Map<String, Object> text = Json.obj();
            text.put("type", "string");
            text.put("description", "要回显的文字");
            props.put("text", text);
            s.put("type", "object");
            s.put("properties", props);
            return s;
        }

        @Override
        public Map<String, Object> call(Context ctx, Map<String, Object> args) {
            Map<String, Object> m = Json.obj();
            m.put("echo", Json.optString(args, "text", ""));
            return m;
        }
    }

    // ------------------------------------------------------------- 宿主信息

    static final class DemoHost implements Host {
        private final String version;

        DemoHost(String version) {
            this.version = version;
        }

        @Override
        public String serverName() {
            return "demo-server";
        }

        @Override
        public String serverVersion() {
            return version;
        }

        @Override
        public boolean hooksActive() {
            return true;
        }

        @Override
        public boolean writable() {
            return false;
        }

        @Override
        public String instructions(boolean full) {
            return full ? "示例服务端（含写类工具）。" : "示例服务端（只读档）。";
        }

        @Override
        public String extraHealth() {
            return "";
        }

        @Override
        public Map<String, Object> logs(int limit, long since) {
            Map<String, Object> m = Json.obj();
            m.put("entries", Json.arr());
            return m;
        }

        @Override
        public Map<String, Object> stats(int days) {
            return Json.obj();
        }
    }

    // ------------------------------------------------------------- 极简 HTTP 客户端

    /** 只为了示例自证，不引入任何依赖。 */
    static final class Http {

        static String post(String url, String token, String body) throws Exception {
            java.net.HttpURLConnection c =
                    (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
            c.setRequestMethod("POST");
            c.setConnectTimeout(3000);
            c.setReadTimeout(3000);
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json");
            c.setRequestProperty("Authorization", "Bearer " + token);
            byte[] bytes = body.getBytes("UTF-8");
            c.getOutputStream().write(bytes);
            int code = c.getResponseCode();
            java.io.InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            if (in != null) {
                byte[] buf = new byte[1024];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                in.close();
            }
            return code + " " + new String(out.toByteArray(), "UTF-8");
        }

        private Http() {}
    }

    private DemoServer() {}
}

/* SPDX-License-Identifier: GPL-3.0 */
package plus.xiaoi.test;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import plus.xiaoi.module.Json;
import plus.xiaoi.module.hook.bridge.BridgeServer;
import plus.xiaoi.module.hook.bridge.InboundRegistration;
import plus.xiaoi.module.hook.bridge.LogRing;
import plus.xiaoi.module.hook.bridge.McpBridge;
import plus.xiaoi.module.hook.bridge.StatsCounter;
import plus.xiaoi.sdk.BridgeClient;

/**
 * 能力桥的纯 JVM 测试：日志缓冲、统计、小爱配置合并、MCP 协议分发、HTTP 传输。
 *
 * <p>这些类跑在小爱进程里，真机上出问题时日志很难看。所以把能脱离设备验证的
 * 部分全部压到桌面 JVM 上跑，真机只负责最后那一次「装上了没有」。</p>
 */
public final class BridgeTest {

    private BridgeTest() {}

    private static final String TOKEN = "t0ken-test";

    public static int run() {
        logRing();
        stats();
        inbound();
        protocol();
        transport();
        return T.report("BridgeTest");
    }

    // ------------------------------------------------------------- LogRing

    private static void logRing() {
        LogRing ring = new LogRing(4);
        for (int i = 1; i <= 6; i++) {
            ring.record("I", "msg" + i, i);
        }
        T.eq("环形缓冲按容量淘汰", Integer.valueOf(4), ring.size());
        T.eq("最新 seq", 6L, ring.lastSeq());

        List<LogRing.Entry> all = ring.snapshot(0, 0);
        T.eq("快照只有容量内条目", Integer.valueOf(4), all.size());
        T.eq("最旧的是被保留的那条", "msg3", all.get(0).msg);
        T.eq("最新在末尾", "msg6", all.get(3).msg);

        T.eq("since 过滤", Integer.valueOf(1), ring.snapshot(0, 5).size());
        T.eq("since 取最新", "msg6", ring.snapshot(0, 5).get(0).msg);
        T.eq("limit 取尾部", "msg6", ring.snapshot(2, 0).get(1).msg);
        T.eq("limit=0 不限", Integer.valueOf(4), ring.snapshot(0, 0).size());
        T.eq("空缓冲 lastSeq=0", 0L, new LogRing(4).lastSeq());
    }

    // ------------------------------------------------------------- Stats

    private static void stats() {
        StatsCounter s = new StatsCounter();
        long now = 1_800_000_000_000L;
        s.record("xiaoai_status", now);
        s.record("xiaoai_status", now);
        s.record("xiaoai_logs", now);

        Map<String, Object> summary = s.summary();
        T.eq("总调用数", 3L, summary.get("total"));

        List<Map<String, Object>> days = s.snapshot(3, now);
        T.eq("按天返回 3 行", Integer.valueOf(3), days.size());
        Map<String, Object> today = days.get(2);
        T.eq("今天总数", 3, today.get("total"));
        Map<?, ?> tools = (Map<?, ?>) today.get("tools");
        T.eq("按工具分桶 status", 2, tools.get("xiaoai_status"));
        T.eq("按工具分桶 logs", 1, tools.get("xiaoai_logs"));
        T.eq("前一天为空", 0, days.get(1).get("total"));
        T.eq("days<=0 被夹到 1", Integer.valueOf(1), s.snapshot(0, now).size());
    }

    // ------------------------------------------------------------- 注册合并

    private static void inbound() {
        // 空文件 → 新建
        String fresh = InboundRegistration.upsert("", InboundRegistration.NAME,
                "http://127.0.0.1:8771/mcp", TOKEN);
        T.ok("空内容也能生成", fresh != null && fresh.contains("xiaoi-plus"));
        Map<?, ?> root = (Map<?, ?>) Json.read(fresh);
        List<?> servers = (List<?>) root.get("servers");
        T.eq("新建后一个条目", Integer.valueOf(1), servers.size());
        Map<?, ?> entry = (Map<?, ?>) servers.get(0);
        T.eq("写入 url", "http://127.0.0.1:8771/mcp", entry.get("url"));
        T.eq("写入 enabled", Boolean.TRUE, entry.get("enabled"));
        T.eq("写入 Bearer 头", "Bearer " + TOKEN,
                ((Map<?, ?>) entry.get("headers")).get("Authorization"));

        // 保留别人的条目
        String existing = "{\"servers\":[{\"name\":\"other\",\"url\":\"http://x/mcp\","
                + "\"headers\":{\"Authorization\":\"Bearer k\"}}]}";
        String merged = InboundRegistration.upsert(existing, InboundRegistration.NAME,
                "http://127.0.0.1:8772/mcp", TOKEN);
        T.ok("别人的条目仍在", merged.contains("\"name\":\"other\""));
        T.ok("新端口已写入", merged.contains("127.0.0.1:8772"));
        T.eq("两条条目", Integer.valueOf(2),
                ((List<?>) ((Map<?, ?>) Json.read(merged)).get("servers")).size());

        // 重复 upsert 幂等
        String again = InboundRegistration.upsert(merged, InboundRegistration.NAME,
                "http://127.0.0.1:8772/mcp", TOKEN);
        T.eq("内容没变返回原串", merged, again);

        // 换令牌 → 更新
        String rotated = InboundRegistration.upsert(again, InboundRegistration.NAME,
                "http://127.0.0.1:8772/mcp", "new-token");
        T.ok("令牌已更新", rotated.contains("Bearer new-token") && !rotated.contains(TOKEN));

        // 移除
        String removed = InboundRegistration.remove(rotated, InboundRegistration.NAME);
        T.ok("移除后不含我们的条目", !removed.contains("xiaoi-plus"));
        T.ok("移除后别人的还在", removed.contains("\"name\":\"other\""));
        T.eq("移除不存在的条目返回原串", removed,
                InboundRegistration.remove(removed, InboundRegistration.NAME));

        // 坏 JSON 一律不动
        T.eq("坏 JSON 返回 null", null,
                InboundRegistration.upsert("{oops", InboundRegistration.NAME, "u", TOKEN));
        T.eq("坏 JSON 移除也返回 null", null,
                InboundRegistration.remove("{oops", InboundRegistration.NAME));
        T.eq("servers 类型不对返回 null", null,
                InboundRegistration.upsert("{\"servers\":1}", InboundRegistration.NAME, "u", TOKEN));

        T.eq("names 列出全部", Integer.valueOf(2),
                InboundRegistration.names(merged).size());
    }

    // ------------------------------------------------------------- MCP 协议

    private static void protocol() {
        StatsCounter stats = new StatsCounter();
        McpBridge bridge = new McpBridge(new FakeTools(), stats, TOKEN, "0.3.0-test");

        // initialize
        Map<?, ?> init = (Map<?, ?>) Json.read(bridge.handle(
                "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\"}"));
        Map<?, ?> result = (Map<?, ?>) init.get("result");
        T.eq("initialize 回协议版本", "2025-03-26", result.get("protocolVersion"));
        T.eq("initialize 服务名", "xiaoi-plus",
                ((Map<?, ?>) result.get("serverInfo")).get("name"));
        T.ok("initialize 带 instructions", result.get("instructions").toString().length() > 0);

        // ping
        Map<?, ?> ping = (Map<?, ?>) Json.read(bridge.handle(
                "{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"ping\"}"));
        T.ok("ping 有 result", ping.containsKey("result"));
        T.eq("ping id 回显", 2L, ping.get("id"));

        // tools/list
        Map<?, ?> list = (Map<?, ?>) Json.read(bridge.handle(
                "{\"jsonrpc\":\"2.0\",\"id\":3,\"method\":\"tools/list\"}"));
        List<?> tools = (List<?>) ((Map<?, ?>) list.get("result")).get("tools");
        T.eq("四个只读工具", Integer.valueOf(4), tools.size());
        T.eq("工具顺序固定", "xiaoai_status",
                ((Map<?, ?>) tools.get(0)).get("name"));
        T.eq("每个工具都有 inputSchema", true,
                ((Map<?, ?>) tools.get(3)).containsKey("inputSchema"));

        // tools/call：四个都要能跑
        String[] names = {"xiaoai_status", "xiaoai_config", "xiaoai_logs", "xiaoai_stats"};
        for (String name : names) {
            String resp = bridge.handle("{\"jsonrpc\":\"2.0\",\"id\":4,\"method\":\"tools/call\","
                    + "\"params\":{\"name\":\"" + name + "\",\"arguments\":{}}}");
            Map<?, ?> r = (Map<?, ?>) Json.read(resp);
            Map<?, ?> res = (Map<?, ?>) r.get("result");
            T.ok(name + " 有 content", res != null && res.get("content") instanceof List);
            List<?> content = (List<?>) res.get("content");
            Map<?, ?> first = (Map<?, ?>) content.get(0);
            T.eq(name + " 内容类型 text", "text", first.get("type"));
            T.ok(name + " 内容是合法 JSON", parseOrNull((String) first.get("text")) != null);
        }
        T.eq("四次调用都记了统计", 4L, stats.summary().get("total"));

        // 未知方法 / 未知工具
        Map<?, ?> unknownMethod = (Map<?, ?>) Json.read(bridge.handle(
                "{\"jsonrpc\":\"2.0\",\"id\":5,\"method\":\"resources/list\"}"));
        T.eq("未知方法错误码", -32601L,
                ((Map<?, ?>) unknownMethod.get("error")).get("code"));
        Map<?, ?> unknownTool = (Map<?, ?>) Json.read(bridge.handle(
                "{\"jsonrpc\":\"2.0\",\"id\":6,\"method\":\"tools/call\","
                        + "\"params\":{\"name\":\"rm -rf\"}}"));
        T.eq("未知工具错误码", -32602L, ((Map<?, ?>) unknownTool.get("error")).get("code"));

        // 通知（无 id）不产生响应
        T.eq("通知返回 null", null, bridge.handle(
                "{\"jsonrpc\":\"2.0\",\"method\":\"notifications/initialized\"}"));
        // 坏 JSON
        Map<?, ?> bad = (Map<?, ?>) Json.read(bridge.handle("{"));
        T.eq("坏 JSON 解析错误码", -32700L, ((Map<?, ?>) bad.get("error")).get("code"));

        // 鉴权
        T.eq("正确令牌通过", true, bridge.authorized("Bearer " + TOKEN));
        T.eq("错误令牌拒绝", false, bridge.authorized("Bearer nope"));
        T.eq("缺头拒绝", false, bridge.authorized(null));
        T.eq("空令牌一律拒绝", false,
                new McpBridge(new FakeTools(), null, "", "x").authorized("Bearer "));

        // /health 与 SDK 的解析器兼容
        Map<String, String> kv = BridgeClient.Health.parseKeyValue(
                bridge.healthString(8771));
        T.eq("health port", "8771", kv.get("port"));
        T.eq("health tools", "4", kv.get("tools"));
        T.eq("health auth", "token", kv.get("auth"));
        T.eq("health 未实现设备动作", "down", kv.get("agent"));
        T.eq("health hooks", "on", kv.get("hooks"));
    }

    // ------------------------------------------------------------- HTTP

    private static void transport() {
        int base = 18771;
        McpBridge bridge = new McpBridge(new FakeTools(), new StatsCounter(), TOKEN, "0.3.0-test");
        BridgeServer server = new BridgeServer(bridge, new LogRing(8), null, base);
        int port = server.start();
        T.ok("服务端起来了", port > 0);
        if (port <= 0) return;

        try {
            String good = "Bearer " + TOKEN;

            Resp health = get(port, "/health", good);
            T.eq("health 200", Integer.valueOf(200), health.code);
            T.ok("health 是 k=v 串", health.body.contains("port=" + port));

            Resp noAuth = get(port, "/health", null);
            T.eq("缺令牌 401", Integer.valueOf(401), noAuth.code);

            Resp badAuth = get(port, "/health", "Bearer wrong");
            T.eq("错令牌 401", Integer.valueOf(401), badAuth.code);

            Resp logs = get(port, "/logs?limit=5&since=0", good);
            T.eq("logs 200", Integer.valueOf(200), logs.code);
            T.ok("logs 是 JSON", parseOrNull(logs.body) != null);

            Resp stats = get(port, "/stats?days=3", good);
            T.eq("stats 200", Integer.valueOf(200), stats.code);

            Resp missing = get(port, "/nope", good);
            T.eq("未知路径 404", Integer.valueOf(404), missing.code);

            Resp getMcp = get(port, "/mcp", good);
            T.eq("GET /mcp 405", Integer.valueOf(405), getMcp.code);

            Resp init = post(port, "/mcp", good,
                    "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\"}");
            T.eq("POST /mcp 200", Integer.valueOf(200), init.code);
            T.ok("POST /mcp 回 JSON-RPC", init.body.contains("\"protocolVersion\""));

            Resp notify = post(port, "/mcp", good,
                    "{\"jsonrpc\":\"2.0\",\"method\":\"notifications/initialized\"}");
            T.eq("通知回 202", Integer.valueOf(202), notify.code);
            T.eq("202 无正文", 0, notify.body.length());

            Resp authPost = post(port, "/mcp", null,
                    "{\"jsonrpc\":\"2.0\",\"id\":9,\"method\":\"ping\"}");
            T.eq("POST 无令牌 401", Integer.valueOf(401), authPost.code);
        } finally {
            server.stop();
        }
        T.eq("停止后不再监听", false, server.running());
        T.eq("停止后端口归零", Integer.valueOf(0), Integer.valueOf(server.port()));
    }

    // ------------------------------------------------------------- 测试替身

    private static final class FakeTools implements McpBridge.Tools {
        @Override
        public boolean hooksActive() {
            return true;
        }

        @Override
        public Map<String, Object> status() {
            Map<String, Object> m = Json.obj();
            m.put("hooksActive", Boolean.TRUE);
            return m;
        }

        @Override
        public Map<String, Object> config() {
            Map<String, Object> m = Json.obj();
            m.put("model", "test-model");
            return m;
        }

        @Override
        public Map<String, Object> logs(int limit, long since) {
            Map<String, Object> m = Json.obj();
            m.put("count", 0);
            m.put("entries", Json.arr());
            return m;
        }

        @Override
        public Map<String, Object> stats(int days) {
            Map<String, Object> m = Json.obj();
            m.put("days", Json.arr());
            return m;
        }
    }

    private static final class Resp {
        final int code;
        final String body;

        Resp(int code, String body) {
            this.code = code;
            this.body = body;
        }
    }

    private static Resp get(int port, String path, String auth) {
        return request("GET", port, path, auth, null);
    }

    private static Resp post(int port, String path, String auth, String body) {
        return request("POST", port, path, auth, body);
    }

    private static Resp request(String method, int port, String path, String auth, String body) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL("http://127.0.0.1:" + port + path).openConnection();
            c.setRequestMethod(method);
            c.setConnectTimeout(2000);
            c.setReadTimeout(4000);
            if (auth != null) c.setRequestProperty("Authorization", auth);
            if (body != null) {
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", "application/json");
                byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
                c.setRequestProperty("Content-Length", String.valueOf(bytes.length));
                OutputStream out = c.getOutputStream();
                out.write(bytes);
                out.flush();
                out.close();
            }
            int code = c.getResponseCode();
            InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
            return new Resp(code, readAll(in));
        } catch (Throwable t) {
            return new Resp(-1, String.valueOf(t));
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private static String readAll(InputStream in) {
        if (in == null) return "";
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } catch (Throwable t) {
            return "";
        } finally {
            try {
                in.close();
            } catch (Throwable ignored) {
            }
        }
    }

    private static Object parseOrNull(String s) {
        try {
            return Json.read(s);
        } catch (Throwable t) {
            return null;
        }
    }
}

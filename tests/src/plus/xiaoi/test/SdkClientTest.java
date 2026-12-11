/* SPDX-License-Identifier: Apache-2.0 */
package plus.xiaoi.test;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import plus.xiaoi.module.Json;
import plus.xiaoi.sdk.HttpTransport;
import plus.xiaoi.sdk.McpClient;

/**
 * sdk-client 的端到端测试：起真实 HTTP 服务端，走完整 JSON-RPC 链路。
 *
 * <p>覆盖：正常响应、JSON-RPC error、鉴权头、连接失败、HTTP 错误码、
 * 参数本地校验、以及「不抛异常」这条契约。</p>
 */
public final class SdkClientTest {

    private SdkClientTest() {}

    public static int run() throws Exception {
        final AtomicReference<String> lastAuth = new AtomicReference<String>();
        final AtomicReference<String> lastBody = new AtomicReference<String>();

        HttpServer srv = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);

        srv.createContext("/mcp", new HttpHandler() {
            public void handle(HttpExchange e) {
                lastAuth.set(e.getRequestHeaders().getFirst("Authorization"));
                String req = new String(readAll(e), StandardCharsets.UTF_8);
                lastBody.set(req);

                Object parsed = Json.read(req);
                Map<?, ?> m = parsed instanceof Map ? (Map<?, ?>) parsed : null;
                String method = m == null ? "" : Json.optString(m, "method", "");
                Object id = m == null ? null : m.get("id");
                Map<?, ?> params = m == null || !(m.get("params") instanceof Map)
                        ? null : (Map<?, ?>) m.get("params");
                String tool = params == null ? "" : Json.optString(params, "name", "");

                if ("initialize".equals(method)) {
                    send(e, 200, result(id, "{\"protocolVersion\":\"2025-03-26\","
                            + "\"serverInfo\":{\"name\":\"xiaoi-plus\"}}"));
                    return;
                }
                if ("ping".equals(method)) {
                    send(e, 200, result(id, "{}"));
                    return;
                }
                if ("tools/list".equals(method)) {
                    send(e, 200, result(id, "{\"tools\":["
                            + "{\"name\":\"xiaoai_status\"},"
                            + "{\"name\":\"xiaoai_action\"}]}"));
                    return;
                }
                if ("tools/call".equals(method)) {
                    if ("xiaoai_status".equals(tool)) {
                        send(e, 200, result(id, "{\"content\":[{\"type\":\"text\","
                                + "\"text\":\"facade=true\"}],\"isError\":false}"));
                        return;
                    }
                    if ("boom".equals(tool)) {
                        send(e, 200, "{\"jsonrpc\":\"2.0\",\"id\":" + jsonId(id)
                                + ",\"error\":{\"code\":-32602,\"message\":\"invalid params\"}}");
                        return;
                    }
                }
                // 未知方法 → 标准 JSON-RPC error
                send(e, 200, "{\"jsonrpc\":\"2.0\",\"id\":" + jsonId(id)
                        + ",\"error\":{\"code\":-32601,\"message\":\"method not found\"}}");
            }
        });

        // 固定返回 500，用于验证 HTTP 错误路径
        srv.createContext("/boom", new HttpHandler() {
            public void handle(HttpExchange e) {
                send(e, 500, "server exploded");
            }
        });

        srv.start();
        int port = srv.getAddress().getPort();

        try {
            String base = "http://127.0.0.1:" + port;
            McpClient c = McpClient.of("127.0.0.1", port, "good-token");

            // ------------------------------------------------------ initialize
            McpClient.Result init = c.initialize();
            T.eq("initialize ok", Boolean.TRUE, init.ok);
            T.eq("initialize protocolVersion", "2025-03-26", init.str("protocolVersion"));
            T.eq("initialize 带 Bearer", "Bearer good-token", lastAuth.get());
            T.ok("initialize 请求体含 jsonrpc 2.0", lastBody.get().contains("\"jsonrpc\":\"2.0\""));

            // ------------------------------------------------------ ping
            McpClient.Result ping = c.ping();
            T.eq("ping ok", Boolean.TRUE, ping.ok);

            // ------------------------------------------------------ tools/list
            McpClient.Result list = c.toolsList();
            T.eq("tools/list ok", Boolean.TRUE, list.ok);
            Object tools = list.result.get("tools");
            T.eq("tools/list 数量", Integer.valueOf(2),
                    tools instanceof java.util.List ? ((java.util.List<?>) tools).size() : -1);

            // ------------------------------------------------------ tools/call 成功
            McpClient.Result call = c.toolsCall("xiaoai_status", "{}");
            T.eq("tools/call ok", Boolean.TRUE, call.ok);
            T.eq("tools/call 有 content", Boolean.TRUE, call.result.containsKey("content"));

            // ------------------------------------------------------ JSON-RPC error
            McpClient.Result err = c.toolsCall("boom", "{}");
            T.eq("JSON-RPC error 不算 ok", Boolean.FALSE, err.ok);
            T.eq("JSON-RPC error 保留负数错误码", Integer.valueOf(-32602), err.code);
            T.eq("JSON-RPC error 带消息", "invalid params", err.error);
            T.eq("error 时 result 为 null", null, err.result);

            // ------------------------------------------------------ 未知方法
            McpClient.Result unknown = c.call("no/such/method", null);
            T.eq("未知方法不算 ok", Boolean.FALSE, unknown.ok);
            T.eq("未知方法错误码", Integer.valueOf(-32601), unknown.code);

            // ------------------------------------------------------ 参数本地校验
            McpClient.Result blank = c.toolsCall("   ", "{}");
            T.eq("空工具名本地拒绝", Boolean.FALSE, blank.ok);
            T.ok("空工具名提示", blank.error.contains("missing tool name"));

            McpClient.Result badJson = c.toolsCall("x", "{not json");
            T.eq("非法 JSON 本地拒绝", Boolean.FALSE, badJson.ok);
            T.ok("非法 JSON 提示", badJson.error.contains("not valid JSON"));

            McpClient.Result notObj = c.toolsCall("x", "[1,2]");
            T.eq("数组参数被拒绝", Boolean.FALSE, notObj.ok);

            McpClient.Result noMethod = c.call("", null);
            T.eq("空方法名本地拒绝", Boolean.FALSE, noMethod.ok);

            // ------------------------------------------------------ 连接失败
            McpClient dead = McpClient.of("127.0.0.1", 1, "t");
            McpClient.Result deadR = dead.ping();
            T.eq("连不上不算 ok", Boolean.FALSE, deadR.ok);
            T.eq("连不上 code=0", Integer.valueOf(0), deadR.code);
            T.ok("连不上标记 unreachable", deadR.error.contains("unreachable"));

            // ------------------------------------------------------ HTTP 错误
            HttpTransport boom = new HttpTransport(base, "t");
            HttpTransport.Response r500 = boom.get("/boom");
            T.eq("HTTP 500 不算 ok", Boolean.FALSE, r500.ok());
            T.eq("HTTP 500 保留状态码", Integer.valueOf(500), r500.code);
            T.eq("HTTP 500 带响应体", "server exploded", r500.body);

            HttpTransport.Response r404 = boom.get("/nope");
            T.eq("HTTP 404 不算 ok", Boolean.FALSE, r404.ok());

            // ------------------------------------------------------ 传输层边界
            T.eq("baseUrl 去尾斜杠", base,
                    new HttpTransport(base + "///", "t").baseUrl());
            T.throwsIt("空 baseUrl 被拒绝", new Runnable() {
                public void run() {
                    new HttpTransport("", "t");
                }
            });

            // 空 token 不应带 Authorization
            lastAuth.set("sentinel");
            new McpClient(new HttpTransport(base, "")).ping();
            T.eq("空 token 不带 Authorization", null, lastAuth.get());
        } finally {
            srv.stop(0);
        }

        return T.report("SdkClientTest");
    }

    // ---------------------------------------------------------------- 工具

    private static String result(Object id, String resultJson) {
        return "{\"jsonrpc\":\"2.0\",\"id\":" + jsonId(id) + ",\"result\":" + resultJson + "}";
    }

    private static String jsonId(Object id) {
        if (id instanceof Number) return String.valueOf(id);
        if (id == null) return "null";
        return "\"" + id + "\"";
    }

    private static byte[] readAll(HttpExchange e) {
        try {
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] b = new byte[4096];
            int n;
            while ((n = e.getRequestBody().read(b)) > 0) out.write(b, 0, n);
            return out.toByteArray();
        } catch (Throwable t) {
            return new byte[0];
        }
    }

    private static void send(HttpExchange e, int code, String body) {
        try {
            byte[] data = body.getBytes(StandardCharsets.UTF_8);
            e.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
            e.sendResponseHeaders(code, data.length);
            OutputStream os = e.getResponseBody();
            os.write(data);
            os.close();
        } catch (Throwable ignored) {
        }
    }
}

/* SPDX-License-Identifier: GPL-3.0 */
package plus.xiaoi.module.hook;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import plus.xiaoi.module.Json;

/**
 * 模型连通性测试：真的发一次最小 chat 请求，看能不能对话。
 *
 * <p>和 {@code EndpointProbe}（只探 TCP/HTTP 可达）不是一回事：端点和密钥都填对了，
 * 也可能因为「模型名写错 / 这个 key 没开这个模型 / 额度为 0」而根本聊不了；
 * 这些只有真发一次请求才看得出来。请求体只要 8 个 token，代价可以忽略。</p>
 *
 * <p>失败分级按 HTTP 状态码给，直接写成人能读的原因，不返回原始 JSON——那是给机器看的。
 * 密钥只用于请求头，**不写日志、不进返回值**。</p>
 *
 * <p>为什么不放 Rust：它要做 HTTPS 与 JSON 解析，Rust 侧目前是零依赖纯逻辑；
 * 为了一个探针把 TLS 栈拉进来不划算，而且这边崩了会带走小爱进程。</p>
 */
final class ModelProbe {

    private static final int CONNECT_MS = 5000;
    private static final int READ_MS = 15000;
    /** 回复预览最多留多少字符（只是给人确认「确实回了话」）。 */
    private static final int REPLY_MAX = 160;

    private ModelProbe() {}

    /**
     * 发一次最小请求。
     *
     * @param baseUrl OpenAI 兼容端点，带不带 {@code /v1} 都行
     * @param apiKey  Bearer key
     * @param model   模型名（必须是 API 认的 id，例如 MiniMax 上是 {@code DeepSeek-Flash}）
     * @return {@code {ok, status, ms, reply, endpointHost, model, error}}
     */
    static Map<String, Object> test(String baseUrl, String apiKey, String model) {
        Map<String, Object> out = Json.obj();
        String base = trimSlash(baseUrl);
        String key = apiKey == null ? "" : apiKey.trim();
        String name = model == null ? "" : model.trim();
        out.put("endpointHost", hostOf(base));
        out.put("model", name);

        if (base.length() == 0) return fail(out, "端点未配置");
        if (name.length() == 0) return fail(out, "模型名未填");
        if (key.length() == 0) return fail(out, "API Key 未配置");
        if (!base.toLowerCase(Locale.ROOT).startsWith("https://")) {
            return fail(out, "端点必须是 https");
        }

        String url = base.endsWith("/chat/completions") ? base : base + "/chat/completions";
        String body = "{\"model\":" + quote(name)
                + ",\"messages\":[{\"role\":\"user\",\"content\":\"ping\"}]"
                + ",\"max_tokens\":8,\"stream\":false}";

        long t0 = System.currentTimeMillis();
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(CONNECT_MS);
            conn.setReadTimeout(READ_MS);
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json");
            conn.setRequestProperty("Authorization", "Bearer " + key);
            if (isOpenCode(base)) {
                // OpenCode Go 网关强制要求该头，缺了就是 400 MissingSessionID。
                conn.setRequestProperty("x-opencode-session", UUID.randomUUID().toString());
            }
            byte[] payload = body.getBytes(StandardCharsets.UTF_8);
            conn.setFixedLengthStreamingMode(payload.length);
            try (OutputStream os = conn.getOutputStream()) {
                os.write(payload);
            }
            int code = conn.getResponseCode();
            String text = readAll(code >= 400 ? conn.getErrorStream() : conn.getInputStream());
            out.put("status", Integer.valueOf(code));
            out.put("ms", Long.valueOf(System.currentTimeMillis() - t0));
            if (code >= 200 && code < 300) {
                out.put("ok", Boolean.TRUE);
                out.put("reply", firstReply(text));
                return out;
            }
            return fail(out, explain(code));
        } catch (IOException e) {
            out.put("ms", Long.valueOf(System.currentTimeMillis() - t0));
            return fail(out, "连不上端点：" + e.getClass().getSimpleName());
        } catch (Throwable t) {
            out.put("ms", Long.valueOf(System.currentTimeMillis() - t0));
            return fail(out, "测试失败：" + t.getClass().getSimpleName());
        } finally {
            if (conn != null) runCatchingDisconnect(conn);
        }
    }

    /** 状态码 → 人能读的原因。 */
    static String explain(int code) {
        if (code == 401 || code == 403) return "密钥被拒（HTTP " + code + "）：key 不对、已失效，或没开这个模型";
        if (code == 404) return "端点没有 /chat/completions（HTTP 404）：确认填的是 OpenAI 兼容地址";
        if (code == 429) return "被限流或额度用尽（HTTP 429）";
        if (code == 400) return "请求被拒（HTTP 400）：多半是模型名不是这个 API 认的 id";
        if (code >= 500) return "服务端错误（HTTP " + code + "）：端点可能未就绪";
        return "端点返回 HTTP " + code;
    }

    /** 取 {@code choices[0].message.content} 的前若干字符；解析不出来就给原始片段。 */
    static String firstReply(String body) {
        Object parsed = null;
        try {
            parsed = Json.read(body);
        } catch (Throwable ignored) {
            // 非 JSON：下面走原文兜底
        }
        if (parsed instanceof Map) {
            Object choices = ((Map<?, ?>) parsed).get("choices");
            if (choices instanceof List && !((List<?>) choices).isEmpty()) {
                Object first = ((List<?>) choices).get(0);
                if (first instanceof Map) {
                    Object message = ((Map<?, ?>) first).get("message");
                    if (message instanceof Map) {
                        Object content = ((Map<?, ?>) message).get("content");
                        if (content != null) return clip(String.valueOf(content));
                    }
                }
            }
        }
        return clip(body == null ? "" : body);
    }

    private static Map<String, Object> fail(Map<String, Object> out, String error) {
        out.put("ok", Boolean.FALSE);
        out.put("error", error);
        return out;
    }

    private static String clip(String s) {
        String t = s == null ? "" : s.trim();
        // 推理型模型会把很少的 max_tokens 全用在 reasoning 上，content 留空；
        // 那是「能对话、只是没吐字」，不能写成失败。
        if (t.length() == 0) return "(无文字内容：8 个 token 可能被推理占满，HTTP 200 已证明可对话)";
        return t.length() <= REPLY_MAX ? t : t.substring(0, REPLY_MAX) + "…";
    }

    private static void runCatchingDisconnect(HttpURLConnection conn) {
        try {
            conn.disconnect();
        } catch (Throwable ignored) {
            // 断开失败无所谓
        }
    }

    private static String readAll(InputStream in) {
        if (in == null) return "";
        try (InputStream is = in; ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            byte[] buf = new byte[4096];
            int n;
            while ((n = is.read(buf)) > 0) {
                bos.write(buf, 0, n);
                if (bos.size() > 65536) break;   // 回复体不该这么大，防跑飞
            }
            return bos.toString("UTF-8");
        } catch (IOException e) {
            return "";
        }
    }

    /** JSON 字符串转义（只用于拼请求体，避免引外部库）。 */
    private static String quote(String s) {
        StringBuilder sb = new StringBuilder("\"");
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"': sb.append("\\\""); break;
                case '\\': sb.append("\\\\"); break;
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                case '\t': sb.append("\\t"); break;
                default:
                    if (c < 0x20) sb.append(String.format("\\u%04x", (int) c));
                    else sb.append(c);
            }
        }
        return sb.append('"').toString();
    }

    private static boolean isOpenCode(String baseUrl) {
        String host = hostOf(baseUrl).toLowerCase(Locale.ROOT);
        return host.equals("opencode.ai") || host.endsWith(".opencode.ai");
    }

    /** 只留 host（协议与路径都不显示）。 */
    static String hostOf(String url) {
        if (url == null || url.length() == 0) return "";
        int scheme = url.indexOf("://");
        int start = scheme >= 0 ? scheme + 3 : 0;
        int end = url.indexOf('/', start);
        return end > 0 ? url.substring(start, end) : url.substring(start);
    }

    private static String trimSlash(String s) {
        if (s == null) return "";
        String t = s.trim();
        while (t.endsWith("/")) t = t.substring(0, t.length() - 1);
        return t;
    }
}

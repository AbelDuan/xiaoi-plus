/* SPDX-License-Identifier: Apache-2.0 */
package plus.xiaoi.sdk;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * 极简 HTTP 传输（纯 JVM，JDK 8 可用）。
 *
 * <p>只做四件事：拼 URL、带 Bearer、限长读响应、把非 2xx 也变成可判断的结果。
 * 不重试、不缓存、不解析业务语义——这些留给调用方。</p>
 *
 * <p>为什么不用 OkHttp：SDK 要保持零依赖（当前 12 KB）。
 * {@link HttpURLConnection} 在 JDK 8 上完全够用，且不需要额外混淆规则。</p>
 *
 * <p>线程安全：无状态，可复用。</p>
 */
public final class HttpTransport {

    /** 响应体上限，防止异常服务端把客户端内存打满。 */
    private static final int BODY_LIMIT = 512 * 1024;

    private final String baseUrl;
    private final String token;
    private final int connectTimeoutMs;
    private final int readTimeoutMs;

    /**
     * @param baseUrl 形如 {@code http://127.0.0.1:8771}，不带尾斜杠
     * @param token   Bearer token；空串表示不带头
     */
    public HttpTransport(String baseUrl, String token) {
        this(baseUrl, token, 2000, 15000);
    }

    public HttpTransport(String baseUrl, String token, int connectTimeoutMs, int readTimeoutMs) {
        String b = baseUrl == null ? "" : baseUrl.trim();
        while (b.endsWith("/")) {
            b = b.substring(0, b.length() - 1);
        }
        if (b.length() == 0) throw new IllegalArgumentException("baseUrl 不能为空");
        this.baseUrl = b;
        this.token = token == null ? "" : token.trim();
        this.connectTimeoutMs = connectTimeoutMs > 0 ? connectTimeoutMs : 2000;
        this.readTimeoutMs = readTimeoutMs > 0 ? readTimeoutMs : 15000;
    }

    /** 一次响应的最小描述。 */
    public static final class Response {
        /** HTTP 状态码；{@code 0} 表示连接失败（此时 {@link #body} 是异常类名）。 */
        public final int code;
        public final String body;

        public Response(int code, String body) {
            this.code = code;
            this.body = body == null ? "" : body;
        }

        public boolean ok() {
            return code >= 200 && code < 300;
        }

        /** 连接是否根本没建立（区别于 4xx/5xx）。 */
        public boolean unreachable() {
            return code == 0;
        }

        @Override
        public String toString() {
            return unreachable() ? ("unreachable(" + body + ")") : ("HTTP " + code + " " + body);
        }
    }

    public Response get(String path) {
        return request("GET", path, null);
    }

    public Response postJson(String path, String json) {
        return request("POST", path, json);
    }

    private Response request(String method, String path, String body) {
        HttpURLConnection c = null;
        try {
            String p = path == null ? "" : path;
            if (!p.startsWith("/")) p = "/" + p;

            c = (HttpURLConnection) new URL(baseUrl + p).openConnection();
            c.setConnectTimeout(connectTimeoutMs);
            c.setReadTimeout(readTimeoutMs);
            c.setRequestMethod(method);
            c.setRequestProperty("Accept", "application/json");
            if (token.length() > 0) {
                c.setRequestProperty("Authorization", "Bearer " + token);
            }
            if (body != null) {
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                byte[] data = body.getBytes("UTF-8");
                c.setFixedLengthStreamingMode(data.length);
                OutputStream os = c.getOutputStream();
                try {
                    os.write(data);
                } finally {
                    closeQuietly(os);
                }
            }
            int code = c.getResponseCode();
            InputStream in = (code >= 200 && code < 300) ? c.getInputStream() : c.getErrorStream();
            return new Response(code, readAll(in));
        } catch (IOException e) {
            // 连不上是常态（服务没起、端口不对），不抛异常给调用方。
            return new Response(0, e.getClass().getSimpleName());
        } finally {
            if (c != null) {
                try {
                    c.disconnect();
                } catch (Throwable ignored) {
                }
            }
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
                if (out.size() > BODY_LIMIT) break;
            }
            return new String(out.toByteArray(), "UTF-8");
        } catch (IOException e) {
            return "";
        } finally {
            closeQuietly(in);
        }
    }

    private static void closeQuietly(java.io.Closeable c) {
        try {
            if (c != null) c.close();
        } catch (Throwable ignored) {
        }
    }

    public String baseUrl() {
        return baseUrl;
    }
}

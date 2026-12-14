/* SPDX-License-Identifier: Apache-2.0 */
package plus.xiaoi.sdk.server;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

import plus.xiaoi.module.core.Contract;

/**
 * 极小的 HTTP/1.1 读写（纯 JVM）。
 *
 * <p>被两个服务端共用：小爱进程里的 MCP 服务端（8771）与 App 进程里的写 relay（8772）。
 * 抽出来的理由很实际——解析 HTTP 是最容易出边界 bug 的一段，如果两边各写一份，
 * 修一处忘一处，就会出现「8771 拦住超长请求、8772 没拦」这种事。</p>
 *
 * <p>只支持 MCP 客户端实际会用的子集：请求行 + header + {@code Content-Length} 正文，
 * 响应一律 {@code Connection: close}。不支持 chunked / keep-alive / TLS。</p>
 *
 * <p>所有长度上限来自 {@link Contract}，两处服务端共用同一组数字。</p>
 */
public final class HttpIo {

    private HttpIo() {}

    /** 一条已解析的请求。 */
    public static final class Request {
        public final String method;
        public final String target;
        public final Map<String, String> headers;
        public final String body;

        Request(String method, String target, Map<String, String> headers, String body) {
            this.method = method;
            this.target = target;
            this.headers = headers;
            this.body = body;
        }

        public String header(String name) {
            return headers.get(name == null ? null : name.toLowerCase(Locale.ROOT));
        }

        /** 不含查询串的路径。 */
        public String path() {
            int q = target.indexOf('?');
            return q < 0 ? target : target.substring(0, q);
        }

        /** 查询参数（未做 URL 解码，当前所有参数都是短 ASCII）。 */
        public Map<String, String> query() {
            int q = target.indexOf('?');
            return q < 0 ? new LinkedHashMap<String, String>() : parseQuery(target.substring(q + 1));
        }
    }

    /**
     * 读一个完整请求。
     *
     * @return 解析失败（超长、缺行、坏 Content-Length）时返回 {@code null}
     */
    public static Request read(InputStream in) {
        int headerLimit = Contract.MAX_HEADER_LINE * Contract.MAX_HEADER_LINES;
        ByteArrayOutputStream head = new ByteArrayOutputStream(1024);
        int newlines = 0;
        try {
            while (head.size() < headerLimit) {
                int b = in.read();
                if (b < 0) return null;
                head.write(b);
                if (b == '\n') {
                    newlines++;
                    if (newlines == 2) break;
                } else if (b != '\r') {
                    newlines = 0;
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
            headers.put(line.substring(0, colon).trim().toLowerCase(Locale.ROOT),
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
        return new Request(first[0].toUpperCase(Locale.ROOT), first[1], headers, body);
    }

    /** 回一个完整响应并关闭写方向。 */
    public static void respond(Socket socket, int code, String contentType, String body)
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

    public static String reason(int code) {
        switch (code) {
            case 200: return "OK";
            case 202: return "Accepted";
            case 400: return "Bad Request";
            case 401: return "Unauthorized";
            case 404: return "Not Found";
            case 405: return "Method Not Allowed";
            case 413: return "Payload Too Large";
            case 503: return "Service Unavailable";
            default: return "Error";
        }
    }

    public static Map<String, String> parseQuery(String raw) {
        Map<String, String> out = new LinkedHashMap<String, String>();
        if (raw == null) return out;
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
}

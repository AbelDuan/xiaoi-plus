/* SPDX-License-Identifier: GPL-3.0 */
package plus.xiaoi.module.hook.bridge;

import java.io.IOException;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import java.util.Map;

import plus.xiaoi.module.Json;

/**
 * 写 relay（8772）：跑在 <b>App 进程</b> 里，唯一职责是把「写配置」落到真实的
 * SharedPreferences 上。
 *
 * <p>为什么必须有它：hook 侧拿到的 {@code RemotePreferences} 是只读代理
 * （实测 {@code UnsupportedOperationException}），只有 App 进程能通过
 * {@code XposedService} 真正写入。所以 8771 遇到写操作时转调这里。</p>
 *
 * <p>三条边界：</p>
 * <ul>
 *   <li><b>只接受白名单键</b>：端点/密钥/开关/令牌一律拒绝（见 {@link ConfigWrite}）</li>
 *   <li><b>令牌每次现读</b>：用户轮换令牌后立即生效，不留旧值缓存</li>
 *   <li><b>只绑回环</b>：继承 {@link HttpServer} 的绑定策略</li>
 * </ul>
 *
 * <p>App 进程没起来时这里根本不存在——调用方会收到连接失败，并如实报
 * {@code APP_NOT_RUNNING}，而不是假装写成功了。</p>
 */
public final class RelayServer extends HttpServer {

    /** 真正落盘的实现（App 侧用 SharedPreferences）。 */
    public interface Writer {
        /**
         * 应用一组写操作。
         *
         * @return 错误信息；{@code null} 表示成功
         */
        String apply(List<ConfigWrite.Op> ops);
    }

    /** 当前有效的访问令牌（每次请求现读）。 */
    public interface TokenSource {
        String token();
    }

    private final Writer writer;
    private final TokenSource tokens;

    public RelayServer(Writer writer, TokenSource tokens, int preferredPort) {
        super("写 relay", preferredPort);
        if (writer == null) throw new IllegalArgumentException("writer 不能为空");
        this.writer = writer;
        this.tokens = tokens;
    }

    @Override
    protected void handle(Socket socket, HttpIo.Request req) throws IOException {
        if (!authorized(req.header("authorization"))) {
            HttpIo.respond(socket, 401, "text/plain; charset=utf-8", "unauthorized");
            return;
        }
        String path = req.path();

        if ("/ping".equals(path)) {
            HttpIo.respond(socket, 200, "text/plain; charset=utf-8", "ok relay=ready");
            return;
        }
        if (!"/config".equals(path)) {
            HttpIo.respond(socket, 404, "text/plain; charset=utf-8", "not found");
            return;
        }
        if (!"POST".equals(req.method)) {
            HttpIo.respond(socket, 405, "text/plain; charset=utf-8", "method not allowed");
            return;
        }

        ConfigWrite.Plan plan = ConfigWrite.parse(req.body);
        if (!plan.ok) {
            HttpIo.respond(socket, 400, "application/json; charset=utf-8",
                    error("INVALID_ARGUMENT", plan.error));
            return;
        }
        String failure = writer.apply(plan.ops);
        if (failure != null) {
            HttpIo.respond(socket, 500, "application/json; charset=utf-8",
                    error("WRITE_FAILED", failure));
            return;
        }

        Map<String, Object> ok = Json.obj();
        ok.put("ok", Boolean.TRUE);
        List<Object> applied = Json.arr();
        for (ConfigWrite.Op op : plan.ops) {
            applied.add(op.key);
        }
        ok.put("applied", applied);
        HttpIo.respond(socket, 200, "application/json; charset=utf-8", Json.write(ok));
    }

    private boolean authorized(String headerValue) {
        String expectToken = tokens == null ? "" : tokens.token();
        if (expectToken == null || expectToken.length() == 0 || headerValue == null) return false;
        byte[] expect = ("Bearer " + expectToken).getBytes(StandardCharsets.UTF_8);
        byte[] actual = headerValue.trim().getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(expect, actual);
    }

    private static String error(String code, String message) {
        Map<String, Object> m = Json.obj();
        m.put("ok", Boolean.FALSE);
        m.put("code", code);
        m.put("error", message == null ? "" : message);
        return Json.write(m);
    }
}

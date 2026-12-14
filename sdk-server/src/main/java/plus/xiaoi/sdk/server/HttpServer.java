/* SPDX-License-Identifier: Apache-2.0 */
package plus.xiaoi.sdk.server;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import plus.xiaoi.module.core.Contract;

/**
 * 极小的 HTTP 服务端骨架（纯 JVM）：监听、接受、超时、线程池、解析、关包。
 *
 * <p>两个端口共用它：小爱进程里的 MCP 服务端（8771）和 App 进程里的写 relay（8772）。
 * 单独抽出来的理由：接受循环里全是容易写错又不容易测的东西（端口顺延、
 * 单连接超时、线程池收尾、异常不外抛）。复制一份就等于复制一份 bug 来源。</p>
 *
 * <p>子类只需要实现 {@link #handle(Socket, HttpIo.Request)}——路由与业务在那个方法里，
 * 其余生命周期全在这里。</p>
 *
 * <p><b>只绑回环</b>：两个服务端都只服务本机（小爱自己、adb 转发、以及同机的
 * 另一个进程）。跨设备一律走 `adb forward`。</p>
 */
public abstract class HttpServer {

    /** 日志出口（由子类决定写进环形缓冲还是别处）。 */
    public interface Note {
        void on(String msg);
    }

    private static final int PORT_TRIES = 10;
    private static final int SOCKET_TIMEOUT_MS = 8000;
    private static final int POOL_SIZE = 4;

    private final String name;
    private final int preferredPort;
    private final Note note;

    private ServerSocket server;
    private ExecutorService pool;
    private volatile boolean running;
    private volatile int port;

    protected HttpServer(String name, int preferredPort) {
        this(name, preferredPort, null);
    }

    protected HttpServer(String name, int preferredPort, Note note) {
        this.name = name == null ? "http" : name;
        this.preferredPort = preferredPort > 0 ? preferredPort : Contract.BRIDGE_PORT;
        this.note = note;
    }

    /** 处理一条已通过基础校验的请求。实现方负责回包。 */
    protected abstract void handle(Socket socket, HttpIo.Request req) throws IOException;

    /**
     * 启动监听。
     *
     * @return 实际端口；{@code -1} 表示连续 {@value #PORT_TRIES} 个候选端口都不可用
     */
    public synchronized int start() {
        if (running) return port;
        for (int i = 0; i < PORT_TRIES; i++) {
            int candidate = preferredPort + i;
            ServerSocket s = null;
            try {
                s = new ServerSocket();
                s.setReuseAddress(true);
                // 明确绑 IPv4 回环：客户端写的是 127.0.0.1，
                // getLoopbackAddress() 在 Android 上返回 ::1，那样 IPv4 连不上。
                s.bind(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), candidate), 16);
                server = s;
                port = candidate;
                break;
            } catch (Throwable t) {
                closeQuietly(s);
            }
        }
        if (server == null) {
            log(name + " 没有可用端口（" + preferredPort + "–"
                    + (preferredPort + PORT_TRIES - 1) + " 都被占用）");
            return -1;
        }

        pool = Executors.newFixedThreadPool(POOL_SIZE, r -> {
            Thread t = new Thread(r, name + "-io");
            t.setDaemon(true);
            return t;
        });
        running = true;
        Thread accept = new Thread(this::acceptLoop, name + "-accept");
        accept.setDaemon(true);
        accept.start();
        log(name + " 已监听 127.0.0.1:" + port);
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

    // ------------------------------------------------------------- 内部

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
                p.execute(() -> serve(client));
            } catch (Throwable t) {
                closeQuietly(socket);
                if (!running) return;
                log("accept 失败（已忽略）：" + t.getClass().getSimpleName());
            }
        }
    }

    private void serve(Socket socket) {
        try {
            socket.setSoTimeout(SOCKET_TIMEOUT_MS);
            InputStream in = new BufferedInputStream(socket.getInputStream());
            HttpIo.Request req = HttpIo.read(in);
            if (req == null) {
                HttpIo.respond(socket, 400, "text/plain; charset=utf-8", "bad request");
                return;
            }
            handle(socket, req);
        } catch (Throwable t) {
            // 客户端提前断开、超时都走这里；不记日志，否则正常断连也会刷屏
        } finally {
            closeQuietly(socket);
        }
    }

    protected void log(String msg) {
        if (note != null) {
            try {
                note.on(msg);
            } catch (Throwable ignored) {
            }
        }
    }

    private static void closeQuietly(java.io.Closeable c) {
        if (c == null) return;
        try {
            c.close();
        } catch (Throwable ignored) {
        }
    }
}

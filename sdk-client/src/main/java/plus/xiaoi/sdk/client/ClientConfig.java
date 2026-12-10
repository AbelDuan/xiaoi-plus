/* SPDX-License-Identifier: Apache-2.0 */
package plus.xiaoi.sdk.client;

/**
 * 客户端连接参数（纯 JVM，不可变）。
 *
 * <p>端点用完整 host+port 表达，因此同一份客户端代码既能在手机上走
 * {@code 127.0.0.1:8771}，也能在局域网里直连。</p>
 */
public final class ClientConfig {

    /** 默认端口，与 {@code Contract.BRIDGE_PORT} 一致。 */
    public static final int DEFAULT_PORT = plus.xiaoi.module.core.Contract.BRIDGE_PORT;

    public final String host;
    public final int port;
    /** Bearer token；空串表示不带 Authorization 头。 */
    public final String token;
    public final int connectTimeoutMs;
    public final int readTimeoutMs;

    public ClientConfig(String host, int port, String token) {
        this(host, port, token, 2000, 30000);
    }

    public ClientConfig(String host, int port, String token,
                        int connectTimeoutMs, int readTimeoutMs) {
        String h = host == null ? "" : host.trim();
        if (h.length() == 0) throw new IllegalArgumentException("host 不能为空");
        if (port <= 0 || port > 65535) throw new IllegalArgumentException("port 非法: " + port);
        this.host = h;
        this.port = port;
        this.token = token == null ? "" : token.trim();
        this.connectTimeoutMs = connectTimeoutMs > 0 ? connectTimeoutMs : 2000;
        this.readTimeoutMs = readTimeoutMs > 0 ? readTimeoutMs : 30000;
    }

    /** 本机默认端点（端口取 8771）。 */
    public static ClientConfig loopback(String token) {
        return new ClientConfig("127.0.0.1", DEFAULT_PORT, token);
    }

    public String baseUrl() {
        return "http://" + host + ":" + port;
    }

    @Override
    public String toString() {
        return baseUrl();
    }
}

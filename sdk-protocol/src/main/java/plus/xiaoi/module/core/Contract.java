/* SPDX-License-Identifier: Apache-2.0 */
package plus.xiaoi.module.core;

/**
 * 协议契约常量（纯 JVM，无 Android 依赖）。
 *
 * <p>限流/上限/TTL/端口这些「文档与代码都会引用」的数字只在这里定义一次，
 * 测试、HTTP 层、工具层、文档表格都引用同一份，避免文档与实现漂移。</p>
 *
 * <p>改这里的值等于改对外契约：需要同时更新 SDK 文档与测试断言。</p>
 */
public final class Contract {

    private Contract() {}

    // ------------------------------------------------------------- HTTP 线协议

    /** 单次请求体上限（字节）。超过返回 413，不解析、不猜测。 */
    public static final int MAX_BODY_BYTES = 64 * 1024;

    /** 单行（请求行/header）上限。 */
    public static final int MAX_HEADER_LINE = 8192;

    /** header 行数上限。 */
    public static final int MAX_HEADER_LINES = 128;

    // ------------------------------------------------------------- 端口

    /** 能力桥的首选端口；固定绑定，抢不到就不监听（设备级单例）。 */
    public static final int BRIDGE_PORT = 8771;

    // ------------------------------------------------------------- MCP 协议

    /** MCP Streamable HTTP 的最小协议版本。 */
    public static final String MCP_PROTOCOL = "2025-03-26";

    // ------------------------------------------------------------- 确认与超时

    /** 确认令牌有效期；响应里的 expiresInMs 必须等于这个值。 */
    public static final long CONFIRM_TTL_MS = 60_000L;

    /** 幂等键有效期。 */
    public static final long IDEMPOTENCY_TTL_MS = 24L * 60L * 60L * 1000L;
}

/* SPDX-License-Identifier: Apache-2.0 */
package plus.xiaoi.sdk.server;

import java.util.Map;

/**
 * 一个可被 MCP 客户端调用的工具。
 *
 * <p>协议层（{@link McpBridge}）只认这个接口：名字、描述、档位、参数 schema、执行。
 * 工具具体读配置还是读文件，协议层不关心。</p>
 *
 * <h2>返回与报错</h2>
 *
 * <p>{@link #call} 返回的 Map 会被包进 MCP 的 {@code content[].text}（即「工具结果」）。
 * 参数不合法时抛 {@link ParamException}——协议层把它翻成 JSON-RPC {@code -32602}，
 * 这样「校验失败」与「执行失败」在协议上不会混成一个。</p>
 *
 * <p>需要两步确认的写类工具：在 {@code call} 里看 {@code args.confirmToken}，
 * 没带就 {@link Context#confirm}（返回预览），带了就 {@link WriteGate#redeem} 后执行。</p>
 */
public interface McpTool {

    /** 工具名（对 MCP 客户端可见，通常带宿主前缀）。 */
    String name();

    /** 给模型看的一句话说明。 */
    String description();

    /** 是否允许出现在只读档（默认档）。写类工具必须返回 false。 */
    boolean readonly();

    /** 参数 schema（{@code {"type":"object","properties":{…}}}）。 */
    Map<String, Object> inputSchema();

    /**
     * 执行。
     *
     * @param ctx  协议层给的上下文（确认令牌闸门、服务端版本）
     * @param args 参数；可能为空 Map，不会是 null
     * @return 工具结果（原生 Map，序列化由协议层做）
     * @throws ParamException 参数不合法（协议层回 -32602）
     */
    Map<String, Object> call(Context ctx, Map<String, Object> args);

    /** 参数不合法。消息会原样回给客户端，所以要说人话。 */
    final class ParamException extends RuntimeException {
        public ParamException(String message) {
            super(message);
        }
    }

    /** 协议层传给工具的上下文。 */
    final class Context {

        /** 写操作闸门：签发 / 兑换确认令牌、留审计。 */
        public final WriteGate gate;

        /** 服务端版本（进 initialize 的 serverInfo，也常被工具写进 status）。 */
        public final String version;

        /** 本次调用是否走完整档（{@code ?profile=full}）。敏感字段只在该档返回。 */
        public final boolean full;

        public Context(WriteGate gate, String version, boolean full) {
            this.gate = gate;
            this.version = version == null ? "" : version;
            this.full = full;
        }

        /** 组装「需要确认」的响应体（不执行任何写）。 */
        public Map<String, Object> confirm(WriteGate.Ticket ticket, Map<String, Object> preview) {
            return McpBridge.confirmation(ticket, preview);
        }
    }
}

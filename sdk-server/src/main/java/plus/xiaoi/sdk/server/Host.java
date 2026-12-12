/* SPDX-License-Identifier: Apache-2.0 */
package plus.xiaoi.sdk.server;

import java.util.Map;

/**
 * 宿主提供给协议层的「服务端级」信息与端点数据。
 *
 * <p>这些东西不属于任何单个工具，但每个服务端都有：探活状态、说明文案、
 * {@code /logs} 与 {@code /stats} 两个原生端点的数据。放在接口里，协议层就不用
 * 认识宿主（也就不会被宿主的实现拖成 Android 依赖）。</p>
 */
public interface Host {

    /** 服务端名字（进 {@code initialize} 的 {@code serverInfo.name}）。 */
    String serverName();

    /** 服务端版本（进 {@code serverInfo.version}）。 */
    String serverVersion();

    /** 核心能力是否完整生效（health 的 {@code hooks=on|off}）。 */
    boolean hooksActive();

    /** 配置是否可写（health 的 {@code config=rw|ro}）。 */
    boolean writable();

    /** 档位对应的使用说明（客户端会把这段塞进模型的上下文）。 */
    String instructions(boolean full);

    /** health 里宿主想额外报的 {@code k=v} 片段；没有就返回空串。 */
    String extraHealth();

    /** {@code GET /logs} 的数据。 */
    Map<String, Object> logs(int limit, long since);

    /** {@code GET /stats} 的数据。 */
    Map<String, Object> stats(int days);
}

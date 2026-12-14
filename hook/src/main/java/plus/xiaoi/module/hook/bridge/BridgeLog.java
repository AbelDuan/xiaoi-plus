/* SPDX-License-Identifier: GPL-3.0 */
package plus.xiaoi.module.hook.bridge;

import plus.xiaoi.sdk.server.LogRing;

import plus.xiaoi.module.core.Contract;

/**
 * 进程内共享的日志缓冲（纯 JVM）。
 *
 * <p>单例而不是每个组件一份：hook 安装、MCP 启动、协议错误都该出现在同一份
 * 时间线里，否则 {@code xiaoai_logs} 只能看到一半。</p>
 */
public final class BridgeLog {

    private static final LogRing RING = new LogRing(Contract.LOGS_CAPACITY);

    private BridgeLog() {}

    /** 读取用。 */
    public static LogRing ring() {
        return RING;
    }

    /** 记录一条；任何异常都不该从日志路径抛出去。 */
    public static void record(String level, String msg) {
        try {
            RING.record(level, msg, System.currentTimeMillis());
        } catch (Throwable ignored) {
        }
    }
}

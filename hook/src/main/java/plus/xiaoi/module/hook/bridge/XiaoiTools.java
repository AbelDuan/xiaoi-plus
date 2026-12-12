/* SPDX-License-Identifier: GPL-3.0 */
package plus.xiaoi.module.hook.bridge;

import java.util.List;
import java.util.Map;

/**
 * 小爱能力桥的数据来源（原 {@code McpBridge.Tools}）。
 *
 * <p>协议层已经不认识这些方法了——工具表在 {@link XiaoiToolSet} 里登记，
 * 这里只是「工具要什么数据」的契约，由 {@link plus.xiaoi.module.hook.HostTools} 实现。</p>
 */
public interface XiaoiTools {

    /** 核心 hook 是否完整生效（health 的 hooks= 字段）。 */
    boolean hooksActive();

    /** 配置是否可写（health 的 prefs= 字段）。false 时配置写一律降级。 */
    boolean prefsWritable();

    Map<String, Object> status();

    Map<String, Object> config();

    Map<String, Object> logs(int limit, long since);

    Map<String, Object> stats(int days);

    /** 系统提示词现状（含注入命中次数）。 */
    Map<String, Object> prompt();

    /** 读记忆小节。 */
    Map<String, Object> memoryRead(String file, String section, int limit);

    /** 追加到记忆小节（幂等由实现保证）。 */
    Map<String, Object> memoryAppend(String file, String section, String text);

    /** 整体替换记忆小节。 */
    Map<String, Object> memoryReplace(String file, String section, String text);

    /** 写配置；返回 {ok, applied[], note} 或 {ok:false, error}。 */
    Map<String, Object> configWrite(List<ConfigWrite.Op> ops);
}

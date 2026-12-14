/* SPDX-License-Identifier: GPL-3.0 */
package plus.xiaoi.module.hook.bridge;

import java.util.Map;

import plus.xiaoi.module.core.config.ModelPreferences;
import plus.xiaoi.sdk.xiaoi.XiaoiConfig;

/**
 * 「通道自身的开关」与配置文件的关系（纯 JVM）。
 *
 * <p>{@code bridge} 与 {@code token} 是 MCP（也就是客户端唯一的写入通道）自己的
 * 开关与凭据，它们<b>住在客户端的 prefs 里，不住在配置文件里</b>。理由只有一个，
 * 但足够硬：把通道的开关放进通道里，第一次关掉它就再也没人能打开。</p>
 *
 * <p>所以配置文件里即使带着这两个键，读的时候也一律以 prefs 为准；写入时不落盘
 * （{@link ConfigWrite} 直接拒收这两个键）。</p>
 */
public final class ConfigChannel {

    private ConfigChannel() {}

    /**
     * 把 prefs 里的通道键盖到配置文件的值上。
     *
     * @param fileCfg 从配置文件读到的值；为 null 时返回 null
     * @param prefs   客户端 prefs 全量键值；缺键/为 null 时保留文件里的值
     */
    public static XiaoiConfig overlay(XiaoiConfig fileCfg, Map<String, ?> prefs) {
        if (fileCfg == null || prefs == null) return fileCfg;
        Object rawBridge = prefs.get(ModelPreferences.BRIDGE);
        Object rawToken = prefs.get(ModelPreferences.TOKEN);
        boolean bridge = rawBridge instanceof Boolean
                ? ((Boolean) rawBridge).booleanValue() : fileCfg.bridgeEnabled;
        String token = rawToken instanceof String ? ((String) rawToken) : fileCfg.token;
        if (bridge == fileCfg.bridgeEnabled && token.equals(fileCfg.token)) return fileCfg;
        return fileCfg.withBridge(bridge, token);
    }
}

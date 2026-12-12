/* SPDX-License-Identifier: Apache-2.0 */
package plus.xiaoi.sdk.xiaoi;

/**
 * 安装角色协商（纯逻辑）。
 *
 * <p>多个模块同时集成时，谁都不该「各装一份 hook」——那会双拦截、行为不可预期。
 * 规则只有一条：<b>能连上已有的桥就不装；要装就去抢进程内唯一的位置；非主进程只当客户端</b>。</p>
 *
 * <pre>
 * 不在适配表          → UNSUPPORTED（安全停摆，不 hook）
 * 用户显式关掉了      → DISABLED
 * 8771 已可连         → CLIENT（有人已经在提供能力）
 * 非主进程            → CLIENT（避免多进程各起一个桥）
 * 抢到 owner          → PROVIDER
 * 否则                → CLIENT
 * </pre>
 */
public final class Negotiation {

    /** 集成方在小爱进程里的角色。 */
    public enum Role {
        /** 本模块提供 hook 与能力桥。 */
        PROVIDER,
        /** 已有人在提供：只调用，不安装。 */
        CLIENT,
        /** 当前小爱版本不在映射表里，且未开启手动安装。 */
        UNSUPPORTED,
        /** 用户关掉了能力（配置文件里 enabled/bridge 都关，或宿主显式停用）。 */
        DISABLED
    }

    private Negotiation() {}

    /**
     * 决定角色。
     *
     * @param supported        当前小爱版本是否在映射表里（或已开手动安装）
     * @param enabledByUser    宿主/配置是否允许启用
     * @param bridgeReachable  127.0.0.1:8771 是否已有可用的桥
     * @param ownerClaimed     {@link Owner#claim(String)} 的结果
     * @param mainProcess      当前是否小爱主进程
     */
    public static Role decide(boolean supported, boolean enabledByUser,
                              boolean bridgeReachable, boolean ownerClaimed,
                              boolean mainProcess) {
        if (!supported) return Role.UNSUPPORTED;
        if (!enabledByUser) return Role.DISABLED;
        if (bridgeReachable) return Role.CLIENT;
        if (!mainProcess) return Role.CLIENT;
        return ownerClaimed ? Role.PROVIDER : Role.CLIENT;
    }

    /** 角色是否需要安装 hook。 */
    public static boolean installsHook(Role role) {
        return role == Role.PROVIDER;
    }

    /** 角色是否应该起能力桥。 */
    public static boolean startsBridge(Role role) {
        return role == Role.PROVIDER;
    }
}

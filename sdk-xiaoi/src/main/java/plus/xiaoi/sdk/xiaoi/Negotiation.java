/* SPDX-License-Identifier: Apache-2.0 */
package plus.xiaoi.sdk.xiaoi;

/**
 * 安装角色协商（纯逻辑）。
 *
 * <p>多个模块同时集成时，谁都不该在同一个进程里「各装一份 hook」——那会双拦截、
 * 行为不可预期。规则只有一条：<b>在同一个进程里抢到唯一位置的那个才装 hook</b>。</p>
 *
 * <pre>
 * 不在适配表      → UNSUPPORTED（安全停摆，不 hook）
 * 用户显式关掉了  → DISABLED
 * 抢到 owner      → PROVIDER（装 hook）
 * 没抢到          → CLIENT（别人装，我别重复）
 * </pre>
 *
 * <h2>为什么 hook 与 MCP 分成两个判断</h2>
 *
 * <p>小爱是多进程的（主进程 / {@code :core} / {@code :voice_trigger}），每个进程都会
 * 加载模块、也各自需要自己的 hook——只有本进程装了，本进程发出的请求才会被改写。
 * 所以 {@link #installsHook} 是<b>每进程</b>判断。</p>
 *
 * <p>MCP 正相反：它只该起<b>一个</b>（主进程、8771），别的进程连上就行。
 * 所以 {@link #startsBridge} 单独判断：主进程 + 配置里开了 + 端口没被占。</p>
 *
 * <p>早期版本把「8771 已可连」也算成 CLIENT，那会让非主进程不装 hook——真机日志显示
 * 三个进程都装了 hook 才是正常工作的状态，所以这条规则已改掉。</p>
 */
public final class Negotiation {

    /** 集成方在小爱进程里的角色。 */
    public enum Role {
        /** 本进程的提供者：装 hook。 */
        PROVIDER,
        /** 本进程已有人在提供：不重复安装。 */
        CLIENT,
        /** 当前小爱版本不在映射表里，且未开启手动安装。 */
        UNSUPPORTED,
        /** 用户关掉了能力（配置文件里 enabled 关，或宿主显式停用）。 */
        DISABLED
    }

    private Negotiation() {}

    /**
     * 决定本进程的角色（只影响「装不装 hook」）。
     *
     * @param supported      当前小爱版本是否在映射表里（或已开手动安装）
     * @param enabledByUser  配置里是否启用重定向
     * @param ownerClaimed   {@link Owner#claim(String)} 的结果
     */
    public static Role decide(boolean supported, boolean enabledByUser, boolean ownerClaimed) {
        if (!supported) return Role.UNSUPPORTED;
        if (!enabledByUser) return Role.DISABLED;
        return ownerClaimed ? Role.PROVIDER : Role.CLIENT;
    }

    /** 角色是否需要安装 hook。 */
    public static boolean installsHook(Role role) {
        return role == Role.PROVIDER;
    }

    /**
     * 本进程是否应该起 MCP。
     *
     * <p>与 {@code enabled} 无关：MCP 是诊断通道，重定向坏掉时更需要它。</p>
     *
     * @param bridgeConfigured 配置里开了 MCP 且令牌非空
     * @param mainProcess      是否小爱主进程（多进程各起一个 MCP 会让端口顺延成 8771/8772/…）
     * @param portTaken        8771 是否已被占（同机别的模块/上一次没退干净的实例）
     */
    public static boolean startsBridge(boolean bridgeConfigured, boolean mainProcess,
                                       boolean portTaken) {
        return bridgeConfigured && mainProcess && !portTaken;
    }
}

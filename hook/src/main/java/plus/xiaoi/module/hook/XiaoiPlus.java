/* SPDX-License-Identifier: GPL-3.0 */
package plus.xiaoi.module.hook;

import java.net.InetSocketAddress;
import java.net.Socket;

import io.github.libxposed.api.XposedModule;
import plus.xiaoi.module.core.Contract;
import plus.xiaoi.sdk.xiaoi.Negotiation;
import plus.xiaoi.sdk.xiaoi.Owner;
import plus.xiaoi.sdk.xiaoi.XiaoiConfig;

/**
 * 小爱之内的「装不装、起不起」决策点。
 *
 * <p>把协商需要的真实输入（端口是否被占、是不是主进程、抢没抢到 owner）收在一处，
 * 再交给纯逻辑的 {@link Negotiation} 判断。这样规则本身可以在桌面单测（sdk-xiaoi），
 * 而这里只做「取输入 + 执行」。</p>
 *
 * <p>顺序很重要：<b>先协商、后启动 MCP 服务</b>。反过来的话自己刚起的 MCP 会被「端口已占」探测到，
 * 把自己判成 CLIENT，hook 就永远装不上。</p>
 */
final class XiaoiPlus {

    /** 协商结果。 */
    static final class Result {
        final Negotiation.Role role;
        final boolean installsHook;
        final boolean startsBridge;
        /** 一句话说明（进日志，便于真机排查）。 */
        final String reason;

        Result(Negotiation.Role role, boolean installsHook, boolean startsBridge, String reason) {
            this.role = role;
            this.installsHook = installsHook;
            this.startsBridge = startsBridge;
            this.reason = reason;
        }
    }

    private XiaoiPlus() {}

    /**
     * 协商本进程的角色。
     *
     * @param cfg       当前配置（决定是否启用、MCP 是否配好）
     * @param supported 当前小爱版本已在映射表里（或开了手动安装）
     */
    static Result negotiate(XposedModule module, XiaoiConfig cfg, boolean supported) {
        boolean main = Bridge.isMainProcess();
        boolean portTaken = portTaken(Contract.BRIDGE_PORT);

        boolean bridgeConfigured = cfg.bridgeEnabled && cfg.token.length() > 0;
        boolean bridge = Negotiation.startsBridge(bridgeConfigured, main, portTaken);

        // 只有「要装 hook」的进程才去抢 owner——不装就没必要占位。
        boolean claimed = false;
        Negotiation.Role role = Negotiation.decide(supported, cfg.enabled, true);
        if (role == Negotiation.Role.PROVIDER) {
            claimed = Owner.claim(Contract.MODULE_PACKAGE);
            role = Negotiation.decide(supported, cfg.enabled, claimed);
        }

        String reason;
        switch (role) {
            case UNSUPPORTED:
                reason = "当前小爱版本不在映射表里，不安装";
                break;
            case DISABLED:
                reason = "配置未启用重定向，不安装";
                break;
            case CLIENT:
                reason = "本进程已有提供者（" + Owner.current() + "），不重复安装";
                break;
            default:
                reason = "本进程提供者";
                break;
        }
        if (bridge && role != Negotiation.Role.PROVIDER && !bridgeConfigured) {
            reason += "；MCP 未配置";
        }
        return new Result(role, Negotiation.installsHook(role), bridge, reason);
    }

    /**
     * 端口是否已被监听。
     *
     * <p>只做 TCP 连接，不握手：能连上就说明有人在那儿——不管是上一个没退干净的实例
     * 还是别的模块。带令牌去问 {@code /health} 没必要，因为别的模块的令牌我们不知道。</p>
     */
    static boolean portTaken(int port) {
        Socket s = new Socket();
        try {
            s.connect(new InetSocketAddress("127.0.0.1", port), 300);
            return true;
        } catch (Throwable t) {
            return false;
        } finally {
            try {
                s.close();
            } catch (Throwable ignored) {
            }
        }
    }
}

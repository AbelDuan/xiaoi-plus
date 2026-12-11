/* SPDX-License-Identifier: GPL-3.0 */
package plus.xiaoi.module.hook;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import io.github.libxposed.api.XposedInterface.HookHandle;
import io.github.libxposed.api.XposedModule;
import plus.xiaoi.module.core.config.TargetConfig;

/**
 * 按版本映射表安装 hook。
 *
 * <p>类名与「是否改写」的判断全部来自 Rust 内核（{@link NativeCore}），
 * 这里只负责反射与 hook 注册。</p>
 *
 * <p>设计原则（每条都对应一次真实故障）：</p>
 * <ul>
 *   <li><b>原子安装</b>：三个 getter 必须全部装上才生效。装一半会让请求
 *       一半走新端点一半走旧的，比完全不装更糟。</li>
 *   <li><b>可观测</b>：每次真实改写留下日志。区分「装上了」和「生效了」
 *       是排查这类问题的唯一依据。</li>
 *   <li><b>可撤销</b>：安装失败把已装的全部卸掉，不留半成品。</li>
 * </ul>
 */
final class HookInstaller {

    /** 模型配置对象上的三个 getter；已验证版本里方法名一致，只有类名会变。 */
    private static final String M_BASE_URL = "getBaseUrl";
    private static final String M_API_KEY = "getApiKey";
    private static final String M_MODEL = "getModel";

    /** 每个成员只记一次「生效」日志，避免高频调用刷屏。 */
    private static final AtomicInteger sAppliedMask = new AtomicInteger();

    private HookInstaller() {}

    /**
     * 安装全部三个 hook。
     *
     * @return 成功安装的个数；3 表示完整生效，其余表示已回滚
     */
    static int install(XposedModule module, ClassLoader loader,
                       String versionName, TargetConfig config) {
        if (!NativeCore.available()) {
            log(module, "Rust 内核不可用（" + NativeCore.loadError() + "），不安装");
            return 0;
        }
        if (!NativeCore.safeIsActive(config.enabled, config.baseUrl, config.model)) {
            log(module, "配置未启用或不完整，不安装（保持小爱默认行为）");
            return 0;
        }

        String className = NativeCore.safeClassFor(versionName, NativeCore.SLOT_CONFIG);
        if (className.length() == 0) {
            log(module, "映射表里没有 " + versionName + " 的 CONFIG，不安装");
            return 0;
        }

        Class<?> type;
        try {
            type = Class.forName(className, false, loader);
        } catch (Throwable t) {
            log(module, "找不到配置类 " + className + "（版本映射可能过期）：" + t);
            return 0;
        }

        AtomicBoolean ready = new AtomicBoolean(false);
        List<HookHandle> handles = new ArrayList<HookHandle>();
        try {
            String[] getters = {M_BASE_URL, M_API_KEY, M_MODEL};
            String[] values = {config.baseUrl, config.apiKey, config.model};
            for (int i = 0; i < getters.length; i++) {
                Method m = type.getMethod(getters[i]);
                if (m.getReturnType() != String.class) {
                    throw new IllegalArgumentException(getters[i] + " 返回类型不是 String");
                }
                final int slot = i;
                final String configured = values[i];
                handles.add(module.hook(m).intercept(chain -> {
                    if (!ready.get()) {
                        return chain.proceed();
                    }
                    // 判断交给 Rust：空值 / 暂停态都返回 null，表示「不覆盖」
                    String applied = NativeCore.safeOverride(true, configured);
                    if (applied == null) {
                        return chain.proceed();
                    }
                    noteApplied(module, slot, applied);
                    return applied;
                }));
            }
            // 三个都装好之后才允许改写，保证原子性。
            ready.set(true);
            log(module, "hook 已生效 3/3（配置类 " + className + "，内核 "
                    + NativeCore.version() + "）");
            return 3;
        } catch (Throwable t) {
            for (HookHandle handle : handles) {
                try {
                    handle.unhook();
                } catch (Throwable ignored) {
                    // 卸不掉也不影响：ready 一直是 false，hook 不会改写任何东西
                }
            }
            log(module, "安装失败已回滚（" + handles.size() + " 个已卸载）：" + t);
            return 0;
        }
    }

    /** 首次改写时记一行日志；密钥只记长度，端点只记 host。 */
    private static void noteApplied(XposedModule module, int slot, String value) {
        int bit = 1 << slot;
        int prev = sAppliedMask.getAndUpdate(v -> v | bit);
        if ((prev & bit) != 0) {
            return;
        }
        String name = slot == 0 ? "BASE_URL" : slot == 1 ? "API_KEY" : "MODEL";
        String shown;
        if (slot == 1) {
            shown = "已设置(" + value.length() + " 字符)";
        } else if (slot == 0) {
            shown = hostOf(value);
        } else {
            shown = value;
        }
        log(module, "生效 " + name + " = " + shown);
    }

    /** 只取 scheme://host，不泄露路径与参数。 */
    private static String hostOf(String url) {
        if (url == null || url.length() == 0) return "(空)";
        int scheme = url.indexOf("://");
        int start = scheme >= 0 ? scheme + 3 : 0;
        int end = url.indexOf('/', start);
        return end > 0 ? url.substring(0, start + (end - start)) : url;
    }

    private static void log(XposedModule module, String msg) {
        try {
            module.log(android.util.Log.INFO, "xiaoi+", msg);
        } catch (Throwable ignored) {
        }
    }
}

/* SPDX-License-Identifier: GPL-3.0 */
package plus.xiaoi.module.hook;

import java.io.File;

import plus.xiaoi.sdk.kernel.XiaoiCore;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/**
 * 一次性探针：把小爱 LLM 客户端的方法签名打进日志。
 *
 * <p>为什么需要它：要给 token 计数就必须挂 {@code qm.j}（映射表里的 LlmClient），
 * 但「挂哪个方法、参数类型是什么」只能从真机上看——版本一升级混淆名就变，
 * 猜错参数类型会直接 hook 失败或者更糟（拦到别的方法上）。</p>
 *
 * <p>触发方式：在配置目录放一个 {@code probe-llm} 文件，然后重启小爱。</p>
 * <pre>
 * adb shell 'touch /data/data/com.miui.voiceassist/files/xiaoi-plus/probe-llm'
 * </pre>
 *
 * <p>它只读反射信息（类名/方法名/参数类型），不调用、不改写任何东西。</p>
 */
final class LlmProbe {

    private static final String FLAG = "probe-llm";

    /** 只看名字里带这些词的方法，避免日志被几百个方法冲掉。 */
    private static final String[] KEYWORDS = {
            "completion", "stream", "chat", "request", "response", "usage", "token", "body",
    };

    private LlmProbe() {}

    /** 若存在触发文件则扫一遍并就删掉（避免每次都打）。 */
    static void maybeRun(String versionName, ClassLoader loader, Log2 log) {
        File dir = ConfigFile.dir();
        if (dir == null) return;
        File flag = new File(dir, FLAG);
        if (!flag.isFile()) return;
        //noinspection ResultOfMethodCallIgnored
        flag.delete();

        for (int slot : new int[]{XiaoiCore.SLOT_REQUEST_BUILDER, XiaoiCore.SLOT_LLM_CLIENT}) {
            String className = XiaoiCore.safeClassFor(versionName, slot);
            if (className.length() == 0) {
                log.log("探针：映射表里没有 slot " + slot);
                continue;
            }
            try {
                Class<?> c = Class.forName(className, false, loader);
                log.log("探针：=== " + className + " ===");
                int shown = 0;
                for (Method m : c.getDeclaredMethods()) {
                    if (!matches(m.getName())) continue;
                    if (shown++ > 80) {
                        log.log("探针：  …（更多已省略）");
                        break;
                    }
                    log.log("探针：  " + Modifier.toString(m.getModifiers()) + " "
                            + m.getReturnType().getSimpleName() + " " + m.getName()
                            + "(" + params(m) + ")");
                }
                log.log("探针：  （共 " + c.getDeclaredMethods().length + " 个方法）");
            } catch (Throwable t) {
                log.log("探针：" + className + " 打不开：" + t);
            }
        }
    }

    private static boolean matches(String n) {
        String lower = n.toLowerCase();
        for (String k : KEYWORDS) {
            if (lower.contains(k)) return true;
        }
        return false;
    }

    private static String params(Method m) {
        StringBuilder sb = new StringBuilder();
        Class<?>[] ps = m.getParameterTypes();
        for (int i = 0; i < ps.length; i++) {
            if (i > 0) sb.append(", ");
            sb.append(ps[i].getSimpleName());
        }
        return sb.toString();
    }

    /** 让 {@link XiaoiHookModule} 的 log 能被传进来（它带 logcat 与环形缓冲双写）。 */
    interface Log2 {
        void log(String msg);
    }
}

/* SPDX-License-Identifier: GPL-3.0 */
package plus.xiaoi.module.hook;

import java.lang.reflect.Method;

import io.github.libxposed.api.XposedModule;
import plus.xiaoi.module.core.UsageRecord;
import plus.xiaoi.sdk.kernel.XiaoiCore;

/**
 * token 计数的采集点：挂小爱自己的 usage 处理入口，只读。
 *
 * <p>为什么挂它而不挂 {@code streamCompletion}：后者是 Kotlin suspend 函数
 * （参数里有 {@code Continuation}），拦它要自己处理协程返回，风险高，而且拿到的不是
 * 结构化的 usage。实测 8.2.90 的 {@code qm.i} 里有个
 * {@code access$handleUsage(?, ?, JSONObject, Continuation)}——小爱自己就是把上游响应里
 * 的 {@code usage} 段交给它处理。我们读一眼、记一条、**原样放行**，对小爱完全透明。</p>
 *
 * <p>失败只降级：挂不上就记一行日志，重定向照常工作；用量页显示「本地暂无数据」。
 * 版本升级后方法名可能变，那时这里返回 false，不会影响任何既有功能。</p>
 */
final class UsageHook {

    private UsageHook() {}

    /**
     * 安装采集点（只装一次）。
     *
     * @return 是否挂上
     */
    static boolean install(XposedModule module, ClassLoader loader, String versionName) {
        String className = XiaoiCore.safeClassFor(versionName, XiaoiCore.SLOT_REQUEST_BUILDER);
        if (className.length() == 0) return false;

        Class<?> type;
        try {
            type = Class.forName(className, false, loader);
        } catch (Throwable t) {
            return false;
        }

        Method target = findHandleUsage(type);
        if (target == null) return false;

        // 参数里 JSONObject 的下标按实际签名取，不写死
        final int argIndex = indexOfJsonObject(target);
        if (argIndex < 0) return false;

        try {
            module.hook(target).intercept(chain -> {
                Object result = chain.proceed();
                try {
                    capture(chain.getArg(argIndex));
                } catch (Throwable ignored) {
                    // 记账失败绝不能影响小爱的对话
                }
                return result;
            });
            return true;
        } catch (Throwable t) {
            Bridge.log("用量采集挂载失败（只影响本地统计）：" + t);
            return false;
        }
    }

    /** 找 {@code access$handleUsage} 里带一个 JSONObject 参数的那个重载。 */
    private static Method findHandleUsage(Class<?> type) {
        for (Method m : type.getDeclaredMethods()) {
            if (!"access$handleUsage".equals(m.getName())) continue;
            if (indexOfJsonObject(m) >= 0) return m;
        }
        return null;
    }

    private static int indexOfJsonObject(Method m) {
        Class<?>[] ps = m.getParameterTypes();
        for (int i = 0; i < ps.length; i++) {
            if (ps[i] == org.json.JSONObject.class) return i;
        }
        return -1;
    }

    /** 从 usage 段读一条记录。只读，绝不改入参。 */
    private static void capture(Object arg) {
        if (!(arg instanceof org.json.JSONObject)) return;
        org.json.JSONObject obj = (org.json.JSONObject) arg;
        // 小爱可能直接传 usage，也可能传 {"usage":{...}}——两种都试
        org.json.JSONObject usage = obj.optJSONObject("usage");
        if (usage == null) usage = obj;

        Integer prompt = optInt(usage, "prompt_tokens");
        Integer completion = optInt(usage, "completion_tokens");
        // 两个都没有 → 这不是 usage（可能是别的 JsonObject 走了同名路径），不记
        if (prompt == null && completion == null) return;

        org.json.JSONObject cd = usage.optJSONObject("completion_tokens_details");
        org.json.JSONObject pd = usage.optJSONObject("prompt_tokens_details");

        // 官方模型与第三方走的是同一个 LLM 客户端：按「此刻是否启用第三方」分桶。
        String source = HookInstaller.enabled()
                ? UsageRecord.SRC_LOCAL : UsageRecord.SRC_OFFICIAL;
        UsageStore.record(new UsageRecord(
                source,
                optString(usage, "model"),
                prompt == null ? 0L : prompt.longValue(),
                completion == null ? 0L : completion.longValue(),
                cd == null ? 0L : optLong(cd, "reasoning_tokens"),
                pd == null ? 0L : optLong(pd, "cached_tokens"),
                0d,
                "CNY",
                System.currentTimeMillis()));
    }

    private static Integer optInt(org.json.JSONObject o, String key) {
        if (!o.has(key)) return null;
        int v = o.optInt(key, -1);
        return v < 0 ? null : Integer.valueOf(v);
    }

    private static long optLong(org.json.JSONObject o, String key) {
        return o.has(key) ? Math.max(0L, o.optLong(key, 0L)) : 0L;
    }

    private static String optString(org.json.JSONObject o, String key) {
        String v = o.optString(key, "");
        return v == null ? "" : v;
    }
}

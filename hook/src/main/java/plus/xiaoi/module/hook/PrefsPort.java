/* SPDX-License-Identifier: GPL-3.0 */
package plus.xiaoi.module.hook;

import io.github.libxposed.api.XposedModule;
import plus.xiaoi.module.core.config.ModelPreferences;

/**
 * 配置写入端口（hook 侧）。
 *
 * <p>libxposed API 102 的 {@code getRemotePreferences()} 返回的是标准
 * {@link android.content.SharedPreferences}，<b>类型上可写</b>；但框架的实现
 * 可能是只读代理，{@code edit().commit()} 会抛异常或返回 false。</p>
 *
 * <p>这件事不能靠猜：写类工具（热切模型、改提示词）成不成立完全取决于它。
 * 所以启动时做一次**自检**——写一个哨兵键、读回来、删掉，结果记进
 * {@code /health} 的 {@code prefs=rw|ro} 与 {@code xiaoai_status}。
 * 探不到就如实报 {@code ro}，写类工具据此降级，而不是让调用方看到
 * 「提交成功」但实际没生效。</p>
 *
 * <p>探测键名带 {@code __} 前缀：{@link ModelPreferences#decode} 只读已知键，
 * 就算删除失败也不会污染配置。</p>
 */
final class PrefsPort {

    /** 探测用的键。约定：以 {@code __} 开头的都不是配置项。 */
    private static final String PROBE_KEY = "__xiaoi_probe";

    private final XposedModule module;

    private volatile boolean probed;
    private volatile boolean writable;
    private volatile String error = "未探测";

    PrefsPort(XposedModule module) {
        this.module = module;
    }

    /**
     * 探测一次（幂等）。任何异常都只记结果，不外抛。
     *
     * @return 是否可写
     */
    boolean probe() {
        if (probed) return writable;
        synchronized (this) {
            if (probed) return writable;
            try {
                android.content.SharedPreferences prefs =
                        module.getRemotePreferences(ModelPreferences.GROUP);
                if (prefs == null) {
                    fail("getRemotePreferences 返回 null");
                    return false;
                }
                String sentinel = String.valueOf(System.currentTimeMillis());
                boolean committed = prefs.edit().putString(PROBE_KEY, sentinel).commit();
                if (!committed) {
                    fail("commit() 返回 false（实现是只读代理）");
                    return false;
                }
                String readBack = prefs.getString(PROBE_KEY, null);
                // 收尾：删掉哨兵。失败也不影响判断，键名不会被 decode 读取。
                try {
                    prefs.edit().remove(PROBE_KEY).commit();
                } catch (Throwable ignored) {
                }
                if (!sentinel.equals(readBack)) {
                    fail("写入后读不回（期望 " + sentinel + "，实际 " + readBack + "）");
                    return false;
                }
                writable = true;
                error = "";
                probed = true;
                Bridge.log("配置写入自检：可写（prefs=rw）");
                return true;
            } catch (Throwable t) {
                fail(t.getClass().getSimpleName() + ": " + t.getMessage());
                return false;
            }
        }
    }

    private void fail(String reason) {
        writable = false;
        error = reason == null ? "未知" : reason;
        probed = true;
        Bridge.log("配置写入自检：不可写（prefs=ro，" + error + "）→ 写类工具降级");
    }

    boolean writable() {
        return writable;
    }

    /** 探测失败原因；可写时为空串。 */
    String error() {
        return error;
    }

    /**
     * 写一个配置项。
     *
     * @return 是否成功；未探测/不可写时直接 false，不尝试
     */
    boolean putString(String key, String value) {
        if (!writable()) return false;
        try {
            return module.getRemotePreferences(ModelPreferences.GROUP)
                    .edit().putString(key, value).commit();
        } catch (Throwable t) {
            return false;
        }
    }

    boolean putBoolean(String key, boolean value) {
        if (!writable()) return false;
        try {
            return module.getRemotePreferences(ModelPreferences.GROUP)
                    .edit().putBoolean(key, value).commit();
        } catch (Throwable t) {
            return false;
        }
    }

    boolean putLong(String key, long value) {
        if (!writable()) return false;
        try {
            return module.getRemotePreferences(ModelPreferences.GROUP)
                    .edit().putLong(key, value).commit();
        } catch (Throwable t) {
            return false;
        }
    }
}

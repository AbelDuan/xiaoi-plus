/* SPDX-License-Identifier: GPL-3.0 */
package plus.xiaoi.module.hook;

import android.util.Log;

import java.io.File;
import java.util.Map;

import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.XposedModuleInterface;

import plus.xiaoi.module.core.config.ModelPreferences;
import plus.xiaoi.module.core.config.TargetConfig;

/**
 * 模块入口（libxposed modern API 102）。
 *
 * <p>生命周期：</p>
 * <ol>
 *   <li>{@code onModuleLoaded} —— 框架已注入，记录 API 版本与内核状态</li>
 *   <li>{@code onPackageReady} —— 目标包（小爱）类加载完成，识别版本并安装 hook</li>
 * </ol>
 *
 * <p>版本匹配与改写决策都在 Rust 内核（{@link NativeCore}）；这里只做编排与日志。</p>
 */
public final class XiaoiHookModule extends XposedModule {

    private static final String TAG = "xiaoi+";

    @Override
    public void onModuleLoaded(XposedModuleInterface.ModuleLoadedParam param) {
        // 模块代码运行在小爱进程里，System.loadLibrary 找不到我们的 .so，
        // 必须从模块 APK 里提出来再按绝对路径加载。
        String apk = moduleApkPath();
        File work = workDir();
        boolean ok = NativeCore.load(apk, work);

        String core = ok ? ("ok v" + safeVersion()) : ("unavailable（" + NativeCore.loadError() + "）");
        log(Log.INFO, "模块已加载 api=" + getApiVersion()
                + " framework=" + getFrameworkName() + " " + getFrameworkVersion()
                + " 内核=" + core
                + " 已适配=" + NativeCore.safeSupportedList());
    }

    /** 模块自己的 APK 路径。 */
    private String moduleApkPath() {
        try {
            android.content.pm.ApplicationInfo info = getModuleApplicationInfo();
            return info == null ? "" : info.sourceDir;
        } catch (Throwable t) {
            return "";
        }
    }

    /** 宿主的可写目录（我们是跑在它的进程里，用它自己的缓存目录最省事）。 */
    private File workDir() {
        try {
            Class<?> at = Class.forName("android.app.ActivityThread");
            Object app = at.getMethod("currentApplication").invoke(null);
            if (app instanceof android.content.Context) {
                return ((android.content.Context) app).getCodeCacheDir();
            }
        } catch (Throwable ignored) {
        }
        return new File("/data/local/tmp");
    }

    private String safeVersion() {
        try {
            return NativeCore.version();
        } catch (Throwable t) {
            return "?";
        }
    }

    @Override
    public void onPackageReady(XposedModuleInterface.PackageReadyParam param) {
        if (!ConfigScope.DEFAULT_TARGET.equals(param.getPackageName())) return;

        try {
            if (!NativeCore.available()) {
                log(Log.WARN, "Rust 内核不可用，保持小爱默认行为");
                return;
            }

            Map<String, ?> fields = getRemotePreferences(ModelPreferences.GROUP).getAll();
            TargetConfig config = ModelPreferences.decode(fields);

            // 能力桥独立于模型重定向：先起桥，让「重定向坏掉」时仍有诊断通道。
            // 这里的失败绝不影响后续 hook 安装。
            try {
                Bridge.ensureStarted(this, config);
            } catch (Throwable t) {
                log(Log.WARN, "能力桥启动异常（已忽略）：" + t);
            }

            if (!NativeCore.safeIsActive(config.enabled, config.baseUrl, config.model)) {
                log(Log.INFO, "配置未启用或不完整，保持默认行为");
                return;
            }

            // 配置里记录的是保存时的版本与 APK 路径。小爱升级后这两项对不上，
            // 说明映射可能已过期，默认必须拒绝而不是拿旧映射硬套。
            //
            // 例外是用户显式打开的手动模式（FORCE_UNSUPPORTED）：那时用最新一条已适配
            // 的映射去尝试——小版本升级常常不改混淆名（8.2.90 就是），名字真变了的话
            // 各槽位会各自失败并逐条记日志，不会乱 hook。
            String apk = param.getApplicationInfo().sourceDir;
            Object savedVersion = fields.get(ModelPreferences.TARGET_VERSION);
            boolean force = Boolean.TRUE.equals(fields.get(ModelPreferences.FORCE_UNSUPPORTED));

            String version = savedVersion instanceof String
                    ? NativeCore.safeEnsureVersion((String) savedVersion) : "";
            if (version.length() == 0 && force) {
                version = NativeCore.safeNewestVersion();
                if (version.length() > 0) {
                    log(Log.WARN, "目标版本 " + savedVersion + " 未适配，手动模式：按 "
                            + version + " 的映射尝试");
                }
            }
            if (version.length() == 0) {
                log(Log.WARN, "目标版本未知（期望 " + savedVersion
                        + "），请重开设置页确认版本后重新保存；"
                        + "如要强制尝试，在设置页打开「未适配版本手动安装」");
                return;
            }

            boolean apkOk = apk != null && apk.equals(fields.get(ModelPreferences.TARGET_APK));
            if (!apkOk && !force) {
                log(Log.WARN, "APK 已更新（期望 " + fields.get(ModelPreferences.TARGET_APK)
                        + "，实际 " + apk + "），请重开设置页确认版本后重新保存");
                return;
            }
            if (!apkOk) {
                log(Log.WARN, "APK 与保存时不符，手动模式继续尝试（映射可能已过期）");
            }

            log(Log.INFO, "目标版本 " + version + "，开始安装"
                    + (force && !NativeCore.safeIsSupported(version) ? "（手动模式）" : ""));
            HookInstaller.install(this, param.getClassLoader(), version, config);
        } catch (Throwable t) {
            // 任何异常都不能抛回小爱
            log(Log.WARN, "hook 流程异常，保持默认行为：" + t);
        }
    }

    private void log(int priority, String msg) {
        plus.xiaoi.module.hook.bridge.BridgeLog.record(
                priority >= Log.WARN ? "W" : "I", msg);
        try {
            log(priority, TAG, msg);
        } catch (Throwable ignored) {
        }
    }
}

/* SPDX-License-Identifier: GPL-3.0 */
package plus.xiaoi.module.hook;

import android.util.Log;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.XposedModuleInterface;

import plus.xiaoi.module.core.version.XiaoiVersion;

/**
 * 模块入口（libxposed 现代化 API，API 102）。
 *
 * <p>骨架阶段只做三件事：确认被加载、识别目标版本、打印映射表。
 * 真正的 hook 安装留给下一步。</p>
 *
 * <p>与 legacy API 的差异：</p>
 * <ul>
 *   <li>入口不再是 {@code IXposedHookLoadPackage}，而是继承 {@link XposedModule}</li>
 *   <li>声明文件从 {@code assets/xposed_init} 改为
 *       {@code META-INF/xposed/java_init.list}</li>
 *   <li>模块元数据从 {@code AndroidManifest} 的 {@code <meta-data>} 改为
 *       {@code META-INF/xposed/module.prop}</li>
 * </ul>
 */
public final class XiaoiHookModule extends XposedModule {

    private static final String TAG = "[xiaoi+] ";

    @Override
    public void onModuleLoaded(XposedModuleInterface.ModuleLoadedParam param) {
        // 注意：API 文档要求不要在这里做初始化，init 之前框架还在装配。
        logI("模块已加载 api=" + getApiVersion()
                + " framework=" + getFrameworkName() + " " + getFrameworkVersion());
    }

    @Override
    public void onPackageLoaded(XposedModuleInterface.PackageLoadedParam param) {
        String pkg = param.getPackageName();
        if (!ConfigScope.DEFAULT_TARGET.equals(pkg)) return;

        logI("目标包已加载: " + pkg);

        String version = resolveTargetVersion(param);
        logI("小爱版本: " + (version.length() == 0 ? "未知" : version)
                + " 已适配=" + XiaoiVersion.isSupported(version)
                + " 支持列表=" + XiaoiVersion.supportedList());

        XiaoiVersion.Profile profile = XiaoiVersion.match(version);
        if (profile == null) {
            XiaoiVersion.Profile guess = XiaoiVersion.matchMajorMinor(version);
            if (guess != null) {
                logI("宽松匹配到 " + guess.versionName + "（未验证，仅作提示）");
            } else {
                logI("该版本未适配，hook 不会安装");
            }
            return;
        }

        logI("命中映射表: " + profile.versionName + " → " + profile.verified);
        for (XiaoiVersion.Slot slot : XiaoiVersion.Slot.values()) {
            logI("  " + slot.name() + " = " + profile.nameOf(slot));
        }

        // TODO 下一步：按 profile 解析 Class，安装 hook。
    }

    /**
     * 读取目标 App 的 versionName。
     *
     * <p>{@code ApplicationInfo#versionName} 在高版本 SDK 才稳定，
     * 这里用反射读取，避免绑定具体 API 级别。</p>
     */
    private String resolveTargetVersion(XposedModuleInterface.PackageLoadedParam param) {
        try {
            Object info = param.getApplicationInfo();
            if (info == null) return "";
            Object v = info.getClass().getField("versionName").get(info);
            return v == null ? "" : String.valueOf(v);
        } catch (Throwable t) {
            // 拿不到版本不影响主流程，让上层按「未适配」处理
            return "";
        }
    }

    private void logI(String msg) {
        try {
            log(Log.INFO, TAG, msg);
        } catch (Throwable ignored) {
            // 日志失败绝不能影响宿主
        }
    }
}

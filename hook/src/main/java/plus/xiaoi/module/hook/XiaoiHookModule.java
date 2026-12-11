/* SPDX-License-Identifier: GPL-3.0 */
package plus.xiaoi.module.hook;

import android.util.Log;
import java.util.Map;
import io.github.libxposed.api.XposedModule;
import plus.xiaoi.module.core.config.ModelPreferences;
import plus.xiaoi.module.core.config.TargetConfig;
import plus.xiaoi.module.core.version.XiaoiVersion;

public final class XiaoiHookModule extends XposedModule {
    @Override
    public void onPackageReady(PackageReadyParam param) {
        if (!ConfigScope.DEFAULT_TARGET.equals(param.getPackageName())) return;
        try {
            Map<String, ?> fields = getRemotePreferences(ModelPreferences.GROUP).getAll();
            TargetConfig config = ModelPreferences.decode(fields);
            if (!config.active()) {
                log(Log.INFO, "xiaoi+", "配置未启用或不完整，保持默认行为");
                return;
            }
            // The settings app resolved PackageInfo when saving. Never reuse that version after an APK update.
            String apk = param.getApplicationInfo().sourceDir;
            Object version = fields.get(ModelPreferences.TARGET_VERSION);
            XiaoiVersion.Profile profile = version instanceof String ? XiaoiVersion.match((String) version) : null;
            if (profile == null || apk == null || !apk.equals(fields.get(ModelPreferences.TARGET_APK))) {
                log(Log.WARN, "xiaoi+", "目标版本未知或已更新，请检查版本并重新保存配置");
                return;
            }
            // install 内部已记录安装/回滚细节，这里不再重复打日志。
            HookInstaller.install(this, param.getClassLoader(), profile, config);
        } catch (RuntimeException | LinkageError failure) {
            log(Log.WARN, "xiaoi+", "框架或配置不可用，保持默认行为");
        }
    }
}

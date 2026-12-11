/* SPDX-License-Identifier: GPL-3.0 */
package plus.xiaoi.module

import android.app.Application
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.libxposed.service.XposedService
import io.github.libxposed.service.XposedServiceHelper
import plus.xiaoi.module.core.config.ModelPreferences
import plus.xiaoi.module.hook.NativeCore

class ModuleApplication : Application(), XposedServiceHelper.OnServiceListener {
    var preferences by mutableStateOf<SharedPreferences?>(null)
        private set
    private val main = Handler(Looper.getMainLooper())
    private var current: XposedService? = null

    override fun onCreate() {
        super.onCreate()
        // 设置页 / debug 广播运行在模块自己的进程里，也要读版本表做校验。
        // 不加载内核时 safeIsSupported 恒为 false，会导致连保存都被拒绝。
        NativeCore.load(applicationInfo.sourceDir, codeCacheDir)
        XposedServiceHelper.registerListener(this)
    }

    override fun onServiceBind(service: XposedService) {
        main.post {
            current = service
            val prefs = runCatching { service.getRemotePreferences(ModelPreferences.GROUP) }.getOrNull()
            preferences = prefs
            // 写 relay 跟着配置服务一起上线：hook 侧的写类工具靠它落盘。
            if (prefs != null) {
                runCatching { ConfigRelay.ensureStarted(prefs) }
            }
        }
    }

    override fun onServiceDied(service: XposedService) {
        main.post {
            if (current === service) {
                current = null
                preferences = null
                runCatching { ConfigRelay.stop() }
            }
        }
    }
}

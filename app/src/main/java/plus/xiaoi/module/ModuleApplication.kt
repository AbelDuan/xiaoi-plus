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

class ModuleApplication : Application(), XposedServiceHelper.OnServiceListener {
    var preferences by mutableStateOf<SharedPreferences?>(null)
        private set
    private val main = Handler(Looper.getMainLooper())
    private var current: XposedService? = null

    override fun onCreate() {
        super.onCreate()
        XposedServiceHelper.registerListener(this)
    }

    override fun onServiceBind(service: XposedService) {
        main.post {
            current = service
            preferences = runCatching { service.getRemotePreferences(ModelPreferences.GROUP) }.getOrNull()
        }
    }

    override fun onServiceDied(service: XposedService) {
        main.post {
            if (current === service) {
                current = null
                preferences = null
            }
        }
    }
}

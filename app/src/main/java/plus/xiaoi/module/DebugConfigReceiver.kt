/* SPDX-License-Identifier: GPL-3.0 */
package plus.xiaoi.module

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import plus.xiaoi.module.core.config.ModelPreferences
import plus.xiaoi.module.hook.NativeCore

/**
 * 仅调试用的配置写入通道。
 *
 * 为什么存在：Compose 输入框在自动化环境里拿不到输入连接（mServedView 一直是 null），
 * 无法用 adb 输入文本。为了能在不碰 UI 的情况下验证 hook 链路，提供一个广播入口。
 *
 * 安全边界：只在 debug 构建注册（见 AndroidManifest 的 debug overlay），
 * 正式版不存在。写入内容与设置页完全一致，走同一份 RemotePreferences。
 */
class DebugConfigReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as? ModuleApplication
        val prefs = app?.preferences
        if (prefs == null) {
            Log.w(TAG, "配置服务未连接，无法写入")
            return
        }

        val enabled = intent.getBooleanExtra("enabled", true)
        val baseUrl = intent.getStringExtra("baseUrl").orEmpty()
        val apiKey = intent.getStringExtra("apiKey").orEmpty()
        val model = intent.getStringExtra("model").orEmpty()
        val marker = intent.getBooleanExtra("marker", false)
        val promptText = intent.getStringExtra("promptText").orEmpty()
        val promptMode = intent.getStringExtra("promptMode") ?: "append"
        val bridge = intent.getBooleanExtra("bridge", false)
        val force = intent.getBooleanExtra("force", false)
        val token = intent.getStringExtra("token").orEmpty()

        val result = runCatching {
            val edit = prefs.edit()
            if (enabled) {
                val info = context.packageManager
                    .getPackageInfo(
                        plus.xiaoi.module.core.config.ConfigProvider.Scope.DEFAULT_TARGET, 0,
                    )
                require(NativeCore.safeIsSupported(info.versionName) || force) {
                    "小爱版本 ${info.versionName} 未适配（加 --ez force true 可强制）"
                }
                edit.putString(ModelPreferences.TARGET_VERSION, info.versionName)
                edit.putString(
                    ModelPreferences.TARGET_APK,
                    requireNotNull(info.applicationInfo).sourceDir,
                )
            }
            check(
                edit.putBoolean(ModelPreferences.ENABLED, enabled)
                    .putString(ModelPreferences.BASE_URL, baseUrl)
                    .putString(ModelPreferences.MODEL, model)
                    .putString(ModelPreferences.API_KEY, apiKey)
                    .putBoolean(ModelPreferences.MARKER, marker)
                    .putString(ModelPreferences.PROMPT_TEXT, promptText)
                    .putString(ModelPreferences.PROMPT_MODE, promptMode)
                    .putBoolean(ModelPreferences.BRIDGE, bridge)
                    .putString(ModelPreferences.TOKEN, token)
                    .putBoolean(ModelPreferences.FORCE_UNSUPPORTED, force)
                    .putLong(ModelPreferences.REV, System.currentTimeMillis())
                    .commit()
            ) { "commit 失败" }
        }
        val summary = "已写入：enabled=$enabled model=$model marker=$marker " +
            "prompt=${promptText.length}字 bridge=$bridge token=${token.length}位"
        Log.i(TAG, if (result.isSuccess) summary else "写入失败：${result.exceptionOrNull()?.message}")
    }

    private companion object {
        const val TAG = "xiaoi+-debug"
    }
}

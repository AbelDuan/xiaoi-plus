/* SPDX-License-Identifier: GPL-3.0 */
package plus.xiaoi.module

import android.content.SharedPreferences
import plus.xiaoi.module.core.Contract
import plus.xiaoi.module.core.config.ModelPreferences
import plus.xiaoi.module.hook.bridge.ConfigWrite
import plus.xiaoi.module.hook.bridge.RelayServer

/**
 * App 进程里的写 relay（127.0.0.1:8772）。
 *
 * <p>存在的唯一理由：hook 侧拿到的 `RemotePreferences` 是只读代理
 * （实测 `UnsupportedOperationException: Read only implementation`），
 * 只有 App 进程能通过 `XposedService` 真正写配置。所以能力桥遇到写操作时转调这里。</p>
 *
 * <p>三条边界：</p>
 * <ul>
 *   <li><b>只接受白名单键</b>（模型 / 标识 / 提示词）；端点、密钥、开关、令牌一律拒绝</li>
 *   <li><b>令牌每次现读 prefs</b>：用户轮换令牌后立即生效，不留旧值</li>
 *   <li><b>进程内单例</b>：重复绑定只会有一个监听者</li>
 * </ul>
 *
 * <p>不保活：App 进程被系统回收后 relay 就没了，写操作会如实报
 * `APP_NOT_RUNNING`。打开一次设置页即可恢复。</p>
 */
object ConfigRelay {

    private var server: RelayServer? = null

    /** 幂等启动。prefs 可用时调用。 */
    @Synchronized
    fun ensureStarted(prefs: SharedPreferences) {
        if (server?.running() == true) return
        val s = RelayServer(
            { ops -> apply(prefs, ops) },
            { prefs.getString(ModelPreferences.TOKEN, "").orEmpty() },
            Contract.RELAY_PORT,
        )
        val port = s.start()
        server = if (port > 0) s else null
    }

    @Synchronized
    fun stop() {
        server?.stop()
        server = null
    }

    /** 当前端口；未运行返回 0。 */
    fun port(): Int = server?.port() ?: 0

    /**
     * 真正落盘。
     *
     * 顺序固定：先写各项，最后写 `cfg_rev`。rev 变了设置页才会认为「有更新」，
     * 所以它必须是最后一步，而不是中间某一步。
     */
    private fun apply(prefs: SharedPreferences, ops: List<ConfigWrite.Op>): String? {
        val edit = prefs.edit()
        for (op in ops) {
            when (op.key) {
                ConfigWrite.K_MODEL -> edit.putString(ModelPreferences.MODEL, op.stringValue)
                ConfigWrite.K_MARKER -> edit.putBoolean(ModelPreferences.MARKER, op.boolValue)
                ConfigWrite.K_PROMPT_TEXT ->
                    edit.putString(ModelPreferences.PROMPT_TEXT, op.stringValue)
                ConfigWrite.K_PROMPT_MODE ->
                    edit.putString(ModelPreferences.PROMPT_MODE, op.stringValue)
                else -> return "不支持的键：${op.key}"
            }
        }
        edit.putLong(ModelPreferences.REV, System.currentTimeMillis())
        return if (edit.commit()) null else "写配置服务失败（commit 返回 false）"
    }
}

/* SPDX-License-Identifier: GPL-3.0 */
package plus.xiaoi.module

import android.util.Log
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * 端点预检。
 *
 * 目的不是「验证密钥对不对」（那需要真实请求和额度），而是排除
 * 「域名写错 / 服务没起 / 被墙」这类会让小爱直接变砖的低级错误。
 *
 * 判据刻意宽松：只要 TCP 连得上、且不是明显的 404/5xx 就放行。
 * 很多 OpenAI 兼容端点对 HEAD 返回 405，这不是错误。
 */
internal object EndpointProbe {

    private const val TAG = "xiaoi+-probe"
    private const val CONNECT_MS = 4000
    private const val READ_MS = 4000

    sealed interface Result {
        data object Ok : Result
        data class Fail(val reason: String) : Result
    }

    /** 探测 baseUrl 是否可达。阻塞，必须放到 IO 线程。 */
    fun check(baseUrl: String): Result {
        val url = runCatching { URL(baseUrl) }.getOrNull()
            ?: return Result.Fail("端点格式无法解析")

        var conn: HttpURLConnection? = null
        return try {
            // 用 /models 探测：OpenAI 兼容端点普遍支持，且不消耗额度。
            val probe = URL(url, url.path.trimEnd('/') + "/models").toString()
            conn = (URL(probe).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_MS
                readTimeout = READ_MS
                instanceFollowRedirects = false
            }
            val code = conn.responseCode
            when {
                // 200 = 通且鉴权通过；401/403 = 通但密钥不对（仍算可达，让用户自己判断）
                code in 200..299 -> Result.Ok
                code == 401 || code == 403 -> Result.Ok
                code == 404 -> Result.Fail("端点存在但没有 /models 接口，请确认填的是 OpenAI 兼容地址")
                code == 405 -> Result.Ok
                code >= 500 -> Result.Fail("端点返回 $code，服务可能未就绪")
                else -> Result.Fail("端点返回 HTTP $code")
            }
        } catch (e: IOException) {
            // 连不上是最常见也最危险的失败：小爱会全程无法对话。
            Result.Fail("连不上端点：${e.javaClass.simpleName}")
        } catch (e: Throwable) {
            Result.Fail("探测失败：${e.javaClass.simpleName}")
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    fun log(msg: String) {
        Log.i(TAG, msg)
    }
}

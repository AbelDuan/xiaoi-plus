/* SPDX-License-Identifier: GPL-3.0 */
package plus.xiaoi.module.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * GitHub 头像的本地缓存（不引图片库）。
 *
 * <p>为什么手写：只为一张头像引 Coil/Glide 会让 APK 涨几百 KB，而这个项目一直是零图片库。
 * 需要的其实只有三步：下载 → 解码 → 落盘；下次先读盘，断网也有图。</p>
 *
 * <p>缓存位置：[Context.getCacheDir]/avatars/&lt;key&gt;.png。放 cacheDir 是因为它是可丢弃
 * 的派生数据——系统清缓存后重新下载即可。</p>
 */
internal object AvatarCache {

    /** 单张头像上限：GitHub 头像最大 460px，1MB 足够；超过视为异常响应不落盘。 */
    private const val MAX_BYTES = 1024 * 1024

    private const val CONNECT_TIMEOUT_MS = 5000
    private const val READ_TIMEOUT_MS = 8000

    /**
     * 取头像（阻塞，调用方必须在 IO 线程）。
     *
     * 顺序：内存/磁盘缓存 → 下载（成功后写缓存）→ 失败返回 null（界面回落首字母圆标）。
     */
    fun load(context: Context, key: String, url: String): Bitmap? {
        val dir = File(context.cacheDir, "avatars")
        val file = File(dir, safeName(key) + ".png")

        // ① 磁盘缓存：有就先用，不联网
        if (file.isFile && file.length() > 0) {
            BitmapFactory.decodeFile(file.absolutePath)?.let { return it }
            // 文件损坏：删掉重新下
            //noinspection ResultOfMethodCallIgnored
            file.delete()
        }

        // ② 下载（HttpURLConnection 默认跟随 https 重定向：github.com/<user>.png →
        //    avatars.githubusercontent.com/...）
        val data = download(url) ?: return null
        val bitmap = BitmapFactory.decodeByteArray(data, 0, data.size) ?: return null

        // ③ 写缓存（先写临时文件再改名，避免半截文件被下次读到）
        runCatching {
            if (!dir.isDirectory()) dir.mkdirs()
            val tmp = File(dir, safeName(key) + ".tmp")
            tmp.writeBytes(data)
            if (file.exists()) file.delete()
            tmp.renameTo(file)
        }
        return bitmap
    }

    private fun download(url: String): ByteArray? {
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(url).openConnection() as? HttpURLConnection) ?: return null
            conn.connectTimeout = CONNECT_TIMEOUT_MS
            conn.readTimeout = READ_TIMEOUT_MS
            conn.instanceFollowRedirects = true
            conn.setRequestProperty("User-Agent", "xiaoi-plus")
            val code = conn.responseCode
            if (code != 200) return null
            val input = conn.inputStream
            input.use { stream ->
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(4096)
                var total = 0
                while (true) {
                    val n = stream.read(buf)
                    if (n <= 0) break
                    total += n
                    if (total > MAX_BYTES) return null
                    out.write(buf, 0, n)
                }
                return out.toByteArray()
            }
        } catch (t: Throwable) {
            return null
        } finally {
            try {
                conn?.disconnect()
            } catch (_: Throwable) {
            }
        }
    }

    private fun safeName(key: String): String =
        key.replace(Regex("[^A-Za-z0-9._-]"), "_")
}

/* SPDX-License-Identifier: GPL-3.0 */
package plus.xiaoi.module

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * 需要 root 的系统动作（目前只有「重启超级小爱」= 杀掉小爱进程）。
 *
 * ## 安全约束（这段代码能拿到 root，所以每一条都是硬规则）
 *
 * 1. **只执行白名单里的固定命令**。外部只能传「包名」，而包名先过正则
 *    `[A-Za-z0-9._]{3,120}`，绝不把任意字符串拼进 shell——不存在 `; rm -rf` 这类注入面。
 * 2. **一次动作只起一条 su**。`su` 每次调用都可能弹一次授权框；把「杀进程 + 复核」写成
 *    同一条命令，用户只被打断一次。
 * 3. **不保留常驻 root shell**、不改系统分区、不写 `/data/adb`、不动 root 管理器配置。
 *    动作结束进程即销毁（超时用 `destroyForcibly`）。
 * 4. **不改别人的数据**。`am force-stop` 只停进程，不卸载、不清数据。
 * 5. **失败要说清楚**。拿到 `uid=0` 才算授权成功；杀完再用 `pidof` 复核，没杀掉就是失败，
 *    不假装成功。
 * 6. **给用户确认**（在 UI 层）：杀小爱会中断正在进行的语音会话，必须先弹确认框。
 *
 * ## 两个实现细节
 * - `su` 第一次调用会弹管理器授权框，用户可能要想几秒 → 单次 8s、整体 20s 预算。
 * - **先读流、再等退出**：只 waitFor 不读，stdout 缓冲写满会互锁，表现为永久卡住。
 */
object RootShell {

    sealed interface State {
        data object Checking : State
        data class Granted(val who: String) : State
        data class Denied(val reason: String) : State
    }

    /** 一条命令的结果。`code = -1` 超时，`-2` 参数被拒。 */
    data class Result(val code: Int, val output: String) {
        val ok: Boolean get() = code == 0
    }

    private const val CMD_TIMEOUT_MS = 8_000L
    private const val CHECK_BUDGET_MS = 20_000L

    /** 包名白名单：只允许 Android 合法包名字符，长度有上界。 */
    private val PACKAGE = Regex("^[A-Za-z0-9._]{3,120}$")

    /**
     * su 的常见位置。有的设备（KernelSU + susfs）只对白名单应用注入 `su`，
     * 普通应用连文件都看不见，所以要把常见落点都试一遍。
     */
    private val SU_CANDIDATES = listOf(
        "su",
        "/system/bin/su",
        "/debug_ramdisk/su",
        "/sbin/su",
        "/system/xbin/su",
        "/su/bin/su",
        "/data/adb/ksu/bin/su",
    )

    /** 探一次 root：`su -c id` 拿到 `uid=0` 才算数。 */
    suspend fun check(budgetMs: Long = CHECK_BUDGET_MS): State = withContext(Dispatchers.IO) {
        val deadline = System.currentTimeMillis() + budgetMs
        var lastError = ""
        for (candidate in SU_CANDIDATES) {
            val left = deadline - System.currentTimeMillis()
            if (left <= 0) break
            val r = run(candidate, "id", minOf(CMD_TIMEOUT_MS, left)) ?: continue
            when {
                // 命令起来了但没在超时内结束：多半是授权框没人点，别再挨个重试（会连环弹框）
                r.code == -1 -> return@withContext State.Denied(
                    "等待 root 授权超时：请在弹出的授权框里点「允许」（${r.output.ifEmpty { "无输出" }}）",
                )
                r.code == 0 && r.output.contains("uid=0") ->
                    return@withContext State.Granted(r.output.lineSequence().first())
                else -> lastError = "$candidate：${r.output.ifEmpty { "exit=${r.code}" }}"
            }
        }
        State.Denied(
            if (lastError.isEmpty()) "没有可用的 su（设备未 root，或 root 管理器把 su 隐藏了）"
            else "拿不到 root：$lastError",
        )
    }

    /**
     * 杀掉一个应用的进程（`am force-stop` 的等价物），并在同一条 su 里复核。
     *
     * 只接受合法包名；命令是固定模板，包名不合法直接拒绝执行（`code = -2`）。
     */
    suspend fun restartPackage(pkg: String, timeoutMs: Long = 15_000L): Result =
        withContext(Dispatchers.IO) {
            if (!PACKAGE.matches(pkg)) return@withContext Result(-2, "包名不合法，拒绝执行")

            // 一条命令做完三件事：停进程 → 等半秒让内核回收 → 复核。pidof 无输出才算真杀掉。
            val cmd = "am force-stop $pkg; sleep 0.5; if pidof $pkg >/dev/null 2>&1; then echo ALIVE; else echo KILLED; fi"

            var lastError = ""
            val deadline = System.currentTimeMillis() + timeoutMs
            for (candidate in SU_CANDIDATES) {
                val left = deadline - System.currentTimeMillis()
                if (left <= 0) break
                val r = run(candidate, cmd, minOf(CMD_TIMEOUT_MS, left)) ?: continue
                when {
                    r.code == -1 -> return@withContext Result(-1, "等待 root 授权超时")
                    r.code != 0 -> lastError = r.output.ifEmpty { "exit=${r.code}" }
                    r.output.contains("KILLED") -> return@withContext Result(0, "KILLED")
                    // 进程还在：可能被系统看门狗立刻拉起（小爱有常驻服务），如实上报
                    else -> return@withContext Result(1, r.output.ifEmpty { "ALIVE" })
                }
            }
            Result(2, if (lastError.isEmpty()) "没有可用的 su" else lastError)
        }

    /** 起 `<su> -c <cmd>`；返回 null 表示这个路径起不来（不存在 / 被隐藏 / 无执行权）。 */
    private fun run(su: String, cmd: String, timeoutMs: Long): Result? {
        val process = try {
            ProcessBuilder(su, "-c", cmd).redirectErrorStream(true).start()
        } catch (_: IOException) {
            return null
        }

        // 后台把输出读干净，主调线程只负责等超时——顺序反了就会互锁。
        val buf = StringBuffer()
        val reader = Thread {
            runCatching {
                process.inputStream.bufferedReader().forEachLine { buf.appendLine(it) }
            }
        }.apply {
            isDaemon = true
            start()
        }

        val finished = runCatching {
            process.waitFor(timeoutMs, TimeUnit.MILLISECONDS)
        }.getOrDefault(false)
        if (!finished) {
            process.destroyForcibly()
            reader.join(500)
            return Result(-1, buf.toString().trim())
        }
        reader.join(500)
        return Result(process.exitValue(), buf.toString().trim())
    }

    /** 认识的 root 管理器包名 → 展示名，用来给出「去哪儿授权」的具体指引。 */
    private val MANAGERS = listOf(
        "com.rifsxd.ksunext" to "KernelSU Next",
        "me.weishu.kernelsu" to "KernelSU",
        "com.topjohnwu.magisk" to "Magisk",
        "io.github.vvb2060.magisk" to "Magisk Alpha",
        "me.bmax.apatch" to "APatch",
    )

    /** 找出设备上装了哪个 root 管理器；找不到返回 null。 */
    fun manager(context: android.content.Context): String? =
        MANAGERS.firstNotNullOfOrNull { (pkg, name) ->
            val found = runCatching { context.packageManager.getPackageInfo(pkg, 0) }.isSuccess
            if (found) name else null
        }
}

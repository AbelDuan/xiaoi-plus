/* SPDX-License-Identifier: GPL-3.0 */
package plus.xiaoi.module.hook;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

import plus.xiaoi.module.core.Contract;

/**
 * 记忆文件的读与原子写（Android 侧 I/O）。
 *
 * <p>路径：{@code <小爱 filesDir>/memory/MEMORY.md} 与 {@code outline.md}。
 * 我们跑在小爱进程里，用的是<b>小爱自己的</b>目录，所以同 uid 可读写——
 * 这也是记忆工具能落地而配置写不能的原因（配置走 RemotePreferences，是只读代理）。</p>
 *
 * <p>{@link #write} 必须原子：小爱随时可能在读这份记忆，绝不能让它读到半个文件。
 * 先写同目录临时文件再 rename，失败退化为覆盖写。</p>
 */
final class MemoryFiles {

    private static final String DIR = "memory";

    private MemoryFiles() {}

    /** 记忆目录；拿不到宿主 Context 时返回 null。 */
    static File dir() {
        try {
            Class<?> at = Class.forName("android.app.ActivityThread");
            Object app = at.getMethod("currentApplication").invoke(null);
            if (!(app instanceof android.content.Context)) return null;
            return new File(((android.content.Context) app).getFilesDir(), DIR);
        } catch (Throwable t) {
            return null;
        }
    }

    /** 文件对象；目录不可用返回 null。 */
    static File file(String name) {
        File d = dir();
        return d == null ? null : new File(d, name);
    }

    /** 读全文；文件不存在或读失败返回空串。 */
    static String read(String name) {
        File f = file(name);
        if (f == null || !f.isFile()) return "";
        InputStream in = null;
        try {
            in = new FileInputStream(f);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } catch (Throwable t) {
            return "";
        } finally {
            closeQuietly(in);
        }
    }

    /**
     * 原子写回。
     *
     * @return 失败原因；成功返回 null
     */
    static String write(String name, String content) {
        File f = file(name);
        if (f == null) return "小爱记忆目录不可用";
        if (content == null) return "内容为空";

        int bytes = content.getBytes(StandardCharsets.UTF_8).length;
        if (bytes > Contract.MEMORY_FILE_MAX_BYTES) {
            return "写入后 " + bytes + " 字节，超过上限 " + Contract.MEMORY_FILE_MAX_BYTES;
        }

        File dir = f.getParentFile();
        if (dir != null && !dir.isDirectory() && !dir.mkdirs()) {
            return "无法创建目录 " + dir;
        }
        File tmp = new File(dir, f.getName() + ".tmp-xiaoi");
        try {
            OutputStream out = new FileOutputStream(tmp);
            try {
                out.write(content.getBytes(StandardCharsets.UTF_8));
                out.flush();
            } finally {
                closeQuietly(out);
            }
            if (!tmp.renameTo(f)) {
                // rename 失败（极少见）：退化为覆盖写，至少保证内容正确
                OutputStream fallback = new FileOutputStream(f);
                try {
                    fallback.write(content.getBytes(StandardCharsets.UTF_8));
                    fallback.flush();
                } finally {
                    closeQuietly(fallback);
                }
                //noinspection ResultOfMethodCallIgnored
                tmp.delete();
            }
            return null;
        } catch (Throwable t) {
            return t.getClass().getSimpleName() + ": " + t.getMessage();
        }
    }

    private static void closeQuietly(java.io.Closeable c) {
        if (c == null) return;
        try {
            c.close();
        } catch (Throwable ignored) {
        }
    }
}

/* SPDX-License-Identifier: GPL-3.0 */
package plus.xiaoi.module.hook;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

import plus.xiaoi.module.hook.bridge.InboundRegistration;

/**
 * 把小爱的「个人 MCP 服务」配置指向我们（Android 侧 I/O）。
 *
 * <p>文件：{@code <小爱 filesDir>/mcp/mcp_servers.json}。我们跑在小爱进程里，
 * 用的是<b>小爱自己的</b> filesDir，所以有写权限；设置页进程（我们自己的 uid）
 * 写不了这里——这也是注册必须发生在 hook 侧的原因。</p>
 *
 * <p>合并规则在 {@link InboundRegistration}（纯逻辑，已单测）。这里只做
 * 读、备份、原子写。坏 JSON / 目录不可用时一律不动原文件。</p>
 */
final class McpServerConfig {

    private static final String DIR = "mcp";
    private static final String FILE = "mcp_servers.json";
    private static final String BACKUP = FILE + ".bak-xiaoi";

    private McpServerConfig() {}

    /** 配置文件；拿不到宿主 Context 时返回 null。 */
    private static File file() {
        try {
            Class<?> at = Class.forName("android.app.ActivityThread");
            Object app = at.getMethod("currentApplication").invoke(null);
            if (!(app instanceof android.content.Context)) return null;
            return new File(new File(((android.content.Context) app).getFilesDir(), DIR), FILE);
        } catch (Throwable t) {
            return null;
        }
    }

    /**
     * 同步我们的条目。
     *
     * @return 是否已处于期望状态（false = 读不到/写失败，调用方只记日志）
     */
    static boolean sync(boolean enabled, int port, String token) {
        File target = file();
        if (target == null) {
            Bridge.log("小爱配置目录不可用，MCP 未注册（不影响已启动的端口）");
            return false;
        }
        String current;
        try {
            current = read(target);
        } catch (Throwable t) {
            Bridge.log("读 mcp_servers.json 失败：" + t.getClass().getSimpleName());
            return false;
        }

        String next = enabled
                ? InboundRegistration.upsert(current, InboundRegistration.NAME,
                        "http://127.0.0.1:" + port + InboundRegistration.READONLY_PATH, token)
                : InboundRegistration.remove(current, InboundRegistration.NAME);
        if (next == null) {
            Bridge.log("mcp_servers.json 解析失败，未改动（" + current.length() + " 字符）");
            return false;
        }
        if (next.equals(current)) {
            return true;
        }

        try {
            File dir = target.getParentFile();
            if (dir != null && !dir.isDirectory() && !dir.mkdirs()) {
                Bridge.log("无法创建 " + dir + "，MCP 未注册");
                return false;
            }
            if (target.isFile() && dir != null) {
                File backup = new File(dir, BACKUP);
                if (!backup.isFile()) {
                    copy(target, backup);
                }
            }
            writeAtomic(target, next);
            Bridge.log((enabled ? "已注册到小爱个人 MCP 服务 127.0.0.1:" + port
                    : "已从小爱个人 MCP 服务移除") + "（" + current.length() + "→" + next.length() + " 字符）");
            return true;
        } catch (Throwable t) {
            Bridge.log("写 mcp_servers.json 失败：" + t.getClass().getSimpleName());
            return false;
        }
    }

    private static String read(File f) throws Exception {
        if (!f.isFile()) return "";
        InputStream in = new FileInputStream(f);
        try {
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
            }
            return new String(out.toByteArray(), "UTF-8");
        } finally {
            closeQuietly(in);
        }
    }

    /** 先写临时文件再 rename：小爱随时可能读这个文件，绝不能让它读到半个 JSON。 */
    private static void writeAtomic(File target, String content) throws Exception {
        File tmp = new File(target.getParentFile(), FILE + ".tmp-xiaoi");
        OutputStream out = new FileOutputStream(tmp);
        try {
            out.write(content.getBytes("UTF-8"));
            out.flush();
        } finally {
            closeQuietly(out);
        }
        if (!tmp.renameTo(target)) {
            // rename 失败时退化为覆盖写（极少见），至少保证内容正确
            OutputStream fallback = new FileOutputStream(target);
            try {
                fallback.write(content.getBytes("UTF-8"));
                fallback.flush();
            } finally {
                closeQuietly(fallback);
            }
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
        }
        //noinspection ResultOfMethodCallIgnored
        target.setReadable(true, false);
    }

    private static void copy(File from, File to) throws Exception {
        InputStream in = new FileInputStream(from);
        OutputStream out = new FileOutputStream(to);
        try {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
            }
            out.flush();
        } finally {
            closeQuietly(in);
            closeQuietly(out);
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

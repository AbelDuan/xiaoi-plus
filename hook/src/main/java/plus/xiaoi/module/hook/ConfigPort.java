/* SPDX-License-Identifier: GPL-3.0 */
package plus.xiaoi.module.hook;

import java.io.File;
import java.io.FileOutputStream;

/**
 * 配置文件的可写性自检（hook 侧）。
 *
 * <p>0.3.1 起配置写不再借 App 进程的 relay，而是由本进程直接落
 * {@code <小爱 filesDir>/xiaoi-plus/config.json}。所以「写类工具能不能做」
 * 取决于那个目录，不再取决于 {@code RemotePreferences} 是否可写。</p>
 *
 * <p>这件事不能靠猜：写类工具（改模型、改提示词、改开关）成不成立完全取决于它。
 * 所以启动时做一次**自检**——在配置目录里写一个探针文件、读回来、删掉，结果记进
 * {@code /health} 的 {@code config=rw|ro} 与 {@code xiaoai_status}。探不到就如实报
 * {@code ro}，写类工具据此降级，而不是让调用方看到「提交成功」但实际没生效。</p>
 */
final class ConfigPort {

    /** 探针文件名。以 {@code .} 开头，不会被当成配置项。 */
    private static final String PROBE = ".probe";

    private volatile boolean probed;
    private volatile boolean writable;
    private volatile String error = "未探测";
    /** 「宿主还没就绪」这类失败只报一次，避免每次 /health 都刷日志。 */
    private volatile boolean transientLogged;

    /**
     * 探测一次（幂等）。任何异常都只记结果，不外抛。
     *
     * @return 是否可写
     */
    boolean probe() {
        if (probed) return writable;
        synchronized (this) {
            if (probed) return writable;
            File dir = ConfigFile.dir();
            if (dir == null) {
                // 暂时拿不到目录：不记成永久结果，下次调用再探（Context 晚些就有）。
                error = "拿不到小爱的 filesDir（宿主 Context 尚未就绪）";
                if (!transientLogged) {
                    transientLogged = true;
                    Bridge.log("配置写入自检：暂时探不到目录（" + error + "），稍后再试");
                }
                return false;
            }
            if (!dir.isDirectory() && !dir.mkdirs() && !dir.isDirectory()) {
                fail("无法创建配置目录 " + dir);
                return false;
            }
            File probe = new File(dir, PROBE);
            try {
                FileOutputStream out = new FileOutputStream(probe);
                try {
                    out.write('1');
                    out.getFD().sync();
                } finally {
                    out.close();
                }
            } catch (Throwable t) {
                fail(t.getClass().getSimpleName() + ": " + t.getMessage());
                return false;
            } finally {
                // 收尾：删掉探针。失败也不影响判断，文件名不是配置项。
                //noinspection ResultOfMethodCallIgnored
                probe.delete();
            }
            writable = true;
            error = "";
            probed = true;
            Bridge.log("配置写入自检：可写（config=rw，" + dir + "）");
            return true;
        }
    }

    private void fail(String reason) {
        writable = false;
        error = reason == null ? "未知" : reason;
        probed = true;
        Bridge.log("配置写入自检：不可写（config=ro，" + error + "）→ 写类工具降级");
    }

    /** 是否可写；第一次问的时候才探（启动时探不到不记死）。 */
    boolean writable() {
        if (!probed) return probe();
        return writable;
    }

    /** 探测失败原因；可写时为空串。 */
    String error() {
        return error;
    }
}

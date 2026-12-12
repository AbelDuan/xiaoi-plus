/* SPDX-License-Identifier: Apache-2.0 */
package plus.xiaoi.sdk.xiaoi;

/**
 * 进程内的「提供者」归属（纯 JVM）。
 *
 * <p>LSPosed 会让每个模块各自加载进小爱进程，<b>每个模块有自己的 classloader</b>，
 * 静态变量互不相通。唯一可靠的进程级共享状态是 {@link System#setProperty}，
 * 所以用它在进程里抢一个「只能有一个提供者」的位置。</p>
 *
 * <p>提供者进程退出后属性随进程消失，下次自动重新协商——不需要任何持久化。</p>
 */
public final class Owner {

    /** 进程级归属属性名。 */
    public static final String PROPERTY = "xiaoiplus.owner";

    private Owner() {}

    /**
     * 尝试成为提供者。
     *
     * @param ownerPackage 自己的包名（非空）
     * @return true 表示「现在这个进程的提供者就是我」（首次抢占成功，或本来就是我）
     */
    public static synchronized boolean claim(String ownerPackage) {
        if (ownerPackage == null || ownerPackage.trim().length() == 0) return false;
        String me = ownerPackage.trim();
        String current = System.getProperty(PROPERTY);
        if (current == null || current.length() == 0) {
            System.setProperty(PROPERTY, me);
            return me.equals(System.getProperty(PROPERTY));
        }
        return me.equals(current);
    }

    /** 当前进程的提供者包名；没有则空串。 */
    public static String current() {
        String v = System.getProperty(PROPERTY);
        return v == null ? "" : v;
    }

    /** 测试用：清掉归属（真实进程里没有调用方）。 */
    public static void resetForTest() {
        System.clearProperty(PROPERTY);
    }
}

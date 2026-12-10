/* SPDX-License-Identifier: Apache-2.0 */
package plus.xiaoi.module.core.config;

/**
 * 配置来源端口（纯 JVM，无 Android / Xposed 依赖）。
 *
 * <p>把「配置从哪读」与「配置是什么」拆开。宿主实现可以是：</p>
 * <ul>
 *   <li>libxposed {@code RemotePreferences}（推荐，有变更监听，与包名无关）</li>
 *   <li>自己的 SharedPreferences 文件</li>
 *   <li>远程配置 / 代码里传的字面量（最简单的集成方式）</li>
 * </ul>
 *
 * <p>{@link #read()} 会被高频调用（每个请求线程都可能读），实现方必须自己缓存，
 * 不要每次都做 IO。</p>
 */
public interface ConfigProvider {

    /** 读取当前配置快照；不可返回 null。 */
    TargetConfig read();

    /**
     * 配置指纹，用于判断「内容变了没有」。
     *
     * <p>内容变了指纹一定变；不变时尽量不变（否则会多解析一次，不影响正确性）。
     * 无法计算时返回 0。</p>
     */
    long stamp();

    /** 最近一次读取的来源标签，只用于日志诊断。可以返回空串。 */
    default String source() {
        return "";
    }

    /**
     * 被 hook 的目标包名。默认是小米超级小爱；
     * 第三方宿主接入别的 App 时覆盖它。
     */
    default String targetPackage() {
        return Scope.DEFAULT_TARGET;
    }

    /** 包名常量（避免字符串字面量散落各处）。 */
    final class Scope {
        private Scope() {}

        /** 被 hook 的目标：小米超级小爱。 */
        public static final String DEFAULT_TARGET = "com.miui.voiceassist";

        /** 本模块自己的包名。 */
        public static final String DEFAULT_OWNER = "plus.xiaoi.module";
    }
}

/* SPDX-License-Identifier: GPL-3.0 */
package plus.xiaoi.module.hook;

/**
 * hook 侧的包名常量。
 *
 * <p>与 {@code ConfigProvider.Scope} 保持同一份值，这里只做本模块内的短别名，
 * 避免每个文件都写全限定名。</p>
 */
final class ConfigScope {

    private ConfigScope() {}

    /** 被 hook 的目标：小米超级小爱。 */
    static final String DEFAULT_TARGET =
            plus.xiaoi.module.core.config.ConfigProvider.Scope.DEFAULT_TARGET;

    /** 本模块自己的包名。 */
    static final String DEFAULT_OWNER =
            plus.xiaoi.module.core.config.ConfigProvider.Scope.DEFAULT_OWNER;
}

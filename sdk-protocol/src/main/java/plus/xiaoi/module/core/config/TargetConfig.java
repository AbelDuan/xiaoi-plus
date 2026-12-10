/* SPDX-License-Identifier: Apache-2.0 */
package plus.xiaoi.module.core.config;

/**
 * 一次配置读取的原始结果（纯 JVM，不可变）。
 *
 * <p>不等同于「是否生效」：{@code enabled} 是显式开关原值，
 * 真正是否重定向还要看 baseUrl/model 是否齐全（见 {@link #isEmpty()}）。</p>
 *
 * <p>所有字符串字段归一化为非 null；{@link #EMPTY} 表示「什么都没读到」。</p>
 */
public final class TargetConfig {

    /** 什么都没读到时使用：全部为空/关闭。 */
    public static final TargetConfig EMPTY = new TargetConfig(
            "", "", "", false, false, false, "", 0L);

    public final String baseUrl;
    public final String apiKey;
    public final String model;
    /** 显式启用位原值。 */
    public final boolean enabled;
    /** 输出前缀标记开关。 */
    public final boolean marker;
    /** 能力桥开关。 */
    public final boolean bridge;
    public final String token;
    public final long cfgRev;

    public TargetConfig(String baseUrl, String apiKey, String model, boolean enabled,
                        boolean marker, boolean bridge, String token, long cfgRev) {
        this.baseUrl = nz(baseUrl);
        this.apiKey = nz(apiKey);
        this.model = nz(model);
        this.enabled = enabled;
        this.marker = marker;
        this.bridge = bridge;
        this.token = nz(token);
        this.cfgRev = cfgRev < 0 ? 0L : cfgRev;
    }

    /** 是否存在任何有效配置（区分「没配」与「配了但关闭」）。 */
    public boolean isEmpty() {
        return baseUrl.length() == 0 && model.length() == 0 && token.length() == 0;
    }

    /** 真正可用：显式开启且端点与模型齐全。 */
    public boolean active() {
        return enabled && baseUrl.length() > 0 && model.length() > 0;
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }
}

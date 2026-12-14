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

    /** 提示词注入模式：追加（默认）。 */
    public static final String MODE_APPEND = "append";
    /** 提示词注入模式：替换原生系统提示词。 */
    public static final String MODE_REPLACE = "replace";

    /** 什么都没读到时使用：全部为空/关闭。 */
    public static final TargetConfig EMPTY = new TargetConfig(
            "", "", "", false, false, false, "", "", MODE_APPEND, 0L);

    public final String baseUrl;
    public final String apiKey;
    public final String model;
    /** 显式启用位原值。 */
    public final boolean enabled;
    /** 请求头 provider 标识开关。 */
    public final boolean marker;
    /** 视觉开关：是否让第三方模型拿到图片。 */
    public final boolean vision;
    /** MCP 开关。 */
    public final boolean bridge;
    public final String token;
    /** 追加/替换的自定义系统提示词；空串表示不注入。 */
    public final String promptText;
    /** 注入模式：{@link #MODE_APPEND} 或 {@link #MODE_REPLACE}。 */
    public final String promptMode;
    public final long cfgRev;

    /**
     * 兼容旧调用方（v0.1 的 8 参数构造）。
     * 提示词默认不注入，模式为追加。
     */
    public TargetConfig(String baseUrl, String apiKey, String model, boolean enabled,
                        boolean marker, boolean bridge, String token, long cfgRev) {
        this(baseUrl, apiKey, model, enabled, marker, bridge, token, "", MODE_APPEND, cfgRev);
    }

    public TargetConfig(String baseUrl, String apiKey, String model, boolean enabled,
                        boolean marker, boolean bridge, String token,
                        String promptText, String promptMode, long cfgRev) {
        this(baseUrl, apiKey, model, enabled, marker, bridge, token, promptText, promptMode,
                cfgRev, true);
    }

    /** 全量构造；{@code vision} 放最后，避免与既有位置参数混淆。 */
    public TargetConfig(String baseUrl, String apiKey, String model, boolean enabled,
                        boolean marker, boolean bridge, String token,
                        String promptText, String promptMode, long cfgRev, boolean vision) {
        this.vision = vision;
        this.baseUrl = nz(baseUrl);
        this.apiKey = nz(apiKey);
        this.model = nz(model);
        this.enabled = enabled;
        this.marker = marker;
        this.bridge = bridge;
        this.token = nz(token);
        this.promptText = nz(promptText);
        this.promptMode = mode(promptMode);
        this.cfgRev = cfgRev < 0 ? 0L : cfgRev;
    }

    /** 是否有可注入的自定义提示词。 */
    public boolean promptEnabled() {
        return promptText.length() > 0;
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

    /** 只接受已知模式；未知值一律回落追加，避免一个拼写错误就覆盖原生提示词。 */
    private static String mode(String s) {
        String v = nz(s).trim();
        return MODE_REPLACE.equalsIgnoreCase(v) ? MODE_REPLACE : MODE_APPEND;
    }
}

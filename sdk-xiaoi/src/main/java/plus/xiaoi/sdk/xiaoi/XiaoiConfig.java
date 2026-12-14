/* SPDX-License-Identifier: Apache-2.0 */
package plus.xiaoi.sdk.xiaoi;

import java.util.LinkedHashMap;
import java.util.Map;

import plus.xiaoi.module.Json;
import plus.xiaoi.module.core.Contract;
import plus.xiaoi.module.core.config.ModelPreferences;

/**
 * 小爱能力配置（纯 JVM、不可变）。
 *
 * <p>SDK 自己管理配置之后，配置只存在于<b>一个文件</b>里（见 {@link ConfigStore}），
 * 不再散落在 {@code RemotePreferences} 的各个 key 上。这个类就是那份文件的强类型形态：
 * 读写都经过它，校验也在这里，宿主不用再各自解析 JSON。</p>
 *
 * <p>文件结构（{@code version} 用于迁移，字段只增不改语义）：</p>
 * <pre>
 * {
 *   "version": 1,
 *   "model":  { "enabled": true, "baseUrl": "...", "apiKey": "...", "model": "...",
 *               "marker": false, "vision": true, "forceUnsupported": false },
 *   "prompt": { "mode": "append", "text": "..." },
 *   "bridge": { "enabled": true, "token": "..." },
 *   "updatedAt": 1765500000000
 * }
 * </pre>
 *
 * <p>解码是<b>宽容</b>的：缺字段用默认值，也接受旧版扁平结构（{@code base_url} /
 * {@code prompt_text} 那种），这样从 prefs 迁移过来的第一版不用写第二套解析。</p>
 */
public final class XiaoiConfig {

    /** 当前 schema 版本。结构不兼容时 +1，并在 {@link #decode} 里保留旧字段读取。 */
    public static final int SCHEMA = 1;

    public static final String MODE_APPEND = "append";
    public static final String MODE_REPLACE = "replace";

    public final int version;
    public final boolean enabled;
    public final String baseUrl;
    public final String apiKey;
    public final String model;
    public final boolean marker;
    public final boolean vision;
    public final boolean forceUnsupported;
    public final String promptMode;
    public final String promptText;
    public final boolean bridgeEnabled;
    public final String token;
    public final long updatedAt;

    private XiaoiConfig(int version, boolean enabled, String baseUrl, String apiKey, String model,
                        boolean marker, boolean vision, boolean forceUnsupported,
                        String promptMode, String promptText,
                        boolean bridgeEnabled, String token, long updatedAt) {
        this.version = version;
        this.enabled = enabled;
        this.baseUrl = baseUrl == null ? "" : baseUrl;
        this.apiKey = apiKey == null ? "" : apiKey;
        this.model = model == null ? "" : model;
        this.marker = marker;
        this.vision = vision;
        this.forceUnsupported = forceUnsupported;
        this.promptMode = MODE_REPLACE.equals(promptMode) ? MODE_REPLACE : MODE_APPEND;
        this.promptText = promptText == null ? "" : promptText;
        this.bridgeEnabled = bridgeEnabled;
        this.token = token == null ? "" : token;
        this.updatedAt = updatedAt;
    }

    /** 全默认（未配置）。 */
    public static XiaoiConfig defaults() {
        return new XiaoiConfig(SCHEMA, false, "", "", "", false, true, false,
                MODE_APPEND, "", false, "", 0L);
    }

    /** 拷贝一份并改若干字段；写配置时用，避免到处手拼构造。 */
    public XiaoiConfig withModel(boolean enabled, String baseUrl, String apiKey, String model) {
        return new XiaoiConfig(SCHEMA, enabled, baseUrl, apiKey, model, marker, vision,
                forceUnsupported, promptMode, promptText, bridgeEnabled, token,
                System.currentTimeMillis());
    }

    public XiaoiConfig withPrompt(String mode, String text) {
        return new XiaoiConfig(SCHEMA, enabled, baseUrl, apiKey, model, marker, vision,
                forceUnsupported, mode, text, bridgeEnabled, token, System.currentTimeMillis());
    }

    public XiaoiConfig withBridge(boolean on, String token) {
        return new XiaoiConfig(SCHEMA, enabled, baseUrl, apiKey, model, marker, vision,
                forceUnsupported, promptMode, promptText, on, token, System.currentTimeMillis());
    }

    public XiaoiConfig withFlags(boolean marker, boolean vision, boolean forceUnsupported) {
        return new XiaoiConfig(SCHEMA, enabled, baseUrl, apiKey, model, marker, vision,
                forceUnsupported, promptMode, promptText, bridgeEnabled, token,
                System.currentTimeMillis());
    }

    // ------------------------------------------------------------- 编解码

    /** 从 JSON 对象解码；宽容：缺字段取默认值，也接受旧的扁平结构。 */
    public static XiaoiConfig decode(Map<String, ?> root) {
        if (root == null) return defaults();
        Map<String, ?> modelSec = section(root, "model");
        Map<String, ?> promptSec = section(root, "prompt");
        Map<String, ?> bridgeSec = section(root, "bridge");

        // 旧扁平结构（ModelPreferences）也认，迁移第一版直接复用
        boolean enabled = bool(modelSec, "enabled", bool(root, ModelPreferences.ENABLED, false));
        String baseUrl = str(modelSec, "baseUrl", str(root, ModelPreferences.BASE_URL, ""));
        String apiKey = str(modelSec, "apiKey", str(root, ModelPreferences.API_KEY, ""));
        String model = str(modelSec, "model", str(root, ModelPreferences.MODEL, ""));
        boolean marker = bool(modelSec, "marker", bool(root, ModelPreferences.MARKER, false));
        boolean vision = bool(modelSec, "vision", true);
        boolean force = bool(modelSec, "forceUnsupported",
                bool(root, ModelPreferences.FORCE_UNSUPPORTED, false));
        String promptMode = str(promptSec, "mode", str(root, ModelPreferences.PROMPT_MODE, MODE_APPEND));
        String promptText = str(promptSec, "text", str(root, ModelPreferences.PROMPT_TEXT, ""));
        boolean bridge = bool(bridgeSec, "enabled", bool(root, ModelPreferences.BRIDGE, false));
        String token = str(bridgeSec, "token", str(root, ModelPreferences.TOKEN, ""));

        int version = (int) num(root, "version", SCHEMA);
        long updatedAt = (long) num(root, "updatedAt", 0L);
        return new XiaoiConfig(version, enabled, baseUrl, apiKey, model, marker, vision, force,
                promptMode, promptText, bridge, token, updatedAt);
    }

    /** 序列化成写文件用的 Map。 */
    public Map<String, Object> toMap() {
        Map<String, Object> modelSec = Json.obj();
        modelSec.put("enabled", Boolean.valueOf(enabled));
        modelSec.put("baseUrl", baseUrl);
        modelSec.put("apiKey", apiKey);
        modelSec.put("model", model);
        modelSec.put("marker", Boolean.valueOf(marker));
        modelSec.put("vision", Boolean.valueOf(vision));
        modelSec.put("forceUnsupported", Boolean.valueOf(forceUnsupported));

        Map<String, Object> promptSec = Json.obj();
        promptSec.put("mode", promptMode);
        promptSec.put("text", promptText);

        Map<String, Object> bridgeSec = Json.obj();
        bridgeSec.put("enabled", Boolean.valueOf(bridgeEnabled));
        bridgeSec.put("token", token);

        Map<String, Object> root = new LinkedHashMap<String, Object>();
        root.put("version", Integer.valueOf(SCHEMA));
        root.put("model", modelSec);
        root.put("prompt", promptSec);
        root.put("bridge", bridgeSec);
        root.put("updatedAt", Long.valueOf(updatedAt));
        return root;
    }

    /** JSON 文本（写文件用）。 */
    public String toJson() {
        return Json.write(toMap());
    }

    /**
     * 校验；返回 null 表示通过，否则是可展示的原因。
     *
     * <p>规则与界面保存时一致：端点必须 https 且不含账号/参数/锚点；启用时模型与密钥必填；
     * 提示词有长度上限；开 MCP 服务必须有令牌。</p>
     */
    public String validate() {
        if (model.length() > Contract.MODEL_MAX) return "模型名过长（上限 " + Contract.MODEL_MAX + "）";
        if (promptText.length() > Contract.PROMPT_TEXT_MAX) {
            return "提示词过长（上限 " + Contract.PROMPT_TEXT_MAX + " 字符）";
        }
        if (enabled) {
            if (baseUrl.length() == 0) return "启用重定向时必须填端点";
            String urlError = checkBaseUrl(baseUrl);
            if (urlError != null) return urlError;
            if (model.length() == 0) return "启用重定向时必须填模型名";
            if (apiKey.length() == 0) return "启用重定向时必须填 API Key";
        } else if (baseUrl.length() > 0) {
            // 不启用也允许保留端点，但仍要形状正确，避免下次启用时才发现
            String urlError = checkBaseUrl(baseUrl);
            if (urlError != null) return urlError;
        }
        if (bridgeEnabled && token.length() == 0) return "启用 MCP 时必须生成访问令牌";
        return null;
    }

    /** 端点形状检查（与界面同一套规则，返回 null 表示合法）。 */
    public static String checkBaseUrl(String url) {
        if (url == null || url.trim().length() == 0) return "端点不能为空";
        try {
            java.net.URI u = new java.net.URI(url.trim());
            if (!"https".equalsIgnoreCase(u.getScheme())) return "端点必须是 https";
            if (u.getHost() == null || u.getHost().length() == 0) return "端点缺少 host";
            if (u.getUserInfo() != null) return "端点不能带账号密码";
            if (u.getQuery() != null) return "端点不能带查询参数";
            if (u.getFragment() != null) return "端点不能带锚点";
            return null;
        } catch (Throwable t) {
            return "端点不是合法 URL：" + t.getMessage();
        }
    }

    /** 脱敏摘要，用于日志与导出（密钥只给长度）。 */
    @Override
    public String toString() {
        return "XiaoiConfig(v" + version
                + ", enabled=" + enabled
                + ", model=" + (model.length() == 0 ? "-" : model)
                + ", apiKeyChars=" + apiKey.length()
                + ", marker=" + marker
                + ", vision=" + vision
                + ", prompt=" + promptMode + "/" + promptText.length()
                + ", bridge=" + bridgeEnabled + "/tokenChars=" + token.length()
                + ")";
    }

    // ------------------------------------------------------------- 内部

    @SuppressWarnings("unchecked")
    private static Map<String, ?> section(Map<String, ?> root, String key) {
        Object v = root.get(key);
        return v instanceof Map ? (Map<String, ?>) v : null;
    }

    private static String str(Map<String, ?> m, String key, String fallback) {
        if (m == null) return fallback;
        Object v = m.get(key);
        return v instanceof String ? ((String) v).trim() : fallback;
    }

    private static boolean bool(Map<String, ?> m, String key, boolean fallback) {
        if (m == null) return fallback;
        Object v = m.get(key);
        return v instanceof Boolean ? ((Boolean) v).booleanValue() : fallback;
    }

    private static double num(Map<String, ?> m, String key, double fallback) {
        if (m == null) return fallback;
        Object v = m.get(key);
        return v instanceof Number ? ((Number) v).doubleValue() : fallback;
    }
}

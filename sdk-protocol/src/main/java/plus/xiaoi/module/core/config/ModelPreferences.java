/* SPDX-License-Identifier: Apache-2.0 */
package plus.xiaoi.module.core.config;

import java.util.Map;

/** Settings written as one transaction and consumed as one snapshot. */
public final class ModelPreferences {
    private ModelPreferences() {}
    public static final String GROUP = "xiaoi_model";
    public static final String TARGET_VERSION = "target_version", TARGET_APK = "target_apk";
    public static final String ENABLED = "enabled", BASE_URL = "base_url", API_KEY = "api_key",
            MODEL = "model", MARKER = "marker", PROMPT_TEXT = "prompt_text",
            PROMPT_MODE = "prompt_mode", REV = "cfg_rev",
            BRIDGE = "bridge", TOKEN = "token";

    public static TargetConfig decode(Map<String, ?> fields) {
        Object rev = fields.get(REV);
        String mode = text(fields.get(PROMPT_MODE));
        return new TargetConfig(text(fields.get(BASE_URL)), text(fields.get(API_KEY)),
                text(fields.get(MODEL)), Boolean.TRUE.equals(fields.get(ENABLED)),
                Boolean.TRUE.equals(fields.get(MARKER)),
                Boolean.TRUE.equals(fields.get(BRIDGE)), text(fields.get(TOKEN)),
                text(fields.get(PROMPT_TEXT)),
                mode.length() == 0 ? TargetConfig.MODE_APPEND : mode,
                rev instanceof Long ? (Long) rev : 0L);
    }

    private static String text(Object value) {
        return value instanceof String ? ((String) value).trim() : "";
    }
}

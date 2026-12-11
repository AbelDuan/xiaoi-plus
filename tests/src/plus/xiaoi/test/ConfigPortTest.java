/* SPDX-License-Identifier: Apache-2.0 */
package plus.xiaoi.test;

import plus.xiaoi.module.core.config.ConfigProvider;
import plus.xiaoi.module.core.config.TargetConfig;
import plus.xiaoi.module.core.config.ModelPreferences;
import java.util.HashMap;
import java.util.Map;

/** 配置端口与快照的纯 JVM 测试。 */
public final class ConfigPortTest {

    private ConfigPortTest() {}

    public static int run() {
        // ---------------------------------------------------------- 归一化
        TargetConfig t = new TargetConfig(null, null, null, false, true, false, null, -5L);
        T.eq("null baseUrl → 空串", "", t.baseUrl);
        T.eq("null apiKey → 空串", "", t.apiKey);
        T.eq("null model → 空串", "", t.model);
        T.eq("null token → 空串", "", t.token);
        T.eq("负 cfgRev 夹到 0", 0L, t.cfgRev);

        // ---------------------------------------------------------- EMPTY
        T.ok("EMPTY.isEmpty", TargetConfig.EMPTY.isEmpty());
        T.eq("EMPTY.enabled", false, TargetConfig.EMPTY.enabled);
        T.eq("EMPTY.marker", false, TargetConfig.EMPTY.marker);
        T.eq("EMPTY 不生效", false, TargetConfig.EMPTY.active());

        // ---------------------------------------------------------- isEmpty 判定
        TargetConfig onlyModel = new TargetConfig("", "", "m", true, true, false, "", 0L);
        T.ok("只有 model 不算空", !onlyModel.isEmpty());
        TargetConfig onlyToken = new TargetConfig("", "", "", false, true, false, "tok", 0L);
        T.ok("只有 token 不算空", !onlyToken.isEmpty());

        // ---------------------------------------------------------- active 判定
        TargetConfig full = new TargetConfig(
                "https://x", "k", "m", true, true, false, "", 1L);
        T.ok("齐全且启用 → active", full.active());
        TargetConfig disabled = new TargetConfig(
                "https://x", "k", "m", false, true, false, "", 1L);
        T.ok("未启用 → 不 active", !disabled.active());
        TargetConfig noModel = new TargetConfig(
                "https://x", "k", "", true, true, false, "", 1L);
        T.ok("缺 model → 不 active", !noModel.active());
        TargetConfig noUrl = new TargetConfig(
                "", "k", "m", true, true, false, "", 1L);
        T.ok("缺 baseUrl → 不 active", !noUrl.active());

        // ---------------------------------------------------------- 端口默认值
        ConfigProvider p = new ConfigProvider() {
            @Override public TargetConfig read() { return TargetConfig.EMPTY; }
            @Override public long stamp() { return 0L; }
        };
        T.eq("默认目标包", "com.miui.voiceassist", p.targetPackage());
        T.eq("默认 source 空串", "", p.source());

        // ---------------------------------------------------------- 宿主可覆盖
        ConfigProvider custom = new ConfigProvider() {
            @Override public TargetConfig read() { return TargetConfig.EMPTY; }
            @Override public long stamp() { return 7L; }
            @Override public String targetPackage() { return "com.example.target"; }
            @Override public String source() { return "custom"; }
        };
        T.eq("可覆盖目标包", "com.example.target", custom.targetPackage());
        T.eq("stamp 透传", 7L, custom.stamp());
        T.eq("source 透传", "custom", custom.source());

        Map<String, Object> fields = new HashMap<>();
        fields.put(ModelPreferences.BASE_URL, " https://example.org/v1 ");
        fields.put(ModelPreferences.MODEL, " test ");
        T.ok("填了端点不等于用户启用", !ModelPreferences.decode(fields).active());
        fields.put(ModelPreferences.ENABLED, "true");
        T.ok("错误类型的开关保持关闭", !ModelPreferences.decode(fields).active());
        fields.put(ModelPreferences.ENABLED, true);
        TargetConfig applied = ModelPreferences.decode(fields);
        T.ok("显式启用且端点模型齐全", applied.active());
        T.eq("没有自备密钥只使用空值", "", applied.apiKey);
        fields.remove(ModelPreferences.MODEL);
        T.ok("缺模型时整组不应用", !ModelPreferences.decode(fields).active());
        T.eq("修改偏好不影响已读取的快照", "test", applied.model);
        return T.report("ConfigPortTest");
    }
}

/* SPDX-License-Identifier: Apache-2.0 */
package plus.xiaoi.module.core.version;

/**
 * 小爱版本适配映射（纯 JVM，无 Android / Xposed）。
 *
 * <p><b>这是整个项目最需要维护的部分，也是「替下游承担版本跟进」的核心资产。</b></p>
 *
 * <p>背景：小爱每个版本都会重新混淆，同一个逻辑类在不同版本里名字不同：</p>
 * <pre>
 *   8.2.65  → 配置 sm.a、请求 qm.j、Json s92.b#d
 *   8.2.70  → 配置 sm.a、视觉 sm.f、客户端 qm.i/j/b、um.h
 *   8.3.x   → 未知
 * </pre>
 *
 * <p>以前这些名字散落在 hook 代码的 {@code Class.forName("sm.a")} 里，新增版本要改十几次。
 * 现在集中成数据，<b>新增一个版本 = 加一个常量</b>。</p>
 *
 * <p>新增版本的步骤：</p>
 * <ol>
 *   <li>反编译目标版本，定位下表中每个 {@link Slot} 对应的类/方法</li>
 *   <li>在 {@link #KNOWN} 里追加一项</li>
 *   <li>真机验证 {@code /health} 与模型重定向实际生效</li>
 * </ol>
 */
public final class XiaoiVersion {

    /**
     * 需要定位的 hook 点。每个槽位对应「一个语义角色」，
     * 不同版本可以映射到不同的混淆名。
     */
    public enum Slot {
        /** 模型配置对象：提供 baseUrl / apiKey / model 的 getter。 */
        CONFIG("sm.a"),
        /** 系统提示词提供方。 */
        SYSTEM_PROMPT("sm.a#getSystemPrompt"),
        /** 视觉能力开关。 */
        VISION("sm.f"),
        /** 请求构建器。 */
        REQUEST_BUILDER("qm.i"),
        /** LLM 客户端基类。 */
        LLM_CLIENT("qm.j"),
        /** facade 实现（能力桥要用）。 */
        FACADE("com.aios.osbot.facade.OsbotFacadeImpl"),
        /** Agent 定义（提示词注入点）。 */
        AGENT_DEFINITION("com.aios.osbot.agent.unified.AgentDefinition"),
        /** CLI 命令服务（能力桥要用）。 */
        CLI_SERVICE("com.aios.osbot.external.CliCommandService");

        /** 默认值只用于文档展示，不代表真实映射。 */
        public final String hint;

        Slot(String hint) {
            this.hint = hint;
        }
    }

    /** 单个版本的完整映射。不可变。 */
    public static final class Profile {
        public final String versionName;
        /** 该版本已验证过的功能摘要，用于 /health 与设置页展示。 */
        public final String verified;
        private final String[] names;

        Profile(String versionName, String verified, String... names) {
            if (names.length != Slot.values().length) {
                throw new IllegalArgumentException(
                        "映射数量必须等于槽位数 " + Slot.values().length);
            }
            this.versionName = versionName == null ? "" : versionName;
            this.verified = verified == null ? "" : verified;
            this.names = names.clone();
        }

        /** 该槽位在此版本里的混淆名；未知返回空串。 */
        public String nameOf(Slot slot) {
            if (slot == null) return "";
            String v = names[slot.ordinal()];
            return v == null ? "" : v;
        }
    }

    /** 已适配版本表。新增版本往这里加。 */
    private static final Profile[] KNOWN = {
            new Profile("8.2.65.4714", "模型重定向 / 请求头标识",
                    "sm.a",            // CONFIG
                    "sm.a#getSystemPrompt",  // SYSTEM_PROMPT
                    "sm.f",            // VISION
                    "qm.j",            // REQUEST_BUILDER
                    "qm.j",            // LLM_CLIENT
                    "com.aios.osbot.facade.OsbotFacadeImpl",
                    "com.aios.osbot.agent.unified.AgentDefinition",
                    "com.aios.osbot.external.CliCommandService"),
            new Profile("8.2.70.8421", "模型重定向 / 请求头标识 / 调用统计 / 能力桥",
                    "sm.a",            // CONFIG
                    "sm.a#getSystemPrompt",  // SYSTEM_PROMPT
                    "sm.f",            // VISION
                    "qm.i",            // REQUEST_BUILDER
                    "qm.j",            // LLM_CLIENT
                    "com.aios.osbot.facade.OsbotFacadeImpl",
                    "com.aios.osbot.agent.unified.AgentDefinition",
                    "com.aios.osbot.external.CliCommandService"),
            // 2026-12-11 实机核对：8.2.81.10409 的 apk 已拆成 32 个 dex，
            // CONFIG 仍是 sm.a，且 getBaseUrl / getApiKey / getModel 三个 getter 都在。
            // 结论来自对 base.apk 的 dex 方法表扫描，不是猜测。
            // 其余槽位尚未逐项核对，故 verified 只声明已确认的能力。
            new Profile("8.2.81.10409", "模型重定向（getter 已核对）",
                    "sm.a",            // CONFIG
                    "sm.a#getSystemPrompt",  // SYSTEM_PROMPT
                    "sm.f",            // VISION
                    "qm.i",            // REQUEST_BUILDER
                    "qm.j",            // LLM_CLIENT
                    "com.aios.osbot.facade.OsbotFacadeImpl",
                    "com.aios.osbot.agent.unified.AgentDefinition",
                    "com.aios.osbot.external.CliCommandService"),
    };

    private XiaoiVersion() {}

    /** 所有已适配版本。 */
    public static Profile[] known() {
        return KNOWN.clone();
    }

    /** 精确匹配（含小版本号）。未适配返回 null，调用方必须自行降级。 */
    public static Profile match(String versionName) {
        if (versionName == null) return null;
        String v = versionName.trim();
        for (Profile p : KNOWN) {
            if (p.versionName.equals(v)) return p;
        }
        return null;
    }

    /**
     * 宽松匹配：只比前三段（{@code 8.2.70}），用于小版本补丁（如 {@code 8.2.70.9000}）。
     *
     * <p>仍然可能失败；调用方必须把「猜」标出来，不得当作已验证。</p>
     */
    public static Profile matchMajorMinor(String versionName) {
        String key = majorMinor(versionName);
        if (key.length() == 0) return null;
        for (Profile p : KNOWN) {
            if (key.equals(majorMinor(p.versionName))) return p;
        }
        return null;
    }

    /** 取版本号前三段：{@code 8.2.70.8421 → 8.2.70}。 */
    public static String majorMinor(String versionName) {
        if (versionName == null) return "";
        String[] parts = versionName.trim().split("\\.");
        if (parts.length < 3) return versionName.trim();
        return parts[0] + "." + parts[1] + "." + parts[2];
    }

    /** 是否已精确适配。 */
    public static boolean isSupported(String versionName) {
        return match(versionName) != null;
    }

    /** 诊断用：所有已适配版本名，逗号分隔。 */
    public static String supportedList() {
        StringBuilder sb = new StringBuilder();
        for (Profile p : KNOWN) {
            if (sb.length() > 0) sb.append(',');
            sb.append(p.versionName);
        }
        return sb.toString();
    }
}

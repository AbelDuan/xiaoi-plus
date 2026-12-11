/* SPDX-License-Identifier: GPL-3.0 */
package plus.xiaoi.module.hook.bridge;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import plus.xiaoi.module.Json;
import plus.xiaoi.module.core.Contract;

/**
 * 「写配置」请求的解析与白名单校验（纯 JVM）。
 *
 * <p>App 进程的 relay 只接受经过这里校验的操作。白名单是<b>刻意收窄</b>的：</p>
 *
 * <table>
 *   <tr><th>键</th><th>为什么允许 / 拒绝</th></tr>
 *   <tr><td>{@code model}</td><td>换模型不影响小爱能不能用——最坏是回答变差</td></tr>
 *   <tr><td>{@code marker}</td><td>只加一个请求头标识，无副作用</td></tr>
 *   <tr><td>{@code prompt_text} / {@code prompt_mode}</td><td>提示词可解释、可回退</td></tr>
 *   <tr><td>{@code base_url} / {@code api_key}</td>
 *       <td><b>拒绝</b>：远程把端点改掉等于「让小爱把所有对话发到我的服务器」，
 *           这是不可逆的信任破坏。只能在手机 App 里改</td></tr>
 *   <tr><td>{@code enabled} / {@code bridge} / {@code token}</td>
 *       <td><b>拒绝</b>：开关和令牌是撤回通道本身。远程能关它 = 能锁死你</td></tr>
 * </table>
 *
 * <p>请求格式（两种都接受）：</p>
 *
 * <pre>
 * {"key":"model","value":"deepseek-chat"}
 * {"ops":[{"key":"model","value":"x"},{"key":"marker","value":true}]}
 * </pre>
 */
public final class ConfigWrite {

    public static final String K_MODEL = "model";
    public static final String K_MARKER = "marker";
    public static final String K_PROMPT_TEXT = "prompt_text";
    public static final String K_PROMPT_MODE = "prompt_mode";

    /** 一次写操作。{@code stringValue == null} 表示布尔型。 */
    public static final class Op {
        public final String key;
        public final String stringValue;
        public final boolean boolValue;

        Op(String key, String stringValue, boolean boolValue) {
            this.key = key;
            this.stringValue = stringValue;
            this.boolValue = boolValue;
        }

        public boolean isBool() {
            return stringValue == null;
        }

        /** 规范化后的指纹，用于确认令牌绑定参数。 */
        public String fingerprint() {
            return key + "=" + (isBool() ? String.valueOf(boolValue) : stringValue);
        }
    }

    /** 校验结果。 */
    public static final class Plan {
        public final boolean ok;
        public final String error;
        public final List<Op> ops;

        Plan(boolean ok, String error, List<Op> ops) {
            this.ok = ok;
            this.error = error;
            this.ops = ops;
        }

        static Plan fail(String error) {
            return new Plan(false, error, new ArrayList<Op>());
        }
    }

    /** 明确拒绝的键（给报错文案用）。 */
    private static final Map<String, String> DENIED = deniedMap();

    private ConfigWrite() {}

    private static Map<String, String> deniedMap() {
        Map<String, String> m = new LinkedHashMap<String, String>();
        m.put("base_url", "端点只能在手机 App 内修改");
        m.put("api_key", "API Key 只能在手机 App 内修改");
        m.put("enabled", "总开关只能在手机 App 内修改（远程能关掉它就等于能锁死你）");
        m.put("bridge", "能力桥开关只能在手机 App 内修改");
        m.put("token", "访问令牌只能在手机 App 内修改");
        m.put("target_version", "版本绑定只能在手机 App 内修改");
        m.put("target_apk", "版本绑定只能在手机 App 内修改");
        return m;
    }

    /**
     * 解析并校验请求体。
     *
     * @return 成功时 {@code ok=true} 且 {@code ops} 非空
     */
    public static Plan parse(String body) {
        Object parsed;
        try {
            parsed = Json.read(body);
        } catch (Throwable t) {
            return Plan.fail("请求体不是合法 JSON");
        }
        if (!(parsed instanceof Map)) return Plan.fail("请求体必须是 JSON 对象");
        return parseObject((Map<?, ?>) parsed);
    }

    /**
     * 校验已经解析好的请求对象。
     *
     * <p>工具调用路径也走这里：MCP 的参数结构与 relay 的请求体是同一套语义，
     * 复用同一个校验函数，才不会出现「relay 拒了、工具却放行」的不一致。</p>
     */
    public static Plan parseObject(Map<?, ?> root) {
        List<Object> raw = new ArrayList<Object>();
        Object ops = root.get("ops");
        if (ops instanceof List) {
            raw.addAll((List<?>) ops);
        } else {
            raw.add(root);
        }
        if (raw.isEmpty()) return Plan.fail("没有任何写操作");

        // 同一批里重复的键以最后一次为准
        Map<String, Op> byKey = new LinkedHashMap<String, Op>();
        for (Object item : raw) {
            if (!(item instanceof Map)) return Plan.fail("ops 里的每一项必须是对象");
            Map<?, ?> m = (Map<?, ?>) item;
            String key = Json.optString(m, "key", "").trim();
            if (key.length() == 0) return Plan.fail("缺少 key");
            String lower = key.toLowerCase(Locale.ROOT);
            if (DENIED.containsKey(lower)) return Plan.fail(DENIED.get(lower));

            Object value = m.get("value");
            Op op = build(lower, value);
            if (op == null) {
                return Plan.fail(describe(lower));
            }
            byKey.put(lower, op);
        }
        return new Plan(true, null, new ArrayList<Op>(byKey.values()));
    }

    private static Op build(String key, Object value) {
        if (K_MODEL.equals(key)) {
            String v = asString(value);
            if (v == null) return null;
            v = v.trim();
            if (v.length() == 0 || v.length() > Contract.MODEL_MAX) return null;
            return new Op(key, v, false);
        }
        if (K_MARKER.equals(key)) {
            Boolean b = asBool(value);
            return b == null ? null : new Op(key, null, b);
        }
        if (K_PROMPT_TEXT.equals(key)) {
            String v = asString(value);
            if (v == null || v.length() > Contract.PROMPT_TEXT_MAX) return null;
            return new Op(key, v, false);
        }
        if (K_PROMPT_MODE.equals(key)) {
            String v = asString(value);
            if (v == null) return null;
            v = v.trim().toLowerCase(Locale.ROOT);
            if (!"append".equals(v) && !"replace".equals(v)) return null;
            return new Op(key, v, false);
        }
        return null;
    }

    private static String describe(String key) {
        if (K_MODEL.equals(key)) return "model 必须是非空字符串且不超过 " + Contract.MODEL_MAX + " 字";
        if (K_MARKER.equals(key)) return "marker 必须是布尔值";
        if (K_PROMPT_TEXT.equals(key)) return "prompt_text 必须是字符串且不超过 " + Contract.PROMPT_TEXT_MAX + " 字";
        if (K_PROMPT_MODE.equals(key)) return "prompt_mode 只能是 append 或 replace";
        return "不允许写这个键：" + key;
    }

    private static String asString(Object v) {
        if (v == null) return null;
        if (v instanceof String) return (String) v;
        if (v instanceof Boolean || v instanceof Number) return String.valueOf(v);
        return null;
    }

    private static Boolean asBool(Object v) {
        if (v instanceof Boolean) return (Boolean) v;
        if (v instanceof String) {
            String s = ((String) v).trim();
            if ("true".equalsIgnoreCase(s)) return Boolean.TRUE;
            if ("false".equalsIgnoreCase(s)) return Boolean.FALSE;
        }
        return null;
    }
}

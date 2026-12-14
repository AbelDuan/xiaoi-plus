/* SPDX-License-Identifier: Apache-2.0 */
package plus.xiaoi.sdk.xiaoi;

import java.util.Map;

import plus.xiaoi.module.Json;
import plus.xiaoi.module.core.UsageRecord;
import plus.xiaoi.sdk.HttpTransport;

/**
 * 从上游（中转站）拉账本。
 *
 * <p>蓝色大头鱼（ttyai.cc）这类「new-api / one-api」风格网关实现的是：</p>
 *
 * <pre>
 * GET /v1/usage            （Bearer key）
 * → {"isValid":true,"planName":"Deepseek 官转Key",
 *    "quota":{"limit":0,"unit":"CNY","used":15.69197},
 *    "remaining":9.30803,"unit":"CNY","used":15.69197}
 * </pre>
 *
 * <p>不同网关路径不一样，所以这里按顺序试几个候选，命中第一个能解析的就停：
 * {@code /v1/usage}、{@code /usage}。都失败只返回 null，绝不抛——
 * 「拿不到账本」不该让调用方（比如一个 MCP 工具）失败。</p>
 *
 * <p>为什么这件事不放 Rust：它要做 HTTP 与 JSON 解析，而这两件在 Java 侧已有
 * 零依赖实现；Rust 那边崩了会带走小爱进程。</p>
 */
public final class UsageProbe {

    /** 候选路径（相对 Base URL，例如 {@code https://api.ttyai.cc/v1}）。 */
    private static final String[] CANDIDATES = {"/usage", "/dashboard/billing/usage"};

    private UsageProbe() {}

    /** 一次拉取的规范化结果。 */
    public static final class Snapshot {
        public final double used;
        public final double remaining;
        public final String plan;
        public final String currency;
        /** 实际命中的路径；便于排查网关差异。 */
        public final String path;

        Snapshot(double used, double remaining, String plan, String currency, String path) {
            this.used = used;
            this.remaining = remaining;
            this.plan = plan;
            this.currency = currency == null ? "CNY" : currency;
            this.path = path;
        }
    }

    /**
     * 拉一次账本。
     *
     * @param baseUrl 形如 {@code https://api.ttyai.cc/v1}
     * @param apiKey  Bearer key
     * @return 解析结果；拿不到返回 null
     */
    public static Snapshot fetch(String baseUrl, String apiKey) {
        String base = trimSlash(baseUrl);
        if (base.length() == 0 || apiKey == null || apiKey.trim().length() == 0) return null;
        String root = base.endsWith("/v1") ? base.substring(0, base.length() - 3) : base;

        for (String suffix : CANDIDATES) {
            // 网关两种写法都有：/v1/usage 与 /usage
            Snapshot s = tryOne(base, suffix, apiKey);
            if (s != null) return s;
            if (!root.equals(base)) {
                s = tryOne(root, suffix, apiKey);
                if (s != null) return s;
            }
        }
        return null;
    }

    private static Snapshot tryOne(String base, String suffix, String apiKey) {
        try {
            // 注意别把 suffix 并进 baseUrl 再 get("")：HttpTransport 会把空路径拼成 "/"，
            // 变成 /v1/usage/ —— ttyai 这类网关对尾斜杠回 404（真机踩过）。
            HttpTransport t = new HttpTransport(base, apiKey, 3000, 8000);
            HttpTransport.Response r = t.get(suffix);
            if (!r.ok()) return null;
            Object parsed = Json.read(r.body);
            if (!(parsed instanceof Map)) return null;
            return parse((Map<?, ?>) parsed, suffix);
        } catch (Throwable t) {
            return null;
        }
    }

    /**
     * 解析各种网关的响应。
     *
     * <p>认三种写法：</p>
     * <ul>
     *   <li>{@code {quota:{used}, remaining, unit}}（ttyai.cc）</li>
     *   <li>{@code {used, remaining}}（简化版）</li>
     *   <li>{@code {total_usage}}（OpenAI 官方口径，单位是「分」，这里原样记）</li>
     * </ul>
     */
    /** 解析响应体（公开以便单测；不涉及 I/O）。 */
    public static Snapshot parse(Map<?, ?> body, String path) {
        if (body == null) return null;
        String currency = str(body.get("unit"));
        if (currency.length() == 0) currency = "CNY";

        Object quota = body.get("quota");
        double used = num(body.get("used"));
        if (quota instanceof Map) {
            double qUsed = num(((Map<?, ?>) quota).get("used"));
            if (qUsed > 0) used = qUsed;
            String qUnit = str(((Map<?, ?>) quota).get("unit"));
            if (qUnit.length() > 0) currency = qUnit;
        }
        if (used <= 0) {
            // OpenAI 官方：total_usage 单位是「美分」
            double total = num(body.get("total_usage"));
            if (total > 0) {
                used = total / 100d;
                currency = "USD";
            }
        }
        double remaining = num(body.get("remaining"));
        if (body.get("remaining") == null) remaining = -1d;

        String plan = str(body.get("planName"));
        if (plan.length() == 0) plan = str(body.get("plan"));
        if (plan.length() == 0) plan = str(body.get("group"));

        // 两个数都缺失 → 不是账本接口
        if (used <= 0 && remaining < 0 && plan.length() == 0) return null;
        return new Snapshot(used, remaining, plan, currency, path);
    }

    /** 把快照写进账本。 */
    public static void apply(UsageLedger ledger, Snapshot s, long at) {
        if (ledger == null || s == null) return;
        ledger.upstream(s.used, s.remaining, s.plan, at);
    }

    /** 生成一条 {@code upstream} 来源的用量记录（金额来自账本，token 未知记 0）。 */
    public static UsageRecord toRecord(Snapshot s, double deltaCost, long at) {
        if (s == null) return null;
        return new UsageRecord(UsageRecord.SRC_UPSTREAM, s.plan, 0L, 0L, 0L, 0L,
                deltaCost, s.currency, at);
    }

    private static String trimSlash(String s) {
        String v = s == null ? "" : s.trim();
        while (v.endsWith("/")) v = v.substring(0, v.length() - 1);
        return v;
    }

    private static String str(Object v) {
        return v instanceof String ? ((String) v).trim() : "";
    }

    private static double num(Object v) {
        if (v instanceof Number) return ((Number) v).doubleValue();
        if (v instanceof String) {
            try {
                return Double.parseDouble(((String) v).trim());
            } catch (Throwable t) {
                return 0d;
            }
        }
        return 0d;
    }
}

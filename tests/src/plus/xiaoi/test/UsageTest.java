/* SPDX-License-Identifier: Apache-2.0 */
package plus.xiaoi.test;

import java.util.List;
import java.util.Map;

import plus.xiaoi.module.Json;
import plus.xiaoi.module.core.UsageRecord;
import plus.xiaoi.sdk.xiaoi.UsageLedger;
import plus.xiaoi.sdk.xiaoi.UsageProbe;

/**
 * 用量计数的守护测试（纯 JVM）。
 *
 * <p>三个来源必须分开记——混在一起会得出「本地说 100 tokens、账本说 0.02 元」
 * 这种自相矛盾的数。这里逐条钉住：解析、聚合、环形缓冲的边界、上游账本解析。</p>
 */
public final class UsageTest {

    private UsageTest() {}

    public static int run() {
        openAiUsage();
        aggregate();
        ring();
        probeParse();
        probeNil();
        return T.report("UsageTest");
    }

    /** OpenAI 兼容的 usage 段：三个 token 数与 reasoning/cached 明细。 */
    private static void openAiUsage() {
        String raw = "{\"prompt_tokens\":33,\"completion_tokens\":32,"
                + "\"completion_tokens_details\":{\"reasoning_tokens\":32},"
                + "\"prompt_tokens_details\":{\"cached_tokens\":8},"
                + "\"total_tokens\":65}";
        Map<?, ?> usage = (Map<?, ?>) Json.read(raw);
        UsageRecord r = UsageRecord.fromOpenAiUsage(usage, UsageRecord.SRC_LOCAL,
                "deepseek-v4.1-flash", 1000L);
        T.ok("能解析 usage", r != null);
        T.eq("prompt", Long.valueOf(33), Long.valueOf(r.promptTokens));
        T.eq("completion", Long.valueOf(32), Long.valueOf(r.completionTokens));
        T.eq("reasoning", Long.valueOf(32), Long.valueOf(r.reasoningTokens));
        T.eq("cached", Long.valueOf(8), Long.valueOf(r.cachedTokens));
        T.eq("total 不含 cached 重复计", Long.valueOf(97), Long.valueOf(r.totalTokens()));
        T.eq("model 透传", "deepseek-v4.1-flash", r.model);
        T.eq("来源", UsageRecord.SRC_LOCAL, r.source);

        // 没有 usage → null，绝不编造
        T.eq("无 usage 返回 null", null, UsageRecord.fromOpenAiUsage(null, "local", "m", 0L));
        T.eq("空段返回 null", null,
                UsageRecord.fromOpenAiUsage((Map<?, ?>) Json.read("{}"), "local", "m", 0L));

        // 顶层 reasoning_tokens（有些网关这么放）
        Map<?, ?> flat = (Map<?, ?>) Json.read(
                "{\"prompt_tokens\":5,\"completion_tokens\":7,\"reasoning_tokens\":3}");
        UsageRecord fr = UsageRecord.fromOpenAiUsage(flat, "upstream", "m", 0L);
        T.eq("顶层 reasoning 也认", Long.valueOf(3), Long.valueOf(fr.reasoningTokens));

        // 未知来源一律归 local（保守：不冒充更权威的来源）
        T.eq("未知来源归 local", UsageRecord.SRC_LOCAL,
                new UsageRecord("bogus", "m", 1, 1, 0, 0, 0, "CNY", 0L).source);
        // 负数归零
        UsageRecord neg = new UsageRecord("local", "m", -5, -1, 0, 0, -3, "", 0L);
        T.eq("负数 prompt 归零", Long.valueOf(0), Long.valueOf(neg.promptTokens));
        T.eq("负数 cost 归零", Double.valueOf(0), Double.valueOf(neg.cost));
        T.eq("空币种默认 CNY", "CNY", neg.currency);
    }

    /** 聚合：同来源同模型合并，不同来源分开。 */
    private static void aggregate() {
        List<UsageRecord> list = new java.util.ArrayList<UsageRecord>();
        list.add(new UsageRecord("local", "a", 10, 5, 0, 0, 0, "CNY", 1L));
        list.add(new UsageRecord("local", "a", 20, 5, 2, 0, 0, "CNY", 2L));
        list.add(new UsageRecord("local", "b", 1, 1, 0, 0, 0, "CNY", 3L));
        list.add(new UsageRecord("upstream", "a", 0, 0, 0, 0, 0.5, "CNY", 4L));
        list.add(null); // 混入 null 不该炸

        List<UsageRecord.Total> totals = UsageRecord.aggregate(list);
        T.eq("聚合出三组", Integer.valueOf(3), Integer.valueOf(totals.size()));
        T.eq("第一组是 local/a（先出现先排）", "local", totals.get(0).source);
        T.eq("local/a calls", Long.valueOf(2), Long.valueOf(totals.get(0).calls));
        T.eq("local/a prompt", Long.valueOf(30), Long.valueOf(totals.get(0).promptTokens));
        T.eq("local/a total", Long.valueOf(42), Long.valueOf(totals.get(0).totalTokens()));
        T.eq("local/b 单独一组", "b", totals.get(1).model);
        T.eq("upstream 与 local 分开", "upstream", totals.get(2).source);
        T.eq("upstream 只有钱", Double.valueOf(0.5), Double.valueOf(totals.get(2).cost));

        Map<String, Object> flat = totals.get(0).toMap();
        T.eq("toMap 带 totalTokens", Long.valueOf(42), flat.get("totalTokens"));
        T.eq("toMap 带 calls", Long.valueOf(2), flat.get("calls"));
    }

    /** 环形缓冲：写满后丢最旧，recent 从旧到新。 */
    private static void ring() {
        UsageLedger ledger = new UsageLedger(3);
        T.eq("初始为空", Integer.valueOf(0), Integer.valueOf(ledger.size()));

        ledger.record(new UsageRecord("local", "m", 1, 0, 0, 0, 0, "CNY", 1L));
        ledger.record(new UsageRecord("local", "m", 2, 0, 0, 0, 0, "CNY", 2L));
        ledger.record(new UsageRecord("local", "m", 4, 0, 0, 0, 0, "CNY", 3L));
        T.eq("写满 3 条", Integer.valueOf(3), Integer.valueOf(ledger.size()));
        List<UsageRecord> all = ledger.recent(0);
        T.eq("recent 按时间从旧到新", Long.valueOf(1), Long.valueOf(all.get(0).promptTokens));

        ledger.record(new UsageRecord("local", "m", 8, 0, 0, 0, 0, "CNY", 4L));
        T.eq("超出容量仍为 3", Integer.valueOf(3), Integer.valueOf(ledger.size()));
        List<UsageRecord> tail = ledger.recent(3);
        T.eq("丢掉最旧的一条", Long.valueOf(2), Long.valueOf(tail.get(0).promptTokens));
        T.eq("留下最新的一条", Long.valueOf(8), Long.valueOf(tail.get(2).promptTokens));

        T.eq("recent(1) 只给最新", Long.valueOf(8),
                Long.valueOf(ledger.recent(1).get(0).promptTokens));

        ledger.clear();
        T.eq("clear 后为空", Integer.valueOf(0), Integer.valueOf(ledger.size()));
        T.eq("clear 后 recent 空", Integer.valueOf(0), Integer.valueOf(ledger.recent(0).size()));

        // 未写满时 start 必须是 0（之前 ring 从 next 起读的 bug 会让顺序错乱）
        UsageLedger half = new UsageLedger(5);
        half.record(new UsageRecord("local", "m", 11, 0, 0, 0, 0, "CNY", 1L));
        half.record(new UsageRecord("local", "m", 22, 0, 0, 0, 0, "CNY", 2L));
        T.eq("未写满按顺序", Long.valueOf(11), Long.valueOf(half.recent(0).get(0).promptTokens));

        // 上游账本
        ledger.upstream(15.69, 9.31, "Deepseek 官转Key", 99L);
        T.eq("上游已用", Double.valueOf(15.69), Double.valueOf(ledger.upstreamUsed()));
        T.eq("上游剩余", Double.valueOf(9.31), Double.valueOf(ledger.upstreamRemaining()));
        T.eq("上游套餐", "Deepseek 官转Key", ledger.upstreamPlan());
    }

    /** 网关账本的三种写法都要认。 */
    private static void probeParse() {
        // ttyai.cc 实测响应
        Map<?, ?> tty = (Map<?, ?>) Json.read(
                "{\"isValid\":true,\"planName\":\"Deepseek 官转Key\","
                        + "\"quota\":{\"limit\":0,\"unit\":\"CNY\",\"used\":15.69197},"
                        + "\"remaining\":9.30803,\"unit\":\"CNY\",\"used\":15.69197}");
        UsageProbe.Snapshot s = UsageProbe.parse(tty, "/usage");
        T.ok("ttyai 账本能解析", s != null);
        T.eq("已用取 quota.used", Double.valueOf(15.69197), Double.valueOf(s.used));
        T.eq("剩余", Double.valueOf(9.30803), Double.valueOf(s.remaining));
        T.eq("套餐名", "Deepseek 官转Key", s.plan);
        T.eq("币种", "CNY", s.currency);

        // 简化版
        Map<?, ?> simple = (Map<?, ?>) Json.read("{\"used\":1.5,\"remaining\":8.5}");
        UsageProbe.Snapshot s2 = UsageProbe.parse(simple, "/usage");
        T.ok("简化版能解析", s2 != null);
        T.eq("简化版已用", Double.valueOf(1.5), Double.valueOf(s2.used));
        T.eq("没给剩余时为 -1（表示未知，不是 0）", Double.valueOf(-1),
                Double.valueOf(UsageProbe.parse((Map<?, ?>) Json.read("{\"used\":1.5}"), "/u")
                        .remaining));

        // OpenAI 官方口径：total_usage 是「美分」
        Map<?, ?> oai = (Map<?, ?>) Json.read("{\"total_usage\":250}");
        UsageProbe.Snapshot s3 = UsageProbe.parse(oai, "/dashboard/billing/usage");
        T.ok("OpenAI 口径能解析", s3 != null);
        T.eq("美分换美元", Double.valueOf(2.5), Double.valueOf(s3.used));
        T.eq("币种 USD", "USD", s3.currency);

        // 转成 upstream 记录时只带钱，不编造 token
        UsageRecord r = UsageProbe.toRecord(s, 0.01935, 5L);
        T.eq("来源标 upstream", UsageRecord.SRC_UPSTREAM, r.source);
        T.eq("upstream 不带 token", Long.valueOf(0), Long.valueOf(r.totalTokens()));
        T.eq("金额进 cost", Double.valueOf(0.01935), Double.valueOf(r.cost));
    }

    /** 不该被当成账本的响应一律返回 null。 */
    private static void probeNil() {
        T.eq("不是账本 → null", null,
                UsageProbe.parse((Map<?, ?>) Json.read("{\"error\":\"nope\"}"), "/usage"));
        T.eq("空对象 → null", null, UsageProbe.parse((Map<?, ?>) Json.read("{}"), "/usage"));
        T.eq("null 输入 → null", null, UsageProbe.parse(null, "/usage"));
        T.eq("空 baseUrl → null", null, UsageProbe.fetch("", "k"));
        T.eq("空 key → null", null, UsageProbe.fetch("https://api.ttyai.cc/v1", ""));
        T.eq("toRecord(null) → null", null, UsageProbe.toRecord(null, 1d, 0L));
        // apply 不该因 null 抛
        UsageProbe.apply(null, null, 0L);
        UsageProbe.apply(new UsageLedger(2), null, 0L);
        T.ok("apply 对 null 安全", true);
    }
}

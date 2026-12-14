/* SPDX-License-Identifier: Apache-2.0 */
package plus.xiaoi.sdk.xiaoi;

import java.util.ArrayList;
import java.util.List;

import plus.xiaoi.module.core.UsageRecord;

/**
 * 进程内的用量账本（纯 JVM，线程安全）。
 *
 * <p>只做三件事：</p>
 * <ol>
 *   <li>记一条 {@link UsageRecord}（容量满了丢最旧的——这是「最近的用量」，不是账单）；</li>
 *   <li>按「来源 × 模型」聚合；</li>
 *   <li>接收上游账本（中转站 {@code /v1/usage}）的快照，存成 {@code upstream} 来源的一条
 *       累计值——它没有逐次明细，只有总数，所以单独一类。</li>
 * </ol>
 *
 * <p>为什么容量有限：跑在小爱进程里，内存要可预期。默认 2000 条，按每次对话 1～2 条算
 * 够看最近上千次对话；真要长期统计应该由客户端拉走并落盘（那是下一版的事）。</p>
 */
public final class UsageLedger {

    /** 默认容量。 */
    public static final int DEFAULT_CAPACITY = 2000;

    private final UsageRecord[] ring;
    private int size;
    private int next;

    /** 上游账本快照（{@code /v1/usage} 的结果）；0 表示还没拉过。 */
    private volatile double upstreamUsed;
    private volatile double upstreamRemaining;
    private volatile String upstreamPlan = "";
    private volatile long upstreamAt;

    public UsageLedger() {
        this(DEFAULT_CAPACITY);
    }

    public UsageLedger(int capacity) {
        int n = capacity > 0 ? capacity : DEFAULT_CAPACITY;
        this.ring = new UsageRecord[n];
    }

    /** 记一条；null 忽略。 */
    public synchronized void record(UsageRecord r) {
        if (r == null) return;
        ring[next] = r;
        next = (next + 1) % ring.length;
        if (size < ring.length) size++;
    }

    /** 当前条数。 */
    public synchronized int size() {
        return size;
    }

    /**
     * 最近的记录（按时间从旧到新）。
     *
     * @param limit 最多返回多少条；{@code <= 0} 用容量上限
     */
    public synchronized List<UsageRecord> recent(int limit) {
        int want = limit > 0 ? Math.min(limit, size) : size;
        List<UsageRecord> out = new ArrayList<UsageRecord>(want);
        // next 指向「下一个要写的位置」，也就是最旧的那条
        int start = size == ring.length ? next : 0;
        int skip = size - want;
        for (int i = 0; i < size; i++) {
            int idx = (start + i) % ring.length;
            if (i < skip) continue;
            out.add(ring[idx]);
        }
        return out;
    }

    /** 全部记录的聚合（来源 × 模型）。上游账本不参与 token 聚合。 */
    public List<UsageRecord.Total> totals() {
        List<UsageRecord> snapshot;
        synchronized (this) {
            snapshot = recent(0);
        }
        return UsageRecord.aggregate(snapshot);
    }

    /**
     * 记录上游账本快照。
     *
     * @param used       已用金额（元）
     * @param remaining  剩余额度（元）；负数表示上游没给
     * @param plan       套餐名
     * @param at         拉取时间
     */
    public void upstream(double used, double remaining, String plan, long at) {
        this.upstreamUsed = used > 0 ? used : 0d;
        this.upstreamRemaining = remaining;
        this.upstreamPlan = plan == null ? "" : plan;
        this.upstreamAt = at;
    }

    public double upstreamUsed() {
        return upstreamUsed;
    }

    public double upstreamRemaining() {
        return upstreamRemaining;
    }

    public String upstreamPlan() {
        return upstreamPlan;
    }

    public long upstreamAt() {
        return upstreamAt;
    }

    /** 清空（切换模型/端点时用：旧账和新账混在一起没有意义）。 */
    public synchronized void clear() {
        for (int i = 0; i < ring.length; i++) ring[i] = null;
        size = 0;
        next = 0;
    }
}

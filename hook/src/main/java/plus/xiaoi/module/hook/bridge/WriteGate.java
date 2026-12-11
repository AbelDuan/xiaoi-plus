/* SPDX-License-Identifier: GPL-3.0 */
package plus.xiaoi.module.hook.bridge;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import plus.xiaoi.module.Json;
import plus.xiaoi.module.core.Contract;

/**
 * 写操作闸门：确认令牌 + 审计（纯 JVM）。
 *
 * <p>任何会改东西的工具都必须过这里。两步走：</p>
 * <ol>
 *   <li>第一次调用（不带令牌）→ 返回 {@code needsConfirmation} + 令牌 + 预览</li>
 *   <li>调用方确认后带令牌再调 → 执行，令牌一次性作废</li>
 * </ol>
 *
 * <p>为什么要有这一步：写操作是模型发起的。模型在「用户只是随口问了一句」的时候
 * 也可能调写工具；一次确认把「模型的意图」和「用户的意图」对齐，而且令牌里带着
 * 当时的参数，改参数就得重新确认。</p>
 *
 * <h3>为什么暂时没有幂等键</h3>
 *
 * <p>当前唯一的写操作是「记忆追加/替换」。追加本身有内容去重（同一段文字不会写
 * 两遍），替换是幂等的，所以重放不会造成二次伤害。真正需要幂等键的是
 * <b>非幂等动作</b>（发通知、开应用、打电话）——那批工具上线时必须先补
 * {@link #idempotent} 这套机制。</p>
 */
public final class WriteGate {

    /** 一次性确认凭证。 */
    public static final class Ticket {
        public final String token;
        public final String action;
        public final String payload;
        public final long expiresAt;

        Ticket(String token, String action, String payload, long expiresAt) {
            this.token = token;
            this.action = action;
            this.payload = payload;
            this.expiresAt = expiresAt;
        }
    }

    private final Map<String, Ticket> pending = new LinkedHashMap<String, Ticket>();
    private final List<Map<String, Object>> audit = new ArrayList<Map<String, Object>>();
    private final SecureRandom random = new SecureRandom();
    private final int auditCapacity;

    public WriteGate() {
        this(64);
    }

    public WriteGate(int auditCapacity) {
        this.auditCapacity = Math.max(8, auditCapacity);
    }

    /**
     * 签发一张确认凭证。
     *
     * @param action  动作标识（如 {@code memory.append}）
     * @param payload 规范化后的参数（用于审计与「参数变了要重新确认」）
     */
    public synchronized Ticket issue(String action, String payload, long nowMs) {
        sweep(nowMs);
        String token = hex(16);
        Ticket t = new Ticket(token, action, payload == null ? "" : payload,
                nowMs + Contract.CONFIRM_TTL_MS);
        pending.put(token, t);
        audit(action, "issued", "token=" + token.substring(0, 6) + "…");
        return t;
    }

    /**
     * 用令牌换执行许可（一次性）。
     *
     * @return 匹配的 ticket；令牌无效/过期/参数不符时返回 null（并在审计里留痕）
     */
    public synchronized Ticket redeem(String token, String action, String payload, long nowMs) {
        if (token == null || token.length() == 0) return null;
        sweep(nowMs);
        Ticket t = pending.get(token);
        if (t == null) {
            audit(action, "denied", "令牌无效或已使用");
            return null;
        }
        if (t.expiresAt < nowMs) {
            pending.remove(token);
            audit(action, "denied", "令牌过期");
            return null;
        }
        if (action != null && !action.equals(t.action)) {
            audit(action, "denied", "动作与令牌不匹配（令牌是 " + t.action + "）");
            return null;
        }
        if (payload != null && !payload.equals(t.payload)) {
            audit(action, "denied", "参数与确认时不一致，需重新确认");
            return null;
        }
        pending.remove(token);
        return t;
    }

    /** 记一条审计。 */
    public synchronized void audit(String action, String result, String detail) {
        Map<String, Object> row = Json.obj();
        row.put("t", System.currentTimeMillis());
        row.put("action", action == null ? "" : action);
        row.put("result", result == null ? "" : result);
        row.put("detail", detail == null ? "" : detail);
        audit.add(row);
        while (audit.size() > auditCapacity) {
            audit.remove(0);
        }
    }

    /** 最近 {@code limit} 条审计（新的在前）。 */
    public synchronized List<Object> auditRecent(int limit) {
        List<Object> out = Json.arr();
        int n = limit <= 0 ? audit.size() : Math.min(limit, audit.size());
        for (int i = audit.size() - 1; i >= 0 && out.size() < n; i--) {
            out.add(audit.get(i));
        }
        return out;
    }

    /** 待确认凭证数（诊断用）。 */
    public synchronized int pendingCount() {
        return pending.size();
    }

    // ------------------------------------------------------------- 内部

    private void sweep(long nowMs) {
        List<String> dead = new ArrayList<String>();
        for (Map.Entry<String, Ticket> e : pending.entrySet()) {
            if (e.getValue().expiresAt < nowMs) dead.add(e.getKey());
        }
        for (String k : dead) {
            pending.remove(k);
        }
    }

    private String hex(int bytes) {
        byte[] buf = new byte[bytes];
        random.nextBytes(buf);
        StringBuilder sb = new StringBuilder(bytes * 2);
        for (byte b : buf) {
            sb.append(Character.forDigit((b >> 4) & 0xF, 16));
            sb.append(Character.forDigit(b & 0xF, 16));
        }
        return sb.toString();
    }
}

/* SPDX-License-Identifier: Apache-2.0 */
package plus.xiaoi.module.core.hook;

/**
 * 改写决策（纯 JVM，无 Android / 无 Xposed）。
 *
 * <p>把「什么时候改写、什么时候不动」从 hook 代码里抽出来，单独可测。
 * 这里的每条规则都对应一个真实的失败模式：</p>
 *
 * <ul>
 *   <li><b>暂停不等于清空</b>：{@code enabled=false} 时返回 null（不改写），
 *       让请求回到小爱官方模型；而不是返回空串把小爱搞坏。</li>
 *   <li><b>空值不覆盖</b>：只填了 model 没填 baseUrl 时，不能把 baseUrl 改成空串，
 *       否则请求会打到不存在的地址。</li>
 *   <li><b>单项独立</b>：baseUrl / apiKey / model 三个 getter 各自判断，
 *       允许「只换模型、继续用官方端点」这种部分配置。</li>
 * </ul>
 */
public final class OverridePolicy {

    private OverridePolicy() {}

    /**
     * 决定某个 getter 是否应该被改写。
     *
     * @param enabled    显式启用位（暂停时一律不改写）
     * @param configured 配置里的目标值
     * @return 需要替换成的值；{@code null} = 不改写，保持小爱原值
     */
    public static String override(boolean enabled, String configured) {
        if (!enabled) return null;
        if (configured == null || configured.length() == 0) return null;
        return configured;
    }

    /**
     * 是否应该声明第三方 provider 标识。
     *
     * <p>只有启用且开启 marker 时才算，避免暂停态还在请求头里留痕。</p>
     */
    public static String providerId(boolean enabled, boolean marker, String id) {
        if (!enabled || !marker) return null;
        if (id == null || id.length() == 0) return null;
        return id;
    }

    /**
     * 第三方模型是否支持看图。
     *
     * <p>暂停态返回 false 表示「不覆盖」，让小爱用它自己的结论。</p>
     */
    public static boolean supportsVision(boolean enabled) {
        return enabled;
    }

    /**
     * 整体是否生效：显式开启，且至少 baseUrl + model 齐全。
     *
     * <p>三个字段都不全时即使 enabled=true 也不应工作——否则会把小爱
     * 指向一个不可用的端点。</p>
     */
    public static boolean active(boolean enabled, String baseUrl, String model) {
        if (!enabled) return false;
        return baseUrl != null && baseUrl.length() > 0
                && model != null && model.length() > 0;
    }
}

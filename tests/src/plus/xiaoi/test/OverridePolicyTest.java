/* SPDX-License-Identifier: Apache-2.0 */
package plus.xiaoi.test;

import plus.xiaoi.module.core.hook.OverridePolicy;

/**
 * 改写决策测试。
 *
 * <p>每条断言对应一个真实失败模式，不是凑数：</p>
 */
public final class OverridePolicyTest {

    private OverridePolicyTest() {}

    public static int run() {
        // ---------------------------------------------------------- 暂停不等于清空
        T.eq("暂停时不改写（返回 null）", null,
                OverridePolicy.override(false, "https://x"));
        T.eq("暂停 + 空值也不改写", null, OverridePolicy.override(false, ""));

        // ---------------------------------------------------------- 空值不覆盖
        T.eq("空串不覆盖", null, OverridePolicy.override(true, ""));
        T.eq("null 不覆盖", null, OverridePolicy.override(true, null));

        // ---------------------------------------------------------- 正常改写
        T.eq("启用 + 有值 → 改写", "https://x", OverridePolicy.override(true, "https://x"));
        T.eq("单项独立：只换 model", "m1", OverridePolicy.override(true, "m1"));

        // ---------------------------------------------------------- provider id
        T.eq("启用+marker → 有 id", "xiaoi-plus",
                OverridePolicy.providerId(true, true, "xiaoi-plus"));
        T.eq("未启用 → 无 id", null,
                OverridePolicy.providerId(false, true, "xiaoi-plus"));
        T.eq("marker 关 → 无 id", null,
                OverridePolicy.providerId(true, false, "xiaoi-plus"));
        T.eq("空 id → null", null, OverridePolicy.providerId(true, true, ""));

        // ---------------------------------------------------------- 视觉
        T.eq("启用时声明支持看图", true, OverridePolicy.supportsVision(true));
        T.eq("暂停时不覆盖视觉结论", false, OverridePolicy.supportsVision(false));

        // ---------------------------------------------------------- 整体生效判定
        T.eq("齐全才生效", true, OverridePolicy.active(true, "https://x", "m"));
        T.eq("没开不生效", false, OverridePolicy.active(false, "https://x", "m"));
        T.eq("缺 endpoint 不生效", false, OverridePolicy.active(true, "", "m"));
        T.eq("缺 model 不生效", false, OverridePolicy.active(true, "https://x", ""));
        T.eq("endpoint 为 null 不生效", false, OverridePolicy.active(true, null, "m"));
        T.eq("model 为 null 不生效", false, OverridePolicy.active(true, "https://x", null));

        return T.report("OverridePolicyTest");
    }
}

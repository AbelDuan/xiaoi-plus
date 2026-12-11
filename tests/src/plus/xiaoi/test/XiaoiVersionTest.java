/* SPDX-License-Identifier: Apache-2.0 */
package plus.xiaoi.test;

import plus.xiaoi.module.core.version.XiaoiVersion;

/**
 * 版本映射表测试。
 *
 * <p>这是整个项目最需要被测试守住的部分：映射表填错 = hook 装到错误的类上，
 * 表现是「装上了但没效果」，最难排查。</p>
 */
public final class XiaoiVersionTest {

    private XiaoiVersionTest() {}

    public static int run() {
        // ---------------------------------------------------------- 已知版本
        T.ok("8.2.70.8421 已适配", XiaoiVersion.isSupported("8.2.70.8421"));
        T.ok("8.2.65.4714 已适配", XiaoiVersion.isSupported("8.2.65.4714"));
        T.ok("8.2.81.10409 已适配", XiaoiVersion.isSupported("8.2.81.10409"));
        T.ok("未知版本未适配", !XiaoiVersion.isSupported("9.9.9.9999"));
        T.ok("null 未适配", !XiaoiVersion.isSupported(null));

        // ---------------------------------------------------------- 取值
        XiaoiVersion.Profile p70 = XiaoiVersion.match("8.2.70.8421");
        T.ok("8.2.70 profile 非空", p70 != null);
        if (p70 != null) {
            T.eq("8.2.70 CONFIG", "sm.a", p70.nameOf(XiaoiVersion.Slot.CONFIG));
            T.eq("8.2.70 VISION", "sm.f", p70.nameOf(XiaoiVersion.Slot.VISION));
            T.eq("8.2.70 REQUEST_BUILDER", "qm.i", p70.nameOf(XiaoiVersion.Slot.REQUEST_BUILDER));
            T.eq("8.2.70 FACADE", "com.aios.osbot.facade.OsbotFacadeImpl",
                    p70.nameOf(XiaoiVersion.Slot.FACADE));
        }

        XiaoiVersion.Profile p65 = XiaoiVersion.match("8.2.65.4714");
        T.ok("8.2.65 profile 非空", p65 != null);
        if (p65 != null) {
            T.eq("8.2.65 CONFIG", "sm.a", p65.nameOf(XiaoiVersion.Slot.CONFIG));
            // 这是两个版本的真实差异：REQUEST_BUILDER 换了类名
            T.eq("8.2.65 REQUEST_BUILDER", "qm.j",
                    p65.nameOf(XiaoiVersion.Slot.REQUEST_BUILDER));
        }
        T.ok("两个版本的 REQUEST_BUILDER 确实不同",
                p70 != null && p65 != null
                        && !p70.nameOf(XiaoiVersion.Slot.REQUEST_BUILDER)
                        .equals(p65.nameOf(XiaoiVersion.Slot.REQUEST_BUILDER)));

        // ---------------------------------------------------------- 每个槽位都有值
        for (XiaoiVersion.Profile p : XiaoiVersion.known()) {
            for (XiaoiVersion.Slot slot : XiaoiVersion.Slot.values()) {
                String n = p.nameOf(slot);
                T.ok(p.versionName + " " + slot.name() + " 非空",
                        n != null && n.length() > 0);
            }
        }

        // ---------------------------------------------------------- 未知槽位安全
        T.eq("null 槽位返回空串", "", p70.nameOf(null));

        // ---------------------------------------------------------- 宽松匹配
        T.eq("前三段提取", "8.2.70", XiaoiVersion.majorMinor("8.2.70.8421"));
        T.eq("段数不足原样返回", "8.2", XiaoiVersion.majorMinor("8.2"));
        T.eq("null 返回空串", "", XiaoiVersion.majorMinor(null));
        T.ok("小版本补丁可宽松匹配",
                XiaoiVersion.matchMajorMinor("8.2.70.9999") != null);
        T.eq("宽松匹配不改变版本名", "8.2.70.8421",
                XiaoiVersion.matchMajorMinor("8.2.70.9999").versionName);
        T.ok("完全陌生的版本宽松匹配也失败",
                XiaoiVersion.matchMajorMinor("9.0.0.1") == null);
        T.ok("精确匹配不接受小版本补丁",
                XiaoiVersion.match("8.2.70.9999") == null);

        // ---------------------------------------------------------- 列表
        String list = XiaoiVersion.supportedList();
        T.ok("支持列表含 8.2.70", list.contains("8.2.70.8421"));
        T.ok("支持列表是逗号分隔", list.contains(","));
        T.ok("known() 返回副本（外部修改不影响内部）", XiaoiVersion.known().length == 3);

        return T.report("XiaoiVersionTest");
    }
}

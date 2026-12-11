/* SPDX-License-Identifier: GPL-3.0 */
package plus.xiaoi.module.hook.bridge;

/**
 * 工具暴露档位（纯 JVM）。
 *
 * <p>为什么需要它：8771 同时服务两类调用方——<b>小爱自己</b>（通过「个人 MCP 服务」
 * 自动注册）和<b>外部客户端</b>（adb 转发 / 桌面上带令牌的 AI）。前者是语音助手，
 * 不该让它有能力改自己的配置或执行任意指令；后者是操作者本人。</p>
 *
 * <p>所以按 URL 上的 {@code ?profile=} 分级，且<b>默认最小权限</b>：</p>
 * <ul>
 *   <li>{@code readonly}（默认）：只看不写。小爱注册的就是这个</li>
 *   <li>{@code full}：包含写类与指令类工具，必须显式声明</li>
 * </ul>
 *
 * <p>默认取 {@code readonly} 而不是 {@code full} 是刻意的：URL 写错、参数漏传、
 * 别人抄了一段配置，失败方向都应该是「少给权限」而不是「多给权限」。</p>
 */
public final class ToolProfile {

    /** 只读档：默认值。 */
    public static final String READONLY = "readonly";
    /** 完整档：含写类与指令类工具。 */
    public static final String FULL = "full";

    private final boolean full;

    private ToolProfile(boolean full) {
        this.full = full;
    }

    public static final ToolProfile READONLY_PROFILE = new ToolProfile(false);
    public static final ToolProfile FULL_PROFILE = new ToolProfile(true);

    /**
     * 解析 {@code ?profile=} 的值。
     *
     * <p>只有明确写 {@code full} 才给完整档；其它任何值（含 null、空串、拼错）
     * 一律只读。</p>
     */
    public static ToolProfile parse(String raw) {
        if (raw == null) return READONLY_PROFILE;
        return FULL.equalsIgnoreCase(raw.trim()) ? FULL_PROFILE : READONLY_PROFILE;
    }

    public boolean isFull() {
        return full;
    }

    public String name() {
        return full ? FULL : READONLY;
    }

    @Override
    public String toString() {
        return name();
    }
}

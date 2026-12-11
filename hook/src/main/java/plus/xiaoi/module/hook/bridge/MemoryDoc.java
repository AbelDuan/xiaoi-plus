/* SPDX-License-Identifier: GPL-3.0 */
package plus.xiaoi.module.hook.bridge;

import java.util.ArrayList;
import java.util.List;

/**
 * 记忆文档的按小节读写（纯 JVM，无 I/O）。
 *
 * <p>小爱的记忆是 Markdown：{@code MEMORY.md} 是完整记录（16 KB 量级），
 * {@code outline.md} 是注入用的摘要。格式固定为</p>
 *
 * <pre>
 * # 用户画像
 *
 * ## 基本信息
 * - 常驻广州……
 *
 * ## 健康状况
 * - 处于减脂期……
 * </pre>
 *
 * <p>所以「读写某一段」= 按 {@code ## } 切小节。三条设计原则：</p>
 * <ul>
 *   <li><b>只动目标小节</b>：别的标题、别的条目、`#` 大标题一律原样保留</li>
 *   <li><b>追加幂等</b>：同一段文字已经在里边就不再写一遍——记忆被 AI 反复
 *       「补充」是最容易膨胀的地方</li>
 *   <li><b>小节不存在就新建</b>：追加到一个还没出现的小节时，在文末建它，
 *       而不是静默丢弃</li>
 * </ul>
 *
 * <p>IO 由调用方负责（宿主用原子替换写盘），这里只管字符串。</p>
 */
public final class MemoryDoc {

    /** 完整记忆文件。 */
    public static final String FILE_MEMORY = "MEMORY.md";
    /** 注入用摘要。 */
    public static final String FILE_OUTLINE = "outline.md";

    private static final String H2 = "## ";

    private MemoryDoc() {}

    /** 归一化文件名；不认识的返回 null。 */
    public static String normalizeFile(String raw) {
        if (raw == null) return FILE_MEMORY;
        String v = raw.trim();
        if (v.length() == 0) return FILE_MEMORY;
        if ("MEMORY".equalsIgnoreCase(v) || FILE_MEMORY.equalsIgnoreCase(v)) return FILE_MEMORY;
        if ("OUTLINE".equalsIgnoreCase(v) || FILE_OUTLINE.equalsIgnoreCase(v)) return FILE_OUTLINE;
        return null;
    }

    /** 所有 `## ` 小节的标题（按出现顺序）。 */
    public static List<String> sections(String markdown) {
        List<String> out = new ArrayList<String>();
        for (String line : lines(markdown)) {
            String h = heading(line);
            if (h != null) out.add(h);
        }
        return out;
    }

    /**
     * 读一个小节的正文。
     *
     * @param limit 最多返回多少条非空行；{@code <=0} 不限
     * @return 正文（行之间用 {@code \n}）；小节不存在返回空串
     */
    public static String readSection(String markdown, String section, int limit) {
        List<String> body = bodyOf(markdown, section);
        if (body == null) return "";
        StringBuilder sb = new StringBuilder();
        int count = 0;
        for (String line : body) {
            if (line.trim().length() == 0) continue;
            if (limit > 0 && count >= limit) break;
            if (sb.length() > 0) sb.append('\n');
            sb.append(line);
            count++;
        }
        return sb.toString();
    }

    /**
     * 往小节末尾追加内容（幂等）。
     *
     * @return 新的完整文档；内容已存在时返回原串
     */
    public static String append(String markdown, String section, String text) {
        String block = clean(text);
        if (block.length() == 0) return markdown;
        String md = markdown == null ? "" : markdown;

        List<String> body = bodyOf(md, section);
        if (body == null) {
            // 小节不存在：在文末新建
            StringBuilder sb = new StringBuilder(md);
            if (sb.length() > 0 && sb.charAt(sb.length() - 1) != '\n') sb.append('\n');
            if (sb.length() > 0) sb.append('\n');
            sb.append(H2).append(section.trim()).append('\n');
            sb.append(block);
            if (block.charAt(block.length() - 1) != '\n') sb.append('\n');
            return sb.toString();
        }
        // 幂等：该段文字已经在小节里
        if (readSection(md, section, 0).contains(block)) return md;

        int start = indexOfHeading(md, section);
        int bodyStart = start + lineLengthAt(md, start);
        int bodyEnd = endOfSection(md, bodyStart);
        return splice(md.substring(0, bodyEnd), block, md.substring(bodyEnd));
    }

    /**
     * 整体替换一个小节的内容（幂等）。
     *
     * @return 新的完整文档；小节不存在时等同于追加
     */
    public static String replace(String markdown, String section, String text) {
        String block = clean(text);
        if (block.length() == 0) return markdown;
        String md = markdown == null ? "" : markdown;

        int start = indexOfHeading(md, section);
        if (start < 0) return append(md, section, block);

        int bodyStart = start + lineLengthAt(md, start);
        int bodyEnd = endOfSection(md, bodyStart);
        if (readSection(md, section, 0).equals(block)) return md;

        return splice(md.substring(0, bodyStart), block, md.substring(bodyEnd));
    }

    // ------------------------------------------------------------- 内部

    /** 把一段内容拼进 head 与 tail 之间，保证两侧都有换行分隔。 */
    private static String splice(String head, String block, String tail) {
        StringBuilder sb = new StringBuilder(head.length() + block.length() + tail.length() + 4);
        sb.append(head);
        if (sb.length() > 0 && sb.charAt(sb.length() - 1) != '\n') sb.append('\n');
        sb.append(block);
        if (sb.charAt(sb.length() - 1) != '\n') sb.append('\n');
        if (tail.length() > 0) {
            if (tail.charAt(0) != '\n') sb.append('\n');
            sb.append(tail);
        }
        return sb.toString();
    }

    /** 标题行解析：`## xxx` → `xxx`；不是 H2 返回 null。 */
    private static String heading(String line) {
        String t = line.trim();
        if (!t.startsWith(H2)) return null;
        // `###` 不算 H2 小节
        if (t.startsWith("###")) return null;
        String name = t.substring(H2.length()).trim();
        return name.length() == 0 ? null : name;
    }

    private static List<String> bodyOf(String markdown, String section) {
        String md = markdown == null ? "" : markdown;
        int start = indexOfHeading(md, section);
        if (start < 0) return null;
        int bodyStart = start + lineLengthAt(md, start);
        int bodyEnd = endOfSection(md, bodyStart);
        List<String> out = new ArrayList<String>();
        for (String line : lines(md.substring(bodyStart, bodyEnd))) {
            out.add(line);
        }
        return out;
    }

    /** 小节标题所在行的起始偏移；不存在返回 -1。 */
    private static int indexOfHeading(String md, String section) {
        int pos = 0;
        while (pos < md.length()) {
            int end = md.indexOf('\n', pos);
            if (end < 0) end = md.length();
            String line = md.substring(pos, end);
            String h = heading(line);
            if (h != null && h.equals(section.trim())) return pos;
            pos = end + 1;
        }
        return -1;
    }

    /** 从行首到下一个 H2 标题（或文末）的结束偏移。 */
    private static int endOfSection(String md, int bodyStart) {
        int pos = bodyStart;
        while (pos < md.length()) {
            int end = md.indexOf('\n', pos);
            if (end < 0) end = md.length();
            String line = md.substring(pos, end);
            if (heading(line) != null) {
                // 回退到这一行的行首（含前面可能有的空行分隔，交由调用方处理）
                return pos;
            }
            pos = end + 1;
        }
        return md.length();
    }

    /** 行（含换行符）的长度；用于跳过标题行。 */
    private static int lineLengthAt(String md, int lineStart) {
        int end = md.indexOf('\n', lineStart);
        return end < 0 ? md.length() - lineStart : end - lineStart + 1;
    }

    private static String[] lines(String s) {
        if (s == null || s.length() == 0) return new String[0];
        return s.split("\n", -1);
    }

    /** 去掉首尾空白行，保留内部换行。 */
    private static String clean(String text) {
        if (text == null) return "";
        String[] ls = text.split("\n", -1);
        int from = 0;
        int to = ls.length;
        while (from < to && ls[from].trim().length() == 0) from++;
        while (to > from && ls[to - 1].trim().length() == 0) to--;
        StringBuilder sb = new StringBuilder();
        for (int i = from; i < to; i++) {
            if (sb.length() > 0) sb.append('\n');
            sb.append(ls[i]);
        }
        return sb.toString();
    }
}

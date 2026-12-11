/* SPDX-License-Identifier: GPL-3.0 */
package plus.xiaoi.test;

import java.util.List;

import plus.xiaoi.module.hook.bridge.MemoryDoc;

/**
 * 记忆文档按小节读写的纯逻辑测试。
 *
 * <p>这块写错的代价是<b>用户的记忆被改坏</b>——不可逆、且没备份。所以宁可
 * 把边界都钉住：不能动别的小节、不能重复追加、小节不存在要新建而不是丢弃。</p>
 */
public final class MemoryDocTest {

    private MemoryDocTest() {}

    private static final String DOC = "# 用户画像\n"
            + "\n"
            + "## 基本信息\n"
            + "- 常驻广州\n"
            + "- 在读大学\n"
            + "\n"
            + "## 健康状况\n"
            + "- 减脂期\n"
            + "\n"
            + "## 兴趣爱好\n"
            + "- 听歌\n";

    public static int run() {
        parsing();
        appending();
        replacing();
        edges();
        return T.report("MemoryDocTest");
    }

    private static void parsing() {
        List<String> s = MemoryDoc.sections(DOC);
        T.eq("小节数", 3, s.size());
        T.eq("第一个小节", "基本信息", s.get(0));
        T.eq("最后一个小节", "兴趣爱好", s.get(2));

        T.eq("读小节全文", "- 常驻广州\n- 在读大学",
                MemoryDoc.readSection(DOC, "基本信息", 0));
        T.eq("limit 截断", "- 常驻广州", MemoryDoc.readSection(DOC, "基本信息", 1));
        T.eq("不存在的小节返回空", "", MemoryDoc.readSection(DOC, "没有这个", 0));
    }

    private static void appending() {
        String out = MemoryDoc.append(DOC, "兴趣爱好", "- 刷抖音");
        T.ok("追加进了目标小节", MemoryDoc.readSection(out, "兴趣爱好", 0).contains("刷抖音"));
        T.ok("其他小节原样保留", out.contains("- 常驻广州") && out.contains("- 减脂期"));
        T.ok("大标题保留", out.startsWith("# 用户画像"));
        T.eq("小节数不变", 3, MemoryDoc.sections(out).size());

        // 幂等：同样内容再追加一次不变
        String again = MemoryDoc.append(out, "兴趣爱好", "- 刷抖音");
        T.eq("重复追加不变", out, again);

        // 追加到不存在的小节 → 新建
        String created = MemoryDoc.append(DOC, "作息", "- 23 点睡");
        T.eq("新建后小节数 +1", 4, MemoryDoc.sections(created).size());
        T.ok("新小节在文末", created.trim().endsWith("- 23 点睡"));
        T.ok("原有内容还在", created.contains("- 减脂期"));

        // 多行文本
        String multi = MemoryDoc.append(DOC, "基本信息", "- 第一行\n- 第二行");
        T.ok("多行第一条", multi.contains("- 第一行"));
        T.ok("多行第二条", multi.contains("- 第二行"));
    }

    private static void replacing() {
        String out = MemoryDoc.replace(DOC, "健康状况", "- 增肌期");
        T.eq("替换后内容", "- 增肌期", MemoryDoc.readSection(out, "健康状况", 0));
        T.ok("替换不影响别的小节", out.contains("- 常驻广州") && out.contains("- 听歌"));
        T.ok("旧内容消失", !out.contains("- 减脂期"));

        // 替换相同内容 → 不变
        T.eq("替换相同内容不变", out, MemoryDoc.replace(out, "健康状况", "- 增肌期"));

        // 替换不存在的小节 → 等同于追加
        String created = MemoryDoc.replace(DOC, "计划", "- 每天跑步");
        T.eq("替换不存在的小节 = 新建", 4, MemoryDoc.sections(created).size());
    }

    private static void edges() {
        T.eq("空文档追加建出小节", "## 新\n- x\n",
                MemoryDoc.append("", "新", "- x"));
        T.eq("空内容不改文档", DOC, MemoryDoc.append(DOC, "基本信息", "   \n  "));
        T.eq("空内容不替换", DOC, MemoryDoc.replace(DOC, "基本信息", ""));

        // ### 不是 ## 小节
        String deep = "## 甲\n### 子标题\n- a\n## 乙\n- b\n";
        T.eq("### 不算小节", 2, MemoryDoc.sections(deep).size());
        T.eq("### 内容算在父小节里", "### 子标题\n- a",
                MemoryDoc.readSection(deep, "甲", 0));

        // 文件名归一化
        T.eq("MEMORY → MEMORY.md", "MEMORY.md", MemoryDoc.normalizeFile("MEMORY"));
        T.eq("outline → outline.md", "outline.md", MemoryDoc.normalizeFile("outline"));
        T.eq("空 → MEMORY.md", "MEMORY.md", MemoryDoc.normalizeFile(""));
        T.eq("未知 → null", null, MemoryDoc.normalizeFile("PASSWORD"));

        // 中文与 emoji 不应破坏结构
        String cn = MemoryDoc.append(DOC, "基本信息", "- 昵称「轩辕落雪」🙂");
        T.ok("中文与 emoji 写入", cn.contains("轩辕落雪"));
        T.eq("结构仍完整", 3, MemoryDoc.sections(cn).size());
    }
}

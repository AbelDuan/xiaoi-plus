/* SPDX-License-Identifier: Apache-2.0 */
package plus.xiaoi.sdk.server;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 工具注册表：宿主把要暴露的工具登记进来，协议层按档位过滤。
 *
 * <p>刻意做成「有序 + 只读」：{@code tools/list} 的顺序就是登记顺序（客户端按序展示），
 * 而运行期不允许增删（没有 {@code listChanged} 的能力声明，改了就与协议不符）。</p>
 */
public final class ToolRegistry {

    private final List<McpTool> tools;

    private ToolRegistry(List<McpTool> tools) {
        this.tools = Collections.unmodifiableList(tools);
    }

    /** 按登记顺序构建；重名视为编程错误，直接抛。 */
    public static ToolRegistry of(McpTool... tools) {
        List<McpTool> list = new ArrayList<McpTool>();
        Map<String, McpTool> seen = new LinkedHashMap<String, McpTool>();
        if (tools != null) {
            for (McpTool t : tools) {
                if (t == null || t.name() == null || t.name().trim().length() == 0) {
                    throw new IllegalArgumentException("工具必须有非空名字");
                }
                if (seen.put(t.name(), t) != null) {
                    throw new IllegalArgumentException("工具重名：" + t.name());
                }
                list.add(t);
            }
        }
        return new ToolRegistry(list);
    }

    /** 全部工具（登记顺序）。 */
    public List<McpTool> all() {
        return tools;
    }

    /** 给定档位下可见的工具。 */
    public List<McpTool> visible(ToolProfile profile) {
        ToolProfile p = profile == null ? ToolProfile.READONLY_PROFILE : profile;
        List<McpTool> out = new ArrayList<McpTool>();
        for (McpTool t : tools) {
            if (t.readonly() || p.isFull()) out.add(t);
        }
        return out;
    }

    /** 按名字找；没有返回 null。 */
    public McpTool find(String name) {
        for (McpTool t : tools) {
            if (t.name().equals(name)) return t;
        }
        return null;
    }
}

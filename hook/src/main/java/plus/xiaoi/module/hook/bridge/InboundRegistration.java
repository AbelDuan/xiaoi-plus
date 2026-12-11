/* SPDX-License-Identifier: GPL-3.0 */
package plus.xiaoi.module.hook.bridge;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import plus.xiaoi.module.Json;

/**
 * 把小爱的「个人 MCP 服务」配置文件合成新内容（纯 JVM，无 I/O）。
 *
 * <p>被改的文件是 {@code <小爱 filesDir>/mcp/mcp_servers.json}，格式：</p>
 *
 * <pre>
 * {"servers":[
 *   {"name":"xiaoai","url":"http://127.0.0.1:8771/mcp","headers":{"Authorization":"Bearer t"}}
 * ]}
 * </pre>
 *
 * <p>三条铁律：</p>
 * <ul>
 *   <li><b>只动自己那一条</b>：按 {@code name} 匹配，其它服务商条目原样保留
 *       （用户可能同时挂了别的 MCP 服务器）</li>
 *   <li><b>解析失败返回 null</b>：调用方据此放弃写入。宁可这次不注册，
 *       也不能把小爱正在用的配置写坏</li>
 *   <li><b>内容没变就返回原串</b>：调用方据此跳过写盘，避免无意义地反复
 *       触发小爱读配置</li>
 * </ul>
 *
 * <p>合并逻辑放在这里而不是 Android 侧，是为了能在桌面 JVM 上直接单测——
 * 这个函数写错的代价是小爱的个人 MCP 列表整个废掉。</p>
 */
public final class InboundRegistration {

    /** 我们在小爱配置里的名字。改它等于让旧条目变成孤儿，别改。 */
    public static final String NAME = "xiaoi-plus";

    /**
     * 注册给小爱的路径：显式带只读档。
     *
     * <p>小爱是语音助手，不该有改配置/写记忆的权限。显式写出来而不是靠默认值，
     * 是因为这个 URL 会被抄来抄去——写清楚意图，抄的人也不会抄错。</p>
     */
    public static final String READONLY_PATH = "/mcp?profile=readonly";

    private InboundRegistration() {}

    /**
     * 写入/更新我们的条目。
     *
     * @param current 文件原内容；{@code null} 或空串表示文件不存在
     * @param name    条目名
     * @param url     完整 URL（含端口）
     * @param token   鉴权令牌
     * @return 新内容；{@code null} = 原内容不合法，调用方必须放弃写入
     */
    public static String upsert(String current, String name, String url, String token) {
        Map<String, Object> root = parseStrict(current);
        if (root == null) return null;

        List<Object> servers = serversOf(root);
        if (servers == null) return null;

        Map<String, Object> entry = find(servers, name);
        if (entry == null) {
            entry = Json.obj();
            entry.put("name", name);
            servers.add(entry);
        }
        entry.put("url", url);
        entry.put("enabled", Boolean.TRUE);

        Map<String, Object> headers = newHeaders(entry);
        headers.put("Authorization", "Bearer " + (token == null ? "" : token));
        entry.put("headers", headers);

        // 小爱默认会给工具名加服务名前缀；对我们自己的工具没必要。
        if (!entry.containsKey("tool_prefix")) {
            entry.put("tool_prefix", Boolean.FALSE);
        }

        String next = Json.write(root);
        return next.equals(current) ? current : next;
    }

    /**
     * 移除我们的条目，其它服务商保留。
     *
     * @return 新内容；{@code null} = 解析失败；内容未变时返回原串
     */
    public static String remove(String current, String name) {
        if (current == null || current.trim().length() == 0) return current;
        Map<String, Object> root = parseStrict(current);
        if (root == null) return null;
        List<Object> servers = serversOf(root);
        if (servers == null) return null;

        boolean removed = false;
        for (int i = servers.size() - 1; i >= 0; i--) {
            Object o = servers.get(i);
            if (o instanceof Map && name.equals(Json.optString((Map<?, ?>) o, "name", ""))) {
                servers.remove(i);
                removed = true;
            }
        }
        if (!removed) return current;
        return Json.write(root);
    }

    // ------------------------------------------------------------- 内部

    /** 解析为对象；空内容视为「还没有文件」，给一个空骨架。 */
    private static Map<String, Object> parseStrict(String current) {
        if (current == null || current.trim().length() == 0) {
            Map<String, Object> fresh = Json.obj();
            fresh.put("servers", Json.arr());
            return fresh;
        }
        Object parsed;
        try {
            parsed = Json.read(current);
        } catch (Throwable t) {
            return null;
        }
        if (!(parsed instanceof Map)) return null;
        @SuppressWarnings("unchecked")
        Map<String, Object> root = (Map<String, Object>) parsed;
        return root;
    }

    /** 取 servers 数组；字段类型不对时返回 null（不认识就绝不改写）。 */
    private static List<Object> serversOf(Map<String, Object> root) {
        Object v = root.get("servers");
        if (v == null) {
            List<Object> fresh = Json.arr();
            root.put("servers", fresh);
            return fresh;
        }
        if (!(v instanceof List)) return null;
        @SuppressWarnings("unchecked")
        List<Object> servers = (List<Object>) v;
        return servers;
    }

    private static Map<String, Object> find(List<Object> servers, String name) {
        for (Object o : servers) {
            if (o instanceof Map
                    && name.equals(Json.optString((Map<?, ?>) o, "name", ""))) {
                @SuppressWarnings("unchecked")
                Map<String, Object> m = (Map<String, Object>) o;
                return m;
            }
        }
        return null;
    }

    /** 复用已有 headers 对象（可能还有别的自定义头），没有就新建。 */
    private static Map<String, Object> newHeaders(Map<String, Object> entry) {
        Object v = entry.get("headers");
        if (v instanceof Map) {
            @SuppressWarnings("unchecked")
            Map<String, Object> m = (Map<String, Object>) v;
            return m;
        }
        return Json.obj();
    }

    /** 便于测试/日志：列出配置里所有服务商名字。 */
    public static List<String> names(String current) {
        List<String> out = new ArrayList<String>();
        Map<String, Object> root = parseStrict(current);
        if (root == null) return out;
        List<Object> servers = serversOf(root);
        if (servers == null) return out;
        for (Object o : servers) {
            if (o instanceof Map) {
                String n = Json.optString((Map<?, ?>) o, "name", "");
                if (n.length() > 0) out.add(n);
            }
        }
        return out;
    }
}

/* SPDX-License-Identifier: Apache-2.0 */
package plus.xiaoi.module.core;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * 工具与参数的稳定名字（纯 JVM，无 android 依赖）。
 *
 * <p>工具名、参数名、档位、记忆操作这些「文档、App、服务端、第三方客户端都会引用」的
 * 字符串只在这里定义一次。散落在调用方手写的字符串是上一版最大的问题：改一个参数名
 * 要翻五处，漏一处就是运行时失败。</p>
 *
 * <p>稳定性承诺：这些值属于对外契约，<b>只增不改</b>。真要改名，旧名保留为别名。</p>
 */
public final class ToolCatalog {

    private ToolCatalog() {}

    // ------------------------------------------------------------- 档位

    /** 只读档：默认档位，小爱自动注册到自身 MCP 时用它（语音助手不该能改自己的配置）。 */
    public static final String PROFILE_READONLY = "readonly";

    /** 完整档：额外暴露写类工具（记忆写、热切换模型）。 */
    public static final String PROFILE_FULL = "full";

    // ------------------------------------------------------------- 工具名

    public static final String STATUS = "xiaoai_status";
    public static final String CONFIG = "xiaoai_config";
    public static final String LOGS = "xiaoai_logs";
    public static final String STATS = "xiaoai_stats";
    public static final String PROMPT = "xiaoai_prompt";
    /** token 消耗计数（本地 / 上游账本 / 官方差值）。只读档也有。 */
    public static final String USAGE = "xiaoai_usage";
    public static final String MEMORY = "xiaoai_memory";
    /** 模型连通性测试：发一次最小 chat 请求。不写配置，但会消耗一次极小额度。 */
    public static final String TEST_MODEL = "xiaoai_test_model";
    public static final String SWITCH_MODEL = "xiaoai_switch_model";

    // ------------------------------------------------------------- 记忆操作

    public static final String OP_GET = "get";
    public static final String OP_APPEND = "append";
    public static final String OP_REPLACE = "replace";

    // ------------------------------------------------------------- 参数名

    public static final String ARG_OP = "op";
    public static final String ARG_SECTION = "section";
    public static final String ARG_TEXT = "text";
    public static final String ARG_FILE = "file";
    public static final String ARG_LIMIT = "limit";
    public static final String ARG_SINCE = "since";
    public static final String ARG_DAYS = "days";
    public static final String ARG_MODEL = "model";
    /** 两步确认的令牌参数名。 */
    public static final String ARG_CONFIRM = "confirmToken";

    // ------------------------------------------------------------- 记忆文件

    /** 记忆正文文件（按 {@code ##} 小节）。 */
    public static final String FILE_MEMORY = "MEMORY";
    /** 记忆摘要/大纲文件。 */
    public static final String FILE_OUTLINE = "outline";

    // ------------------------------------------------------------- 分档清单

    /** 只读档暴露的工具。 */
    public static final List<String> READONLY = Collections.unmodifiableList(Arrays.asList(
            STATUS, CONFIG, LOGS, STATS, PROMPT, USAGE));

    /** 完整档在只读档之外额外暴露的工具（写类 + 有副作用但只在本机的）。 */
    public static final List<String> WRITE_EXTRA = Collections.unmodifiableList(Arrays.asList(
            MEMORY, TEST_MODEL, SWITCH_MODEL));

    /**
     * 给工具名加命名空间前缀。
     *
     * <p>小爱把本模块注册到自身 MCP 时会在名字前加「服务名__」，第三方若把本模块的
     * bridge 再包一层，也会遇到同样的前缀问题。前缀由调用方给全（含分隔符），
     * SDK 不猜分隔符。</p>
     */
    public static String withPrefix(String prefix, String tool) {
        if (prefix == null || prefix.length() == 0) return tool;
        if (tool == null || tool.length() == 0) return prefix;
        return prefix + tool;
    }

    /** MCP 端点路径；档位为空时用服务端默认（只读）。 */
    public static String mcpPath(String profile) {
        String p = profile == null ? "" : profile.trim();
        return p.length() == 0 ? "/mcp" : "/mcp?profile=" + p;
    }
}

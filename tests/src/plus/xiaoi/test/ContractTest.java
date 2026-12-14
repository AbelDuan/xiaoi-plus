/* SPDX-License-Identifier: Apache-2.0 */
package plus.xiaoi.test;

import plus.xiaoi.module.core.Contract;
import plus.xiaoi.module.core.ErrorCatalog;
import plus.xiaoi.module.core.SdkInfo;

/**
 * 契约常量与错误码表的守护测试。
 *
 * <p>这些值是对外契约，文档与客户端都会引用。被无意改动时应当有一条断言失败，
 * 而不是等别人连不上才发现。</p>
 */
public final class ContractTest {

    private ContractTest() {}

    /** 往上层目录找 gradle.properties，读一个 key；找不到返回空串。 */
    private static String readGradleProperty(String key) {
        java.io.File dir = new java.io.File(".").getAbsoluteFile();
        for (int i = 0; i < 4 && dir != null; i++) {
            java.io.File f = new java.io.File(dir, "gradle.properties");
            if (f.isFile()) {
                try {
                    java.util.List<String> lines = java.nio.file.Files.readAllLines(
                            f.toPath(), java.nio.charset.StandardCharsets.UTF_8);
                    for (String line : lines) {
                        String s = line.trim();
                        if (s.startsWith(key + "=")) {
                            return s.substring(key.length() + 1).trim();
                        }
                    }
                } catch (Throwable ignored) {
                    // 读不到就当作没有
                }
                return "";
            }
            dir = dir.getParentFile();
        }
        return "";
    }

    public static int run() {
        // ---------------------------------------------------------- 端口与协议
        T.eq("BRIDGE_PORT", Integer.valueOf(8771), Contract.BRIDGE_PORT);
        T.eq("MCP_PROTOCOL", "2025-03-26", Contract.MCP_PROTOCOL);

        // ---------------------------------------------------------- SDK 版本号
        T.ok("SdkInfo.VERSION 非空", SdkInfo.VERSION.length() > 0);
        T.eq("SdkInfo 与 Contract 的协议一致", Contract.MCP_PROTOCOL, SdkInfo.MCP_PROTOCOL);
        T.eq("display() 形如 xiaoi-sdk x.y.z", "xiaoi-sdk " + SdkInfo.VERSION, SdkInfo.display());
        // 与 gradle.properties 的 sdkVersion 比对：改了一个忘了另一个，这里会失败
        String declared = readGradleProperty("sdkVersion");
        if (declared.length() > 0) {
            T.eq("SdkInfo.VERSION 与 gradle.properties 一致", declared, SdkInfo.VERSION);
        } else {
            System.out.println("  --   跳过 sdkVersion 比对（找不到 gradle.properties）");
        }

        // ---------------------------------------------------------- HTTP 上限
        T.ok("MAX_BODY_BYTES 为正", Contract.MAX_BODY_BYTES > 0);
        T.ok("MAX_HEADER_LINE 为正", Contract.MAX_HEADER_LINE > 0);
        T.ok("MAX_HEADER_LINES 为正", Contract.MAX_HEADER_LINES > 0);

        // ---------------------------------------------------------- 缺省值不超过上限
        T.ok("LOGS 默认 ≤ 上限",
                Contract.LOGS_LIMIT_DEFAULT <= Contract.LOGS_LIMIT_MAX);
        T.ok("STATS 默认 ≤ 上限",
                Contract.STATS_DAYS_DEFAULT <= Contract.STATS_DAYS_MAX);
        T.ok("AUDIT 默认 ≤ 上限",
                Contract.AUDIT_LIMIT_DEFAULT <= Contract.AUDIT_LIMIT_MAX);
        T.ok("记忆注入行数 默认 ≤ 上限",
                Contract.MEMORY_INJECT_LINES_DEFAULT <= Contract.MEMORY_INJECT_LINES_MAX);
        T.ok("记忆读取 默认 ≤ 上限",
                Contract.MEMORY_GET_LIMIT_DEFAULT <= Contract.MEMORY_GET_LIMIT_MAX);
        T.ok("实时记忆 默认 ≤ 上限",
                Contract.MEMORY_LIVE_LIMIT_DEFAULT <= Contract.MEMORY_LIVE_LIMIT_MAX);

        // ---------------------------------------------------------- 超时与 TTL
        T.ok("确认令牌 TTL 为正", Contract.CONFIRM_TTL_MS > 0);
        T.ok("幂等 TTL 长于确认 TTL",
                Contract.IDEMPOTENCY_TTL_MS > Contract.CONFIRM_TTL_MS);
        T.ok("代问默认超时 ≤ 上限",
                Contract.ASK_TIMEOUT_DEFAULT_MS <= Contract.ASK_TIMEOUT_MAX_MS);

        // ---------------------------------------------------------- 错误目录
        for (ErrorCatalog.Code code : ErrorCatalog.Code.values()) {
            ErrorCatalog.Entry e = ErrorCatalog.of(code);
            T.ok("ErrorCatalog " + code + " 有条目", e != null);
            if (e != null) {
                T.ok("ErrorCatalog " + code + " 消息非空", e.message().length() > 0);
            }
        }
        T.eq("islandBlocked 无令牌 → NO_TOKEN",
                ErrorCatalog.Code.NO_TOKEN,
                ErrorCatalog.islandBlocked(false, true, true, true, 8771));
        T.eq("islandBlocked 关 MCP 服务 → MCP_OFF",
                ErrorCatalog.Code.MCP_OFF,
                ErrorCatalog.islandBlocked(true, false, true, true, 8771));
        T.eq("islandBlocked 一切正常 → null", null,
                ErrorCatalog.islandBlocked(true, true, true, true, 8771));

        return T.report("ContractTest");
    }
}

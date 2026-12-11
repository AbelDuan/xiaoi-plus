/* SPDX-License-Identifier: GPL-3.0 */
package plus.xiaoi.module.hook;

import java.util.List;
import java.util.Map;

import io.github.libxposed.api.XposedModule;
import plus.xiaoi.module.Json;
import plus.xiaoi.module.core.config.ModelPreferences;
import plus.xiaoi.module.core.config.TargetConfig;
import plus.xiaoi.module.hook.bridge.BridgeLog;
import plus.xiaoi.module.hook.bridge.LogRing;
import plus.xiaoi.module.hook.bridge.McpBridge;
import plus.xiaoi.module.hook.bridge.StatsCounter;

/**
 * 只读工具的数据来源：把「模块自己知道的事」整理成 JSON。
 *
 * <p>读配置走 <b>实时</b> {@code RemotePreferences}，不是启动时的快照——
 * 否则用户在设置页改了模型，能力桥还在报旧值，等于骗人。</p>
 *
 * <p>脱敏规则（沿用全局约定）：端点只给 host，密钥只给长度。工具输出会被
 * 模型看到，也可能被日志留下，任何一处泄露都是不可逆的。</p>
 */
final class HostTools implements McpBridge.Tools {

    private final XposedModule module;
    private final TargetConfig fallback;
    private final StatsCounter stats;

    HostTools(XposedModule module, TargetConfig fallback, StatsCounter stats) {
        this.module = module;
        this.fallback = fallback;
        this.stats = stats;
    }

    /** 实时配置；读不到时退回启动快照。 */
    private TargetConfig live() {
        try {
            Map<String, ?> fields = module.getRemotePreferences(ModelPreferences.GROUP).getAll();
            return ModelPreferences.decode(fields);
        } catch (Throwable t) {
            return fallback;
        }
    }

    @Override
    public boolean hooksActive() {
        return HookInstaller.coreActive();
    }

    @Override
    public Map<String, Object> status() {
        TargetConfig c = live();
        Map<String, Object> m = Json.obj();
        String core = NativeCore.version();
        m.put("coreVersion", core.length() == 0 ? "unavailable" : core);
        m.put("coreError", core.length() == 0 ? NativeCore.loadError() : "");
        m.put("hooksActive", HookInstaller.coreActive());
        m.put("redirectActive", NativeCore.safeIsActive(c.enabled, c.baseUrl, c.model));
        m.put("enabled", c.enabled);
        m.put("supportedVersions", NativeCore.safeSupportedList());
        m.put("bridgePort", Bridge.port());
        m.put("bridgeRunning", Bridge.running());
        m.put("note", HookInstaller.coreActive()
                ? "模型重定向已安装"
                : "重定向未安装（配置未启用、版本未适配，或内核不可用）");
        return m;
    }

    @Override
    public Map<String, Object> config() {
        TargetConfig c = live();
        Map<String, Object> m = Json.obj();
        m.put("enabled", c.enabled);
        m.put("endpointHost", hostOf(c.baseUrl));
        m.put("apiKeySet", c.apiKey.length() > 0);
        m.put("apiKeyChars", c.apiKey.length());
        m.put("model", c.model.length() == 0 ? "" : c.model);
        m.put("marker", c.marker);
        m.put("promptMode", c.promptMode);
        m.put("promptChars", c.promptText.length());
        m.put("promptHasPlaceholders", c.promptText.indexOf("{{") >= 0);
        m.put("bridgeEnabled", c.bridge);
        return m;
    }

    @Override
    public Map<String, Object> logs(int limit, long since) {
        Map<String, Object> m = Json.obj();
        List<LogRing.Entry> entries = BridgeLog.ring().snapshot(limit, since);
        List<Object> list = Json.arr();
        long maxSeq = since;
        for (LogRing.Entry e : entries) {
            Map<String, Object> row = Json.obj();
            row.put("seq", e.seq);
            row.put("t", e.t);
            row.put("level", e.level);
            row.put("msg", e.msg);
            list.add(row);
            if (e.seq > maxSeq) maxSeq = e.seq;
        }
        m.put("count", entries.size());
        m.put("entries", list);
        m.put("lastSeq", maxSeq);
        m.put("capacity", BridgeLog.ring().capacity());
        return m;
    }

    @Override
    public Map<String, Object> stats(int days) {
        Map<String, Object> m = Json.obj();
        m.put("summary", stats.summary());
        m.put("days", stats.snapshot(days, System.currentTimeMillis()));
        m.put("note", "统计的是能力桥 tools/call 次数，不是小爱的模型请求次数");
        return m;
    }

    /** 只取 host（含协议与端口），不泄露路径与查询参数。 */
    static String hostOf(String url) {
        if (url == null || url.length() == 0) return "";
        int scheme = url.indexOf("://");
        int start = scheme >= 0 ? scheme + 3 : 0;
        int end = url.indexOf('/', start);
        return end > 0 ? url.substring(0, end) : url;
    }
}

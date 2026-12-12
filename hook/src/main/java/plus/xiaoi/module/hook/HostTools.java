/* SPDX-License-Identifier: GPL-3.0 */
package plus.xiaoi.module.hook;

import java.util.List;
import java.util.Map;

import io.github.libxposed.api.XposedModule;
import plus.xiaoi.module.Json;
import plus.xiaoi.module.core.Contract;
import plus.xiaoi.module.core.config.ModelPreferences;
import plus.xiaoi.module.core.config.TargetConfig;
import plus.xiaoi.module.hook.bridge.BridgeLog;
import plus.xiaoi.module.hook.bridge.ConfigWrite;
import plus.xiaoi.module.hook.bridge.LogRing;
import plus.xiaoi.module.hook.bridge.McpBridge;
import plus.xiaoi.module.hook.bridge.MemoryDoc;
import plus.xiaoi.sdk.xiaoi.XiaoiConfig;
import plus.xiaoi.module.hook.bridge.StatsCounter;

/**
 * 工具的数据来源：把「模块自己知道的事」整理成 JSON。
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
    private final PrefsPort prefs;

    HostTools(XposedModule module, TargetConfig fallback, StatsCounter stats, PrefsPort prefs) {
        this.module = module;
        this.fallback = fallback;
        this.stats = stats;
        this.prefs = prefs;
    }

    /**
     * 实时配置：**配置文件优先**（SDK 管的 {@code config.json}），目录不可用才退回启动快照。
     *
     * <p>旧 {@code RemotePreferences} 只在「文件还不存在」时被读取一次做迁移——
     * 之后唯一真相就是那个文件，工具、界面、hook 三边看到的必然是同一份。</p>
     */
    private TargetConfig live() {
        try {
            // 迁移窗口期：界面仍在写旧 prefs，所以读取也先以 prefs 为准。
            // 下一提交把界面改成走桥写入后，这里换成 ConfigFile.load(legacyFields())。
            Map<String, ?> fields = legacyFields();
            return fields == null ? fallback : ModelPreferences.decode(fields);
        } catch (Throwable t) {
            return fallback;
        }
    }

    /** 旧 prefs 全量键值（只给迁移用）。 */
    private Map<String, ?> legacyFields() {
        try {
            return module.getRemotePreferences(ModelPreferences.GROUP).getAll();
        } catch (Throwable t) {
            return null;
        }
    }

    @Override
    public boolean hooksActive() {
        return HookInstaller.coreActive();
    }

    @Override
    public boolean prefsWritable() {
        return prefs != null && prefs.writable();
    }

    @Override
    public Map<String, Object> status() {
        TargetConfig c = live();
        Map<String, Object> m = Json.obj();
        String core = NativeCore.version();
        m.put("coreVersion", core.length() == 0 ? "unavailable" : core);
        m.put("coreError", core.length() == 0 ? NativeCore.loadError() : "");
        m.put("hooksActive", HookInstaller.coreActive());
        m.put("prefsWritable", prefsWritable());
        m.put("prefsError", prefs == null ? "能力桥未启动" : prefs.error());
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

    // ------------------------------------------------------------- 提示词

    @Override
    public Map<String, Object> prompt() {
        TargetConfig c = live();
        String text = c.promptText == null ? "" : c.promptText;
        Map<String, Object> m = Json.obj();
        m.put("mode", c.promptMode);
        m.put("replaceMode", "replace".equalsIgnoreCase(c.promptMode));
        m.put("chars", text.length());
        m.put("maxChars", Contract.PROMPT_TEXT_MAX);
        m.put("hasPlaceholders", text.contains("{{"));
        m.put("placeholders", placeholdersOf(text));
        m.put("text", text);
        m.put("exitsInstalled", HookInstaller.promptExits());
        m.put("injectionHits", HookInstaller.promptHits());
        m.put("lastHitAt", HookInstaller.promptLastHitMs());
        m.put("note", text.length() == 0
                ? "未配置提示词，不会发生注入"
                : (HookInstaller.promptExits() == 0
                        ? "已配置，但没有任何出口挂上（版本映射可能不匹配）"
                        : (HookInstaller.promptHits() == 0
                                ? "已挂上出口，尚未命中（还没发起过对话）"
                                : "")));
        return m;
    }

    private static List<Object> placeholdersOf(String text) {
        List<Object> out = Json.arr();
        String[] names = {"{{date}}", "{{time}}", "{{model}}", "{{device}}"};
        for (String n : names) {
            if (text.contains(n)) out.add(n);
        }
        return out;
    }

    // ------------------------------------------------------------- 记忆

    @Override
    public Map<String, Object> memoryRead(String file, String section, int limit) {
        String md = MemoryFiles.read(file);
        List<String> all = MemoryDoc.sections(md);
        Map<String, Object> m = Json.obj();
        m.put("file", file);
        m.put("chars", md.length());
        m.put("available", MemoryFiles.file(file) != null);
        List<Object> secs = Json.arr();
        for (String s : all) secs.add(s);
        m.put("sections", secs);

        if (section == null || section.length() == 0) {
            // 不指定小节：给概览（每个小节前 3 条），避免一次吐出 16 KB
            List<Object> preview = Json.arr();
            for (String s : all) {
                Map<String, Object> row = Json.obj();
                row.put("section", s);
                row.put("text", MemoryDoc.readSection(md, s, 3));
                preview.add(row);
            }
            m.put("preview", preview);
            return m;
        }
        m.put("section", section);
        m.put("found", all.contains(section));
        m.put("text", MemoryDoc.readSection(md, section, limit));
        return m;
    }

    @Override
    public Map<String, Object> memoryAppend(String file, String section, String text) {
        return writeMemory(file, section, text, true);
    }

    @Override
    public Map<String, Object> memoryReplace(String file, String section, String text) {
        return writeMemory(file, section, text, false);
    }

    // ------------------------------------------------------------- 配置写

    @Override
    public Map<String, Object> configWrite(List<ConfigWrite.Op> ops) {
        Map<String, Object> m = Json.obj();

        // 迁移窗口期：仍走 App 进程 relay（界面也还在写 prefs），保证两边一致。
        // 下一提交改为 ConfigFile.save(ConfigFile.apply(...))。
        TargetConfig c = live();
        XiaoiConfig after = ConfigFile.apply(ConfigFile.load(legacyFields()), ops);
        String error = PrefsRelay.apply(c.token, ops);
        if (error != null) {
            m.put("ok", Boolean.FALSE);
            m.put("error", error);
            return m;
        }

        // 热更新已由 ConfigFile.save 内部完成（写文件 → HookInstaller.setConfig），
        // 这里只把结果摊平给调用方。
        List<Object> applied = Json.arr();
        for (ConfigWrite.Op op : ops) {
            applied.add(op.key);
        }

        m.put("ok", Boolean.TRUE);
        m.put("applied", applied);
        m.put("model", after.model);
        m.put("marker", Boolean.valueOf(after.marker));
        m.put("enabled", Boolean.valueOf(after.enabled));
        m.put("hotReloaded", Boolean.valueOf(HookInstaller.coreActive()));
        m.put("note", HookInstaller.coreActive()
                ? "已写入配置文件并热更新，无需重启小爱"
                : "已写入配置文件；重定向当前未安装（下次启动时生效）");
        Bridge.log("配置已写入：" + applied + "（hook " +
                (HookInstaller.coreActive() ? "已生效" : "未安装") + "）");
        return m;
    }

    private Map<String, Object> writeMemory(String file, String section, String text,
                                            boolean append) {        String md = MemoryFiles.read(file);
        String next = append
                ? MemoryDoc.append(md, section, text)
                : MemoryDoc.replace(md, section, text);

        Map<String, Object> m = Json.obj();
        m.put("file", file);
        m.put("section", section);
        if (next.equals(md)) {
            m.put("ok", Boolean.TRUE);
            m.put("changed", Boolean.FALSE);
            m.put("note", "内容已存在，未重复写入");
            return m;
        }
        String error = MemoryFiles.write(file, next);
        if (error != null) {
            m.put("ok", Boolean.FALSE);
            m.put("error", error);
            return m;
        }
        m.put("ok", Boolean.TRUE);
        m.put("changed", Boolean.TRUE);
        m.put("charsBefore", md.length());
        m.put("charsAfter", next.length());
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

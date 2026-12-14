/* SPDX-License-Identifier: Apache-2.0 */
package plus.xiaoi.test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import plus.xiaoi.module.Json;
import plus.xiaoi.module.core.config.ModelPreferences;
import plus.xiaoi.module.hook.bridge.ConfigChannel;
import plus.xiaoi.sdk.xiaoi.ConfigStore;
import plus.xiaoi.sdk.xiaoi.Negotiation;
import plus.xiaoi.sdk.xiaoi.Owner;
import plus.xiaoi.sdk.xiaoi.XiaoiConfig;

/**
 * 配置文件与角色协商的守护测试（纯 JVM，真文件系统）。
 *
 * <p>覆盖：原子写（无残留 tmp）、备份、损坏文件回默认、校验规则、旧 prefs 迁移、
 * 进程内归属抢占、协商矩阵。</p>
 */
public final class ConfigStoreTest {

    private ConfigStoreTest() {}

    public static int run() throws Exception {
        Path tmp = Files.createTempDirectory("xiaoi-cfg");
        try {
            ConfigStore store = new ConfigStore(new File(tmp.toFile(), "xiaoi-plus"));

            // ---------------------------------------------------------- 缺失 → 默认
            XiaoiConfig empty = store.read();
            T.eq("缺文件时 enabled=false", Boolean.FALSE, empty.enabled);
            T.eq("缺文件时 vision=true", Boolean.TRUE, empty.vision);
            T.eq("缺文件时无错误", "", store.lastError());

            // ---------------------------------------------------------- 写入 → 回读
            XiaoiConfig cfg = XiaoiConfig.defaults()
                    .withModel(true, "https://api.deepseek.com/v1", "sk-test", "deepseek-chat")
                    .withPrompt("replace", "hi {{model}}")
                    .withBridge(true, "tok123");
            T.eq("首次写入成功", null, store.write(cfg));
            T.eq("文件已创建", Boolean.TRUE, store.exists());
            T.eq("临时文件已清理", Boolean.FALSE,
                    new File(store.dir(), "config.json.tmp").exists());

            XiaoiConfig back = store.read();
            T.eq("回读 enabled", Boolean.TRUE, back.enabled);
            T.eq("回读 model", "deepseek-chat", back.model);
            T.eq("回读 baseUrl", "https://api.deepseek.com/v1", back.baseUrl);
            T.eq("回读 apiKey", "sk-test", back.apiKey);
            T.eq("回读 promptMode", "replace", back.promptMode);
            T.eq("回读 promptText", "hi {{model}}", back.promptText);
            T.eq("回读 token", "tok123", back.token);
            T.eq("回读 version", Integer.valueOf(XiaoiConfig.SCHEMA), Integer.valueOf(back.version));
            T.ok("lastModified 非 0", store.lastModified() > 0);

            // ---------------------------------------------------------- 备份
            T.eq("二次写入成功", null, store.write(back.withPrompt("append", "x")));
            T.eq("备份已生成", Boolean.TRUE, store.backupFile().isFile());
            T.eq("回读新值", "x", store.read().promptText);

            // ---------------------------------------------------------- 损坏 → 默认 + 原因
            Files.write(store.file().toPath(), "{not json".getBytes(StandardCharsets.UTF_8));
            T.eq("损坏时回默认", Boolean.FALSE, store.read().enabled);
            T.ok("损坏时记录原因", store.lastError().length() > 0);

            // ---------------------------------------------------------- 校验
            T.ok("http 端点被拒",
                    XiaoiConfig.defaults().withModel(true, "http://x.com", "k", "m").validate() != null);
            T.ok("缺密钥被拒",
                    XiaoiConfig.defaults().withModel(true, "https://x.com", "", "m").validate() != null);
            T.eq("不启用时允许空端点", null,
                    XiaoiConfig.defaults().withModel(false, "", "", "").validate());
            T.ok("开 MCP 服务无 token 被拒",
                    XiaoiConfig.defaults().withBridge(true, "").validate() != null);
            T.ok("非法端点被拒", XiaoiConfig.checkBaseUrl("not a url") != null);
            T.eq("合法端点通过", null, XiaoiConfig.checkBaseUrl("https://api.x.com/v1"));
            T.ok("脱敏摘要不含密钥明文",
                    !XiaoiConfig.defaults().withModel(true, "https://x.com", "sk-secret", "m")
                            .toString().contains("sk-secret"));

            // ---------------------------------------------------------- 旧 prefs 迁移
            Map<String, Object> legacy = Json.obj();
            legacy.put("enabled", Boolean.TRUE);
            legacy.put("base_url", "https://old.example.com");
            legacy.put("model", "old-model");
            legacy.put("api_key", "old-key");
            ConfigStore store2 = new ConfigStore(new File(tmp.toFile(), "migrate"));
            T.eq("迁移成功", null, store2.migrateFrom(legacy));
            T.eq("迁移后可读", "old-model", store2.read().model);
            T.eq("已有文件时不重复迁移", null, store2.migrateFrom(legacy));

            Map<String, Object> blank = Json.obj();
            ConfigStore store3 = new ConfigStore(new File(tmp.toFile(), "blank"));
            T.eq("空 prefs 不造文件", null, store3.migrateFrom(blank));
            T.eq("空 prefs 未创建文件", Boolean.FALSE, store3.exists());

            // ---------------------------------------------------------- 通道键以 prefs 为准
            XiaoiConfig fileCfg = XiaoiConfig.defaults()
                    .withModel(true, "https://api.x.com/v1", "sk-test", "m")
                    .withBridge(false, "");
            Map<String, Object> prefs = Json.obj();
            T.eq("prefs 没值时保留文件值", Boolean.FALSE,
                    Boolean.valueOf(ConfigChannel.overlay(fileCfg, prefs).bridgeEnabled));
            prefs.put(ModelPreferences.BRIDGE, Boolean.TRUE);
            prefs.put(ModelPreferences.TOKEN, "from-prefs");
            XiaoiConfig merged = ConfigChannel.overlay(fileCfg, prefs);
            T.eq("prefs 的开关盖住文件", Boolean.TRUE, Boolean.valueOf(merged.bridgeEnabled));
            T.eq("prefs 的令牌盖住文件", "from-prefs", merged.token);
            T.eq("其余字段不受影响", "sk-test", merged.apiKey);
            Map<String, Object> wrongType = Json.obj();
            wrongType.put(ModelPreferences.BRIDGE, "yes");
            wrongType.put(ModelPreferences.TOKEN, Integer.valueOf(1));
            T.eq("类型不对时保留文件值", Boolean.FALSE,
                    Boolean.valueOf(ConfigChannel.overlay(fileCfg, wrongType).bridgeEnabled));
            T.eq("null prefs 原样返回", fileCfg, ConfigChannel.overlay(fileCfg, null));

            // ---------------------------------------------------------- 视觉开关随配置
            T.eq("默认开视觉", Boolean.TRUE,
                    Boolean.valueOf(plus.xiaoi.module.core.config.TargetConfig.EMPTY.vision));
            T.eq("可显式关视觉", Boolean.FALSE,
                    Boolean.valueOf(new plus.xiaoi.module.core.config.TargetConfig(
                            "https://x", "k", "m", true, true, false, "", "", "append", 1L, false)
                            .vision));

            // ---------------------------------------------------------- 归属抢占
            Owner.resetForTest();
            T.eq("首次抢占成功", Boolean.TRUE, Owner.claim("plus.demo.a"));
            T.eq("别人抢不到", Boolean.FALSE, Owner.claim("plus.demo.b"));
            T.eq("自己可以重复抢", Boolean.TRUE, Owner.claim("plus.demo.a"));
            T.eq("当前 owner", "plus.demo.a", Owner.current());
            T.eq("空包名抢不到", Boolean.FALSE, Owner.claim(""));
            Owner.resetForTest();

            // ---------------------------------------------------------- 协商矩阵
            // decide 只回答「本进程装不装 hook」：不支持 / 关掉 / 抢没抢到。
            T.eq("不支持 → UNSUPPORTED", Negotiation.Role.UNSUPPORTED,
                    Negotiation.decide(false, true, true));
            T.eq("关掉 → DISABLED", Negotiation.Role.DISABLED,
                    Negotiation.decide(true, false, true));
            T.eq("抢到 → PROVIDER", Negotiation.Role.PROVIDER,
                    Negotiation.decide(true, true, true));
            T.eq("没抢到 → CLIENT", Negotiation.Role.CLIENT,
                    Negotiation.decide(true, true, false));
            T.eq("只有 PROVIDER 装 hook", Boolean.TRUE,
                    Boolean.valueOf(Negotiation.installsHook(Negotiation.Role.PROVIDER)));
            T.eq("CLIENT 不装 hook", Boolean.FALSE,
                    Boolean.valueOf(Negotiation.installsHook(Negotiation.Role.CLIENT)));
            T.eq("DISABLED 不装 hook", Boolean.FALSE,
                    Boolean.valueOf(Negotiation.installsHook(Negotiation.Role.DISABLED)));

            // startsBridge 单独判断：主进程 + 配置了 + 端口没被占。与 enabled 无关。
            T.eq("主进程且端口空闲 → 启动 MCP 服务", Boolean.TRUE,
                    Boolean.valueOf(Negotiation.startsBridge(true, true, false)));
            T.eq("非主进程 → 不启动 MCP 服务", Boolean.FALSE,
                    Boolean.valueOf(Negotiation.startsBridge(true, false, false)));
            T.eq("端口被占 → 不启动 MCP 服务", Boolean.FALSE,
                    Boolean.valueOf(Negotiation.startsBridge(true, true, true)));
            T.eq("MCP 没配好 → 不启动 MCP 服务", Boolean.FALSE,
                    Boolean.valueOf(Negotiation.startsBridge(false, true, false)));
            T.eq("关掉重定向但配了 MCP → 仍启动 MCP 服务（诊断通道）", Boolean.TRUE,
                    Boolean.valueOf(Negotiation.startsBridge(true, true, false)));
        } finally {
            deleteTree(tmp.toFile());
        }

        return T.report("ConfigStoreTest");
    }

    private static void deleteTree(File f) {
        File[] kids = f.listFiles();
        if (kids != null) {
            for (File k : kids) deleteTree(k);
        }
        //noinspection ResultOfMethodCallIgnored
        f.delete();
    }
}

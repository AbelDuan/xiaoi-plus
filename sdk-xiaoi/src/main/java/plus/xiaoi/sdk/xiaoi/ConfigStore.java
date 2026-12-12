/* SPDX-License-Identifier: Apache-2.0 */
package plus.xiaoi.sdk.xiaoi;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Map;

import plus.xiaoi.module.Json;

/**
 * 配置文件的读写（纯 JVM，只需要一个目录）。
 *
 * <p>SDK 只用一个文件：{@code config.json}。写必须<b>原子</b>——小爱随时可能在读它，
 * 绝不能让它读到半个文件：先写同目录临时文件 → fsync → 备份旧文件 → rename 覆盖。</p>
 *
 * <p>目录由宿主给（hook 传小爱自己的 {@code filesDir/xiaoi-plus}，那里同 uid 可读写）。
 * 本类不认识 Android，也不认 Xposed，所以能在桌面 JVM 上完整测试。</p>
 */
public final class ConfigStore {

    public static final String FILE_NAME = "config.json";
    public static final String BACKUP_NAME = "config.json.bak";
    private static final String TMP_NAME = "config.json.tmp";

    private final File dir;
    private volatile String lastError = "";

    public ConfigStore(File dir) {
        if (dir == null) throw new IllegalArgumentException("配置目录不能为空");
        this.dir = dir;
    }

    public File dir() {
        return dir;
    }

    public File file() {
        return new File(dir, FILE_NAME);
    }

    public File backupFile() {
        return new File(dir, BACKUP_NAME);
    }

    public boolean exists() {
        return file().isFile();
    }

    /** 文件最后修改时间；不存在返回 0。宿主用它做「配置变了」的轮询。 */
    public long lastModified() {
        File f = file();
        return f.isFile() ? f.lastModified() : 0L;
    }

    /** 上一次 {@link #read()} 失败的原因（成功为空串）。 */
    public String lastError() {
        return lastError;
    }

    /** 读配置；文件不存在、损坏、读失败都返回默认值（并记下原因），绝不抛异常。 */
    public XiaoiConfig read() {
        lastError = "";
        File f = file();
        if (!f.isFile()) return XiaoiConfig.defaults();
        try {
            String text = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
            Object parsed = Json.read(text);
            if (!(parsed instanceof Map)) {
                lastError = "配置不是 JSON 对象";
                return XiaoiConfig.defaults();
            }
            @SuppressWarnings("unchecked")
            Map<String, ?> root = (Map<String, ?>) parsed;
            return XiaoiConfig.decode(root);
        } catch (Throwable t) {
            lastError = t.getClass().getSimpleName() + ": " + t.getMessage();
            return XiaoiConfig.defaults();
        }
    }

    /**
     * 原子写入。
     *
     * @return null 表示成功，否则是失败原因（可展示）
     */
    public String write(XiaoiConfig cfg) {
        if (cfg == null) return "配置为空";
        String invalid = cfg.validate();
        if (invalid != null) return invalid;

        if (!ensureDir()) return "无法创建配置目录 " + dir;

        File target = file();
        File tmp = new File(dir, TMP_NAME);
        byte[] bytes = cfg.toJson().getBytes(StandardCharsets.UTF_8);

        try {
            writeAndSync(tmp, bytes);

            // 旧文件先备份：替换是不可撤销的，留一份至少能人工回滚
            if (target.isFile()) {
                try {
                    Files.copy(target.toPath(), backupFile().toPath(),
                            StandardCopyOption.REPLACE_EXISTING);
                } catch (Throwable ignored) {
                    // 备份失败不阻断写入：内容正确比可回滚更重要
                }
            }

            moveInto(tmp.toPath(), target.toPath());
            restrictPermissions(target.toPath());
            return null;
        } catch (Throwable t) {
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
            return t.getClass().getSimpleName() + ": " + t.getMessage();
        }
    }

    /**
     * 首次迁移：配置文件不存在、但旧版 prefs 里有值时，把旧值写成新文件。
     *
     * @return null 表示「无需迁移或迁移成功」，否则是失败原因
     */
    public String migrateFrom(Map<String, ?> legacyPrefs) {
        if (legacyPrefs == null || exists()) return null;
        XiaoiConfig legacy = XiaoiConfig.decode(legacyPrefs);
        // 旧 prefs 里什么都没配就不要凭空造一个文件
        if (!legacy.enabled && legacy.baseUrl.length() == 0 && legacy.model.length() == 0
                && !legacy.bridgeEnabled && legacy.token.length() == 0) {
            return null;
        }
        return write(legacy);
    }

    // ------------------------------------------------------------- 内部

    private boolean ensureDir() {
        if (dir.isDirectory()) return true;
        boolean ok = dir.mkdirs();
        if (ok) restrictDir();
        return ok;
    }

    private static void writeAndSync(File f, byte[] bytes) throws IOException {
        OutputStream out = new FileOutputStream(f);
        try {
            out.write(bytes);
            out.flush();
            if (out instanceof FileOutputStream) {
                ((FileOutputStream) out).getFD().sync();
            }
        } finally {
            try {
                out.close();
            } catch (Throwable ignored) {
            }
        }
    }

    /** 先试原子 rename；不支持时退化为替换（内容仍然完整）。 */
    private static void moveInto(Path from, Path to) throws IOException {
        try {
            Files.move(from, to, StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE);
        } catch (Throwable t) {
            Files.move(from, to, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    /** 文件 0600、目录 0700；非 POSIX 文件系统（如部分外置存储）失败就算了。 */
    private static void restrictPermissions(Path p) {
        try {
            Files.setPosixFilePermissions(p,
                    java.nio.file.attribute.PosixFilePermissions.fromString("rw-------"));
        } catch (Throwable ignored) {
        }
    }

    private void restrictDir() {
        try {
            Files.setPosixFilePermissions(dir.toPath(),
                    java.nio.file.attribute.PosixFilePermissions.fromString("rwx------"));
        } catch (Throwable ignored) {
        }
    }
}

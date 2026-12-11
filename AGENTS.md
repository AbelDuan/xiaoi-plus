# AGENTS.md

本仓库是小爱 SDK：一个基于 **libxposed modern API 102** 的 Xposed 模块
（`plus.xiaoi.module`）+ 设置 App，并把核心逻辑抽成可发布的 SDK。

## 构建与测试

```bash
# 完整构建（会调 cargo 交叉编译 Rust 内核，需要 NDK）
./gradlew :app:assembleDebug      # → app/build/outputs/apk/debug/app-debug.apk

# SDK（不需要 NDK）
./gradlew :sdk-protocol:jar :sdk-client:jar
./gradlew :sdk-protocol:publish :sdk-client:publish   # → build/repo

# 测试
cargo test --manifest-path rust/Cargo.toml   # 21 项，Rust 内核
bash tests/run.sh                            # 57 项，Java 侧
```

### 环境要求

| 依赖 | 用途 |
|---|---|
| JDK 21 | 构建（字节码目标 17） |
| Rust stable + 3 个 Android target | 编译内核 |
| Android NDK 27.2 | 交叉编译链接器 |
| mingw-w64 | Windows 上的 Rust 宿主链接器 |

Rust 不在默认 PATH，用 `$env:USERPROFILE\.cargo\bin\cargo.exe`。
装法见 `docs/rust-integration.md`。

## 模块

```
rust/xiaoi-core   版本映射表 + 改写决策（纯逻辑，零依赖，cargo test）
rust/xiaoi-jni    JNI 桥 → libxiaoi_jni.so（cdylib）
sdk-protocol     协议契约 / ConfigProvider / ModelPreferences / Json（Apache-2.0）
sdk-client       McpClient + HttpTransport（Apache-2.0，零依赖）
hook             libxposed 实现 + NativeCore（调 Rust）
app              Compose 设置页
tests            纯 JVM 断言（无 JUnit）
```

**没有 `:core` 模块**——它曾承载 Java 版版本表与策略，已整体迁到 Rust 后删除。
不要在 Java 侧重新引入版本表或策略实现，那会产生两份真相。

## 改动约定

### 版本映射表

只改 `rust/xiaoi-core/src/version.rs`。新增小爱版本 = 加一条 `Profile`，
不改 Java。改完必须 `cargo test`。

**只声明已验证的能力**：`Profile.verified` 里写「模型重定向（getter 已核对）」
这类精确描述，不要写没有证据的功能。

### JNI

- Java 的 `native` 方法名必须与 Rust 导出符号逐字符对应：
  Java `nativeVersion()` ↔ Rust `Java_plus_xiaoi_module_hook_NativeCore_nativeVersion`
- 改 `.so` 相关配置（`rust/.cargo/config.toml`）后必须让 `:hook:buildRust` 重跑，
  否则缓存会跳过
- 任何 native 调用失败都要**安全降级**，不能崩宿主

### 安全

- hook 安装必须**原子**：装不全就全部卸掉
- 必须留「生效」日志，否则无法区分「装上了」和「生效了」
- 输出用户凭据前脱敏（API Key 只记长度，端点只记 host）
- 新功能必须有失效保护（参考端点预检 / 一键停用）

### Android 侧

- 资源走 `R.*`，禁止 `getIdentifier`
- 后台任务走 `AppExecutors`，禁止裸 `new Thread`
- 提示走 Compose `SnackbarHost`，禁止系统 Toast
- platform/hook 层禁 Compose
- 版本号只改 `app/build.gradle.kts` 的 `versionName` / `versionCode`

## 产物与临时文件

| 内容 | 位置 |
|---|---|
| 构建产物、APK | `app/build/`、`artifacts/` |
| Maven 发布产物 | `build/repo/` |
| Rust 构建 | `rust/target/`（已 gitignore） |
| 一次性脚本、截图 | `tmp/`（已 gitignore） |
| 凭据 | `.secrets/`（绝不入库） |

## 文档

改动行为时同步更新：

- `README.md` — 面向使用者
- `docs/ROADMAP.md` — 现状与计划，**每个「已验证」必须附证据**
- `docs/sdk.md` — 改动 SDK API 时
- `docs/rust-integration.md` — 改动 JNI / 工具链时
- `docs/v0.1-verification.md` — 真机验收结论

## 已知边界

- **hook 入口必须是 Java**：libxposed 用 `Class.forName` 加载
  `META-INF/xposed/java_init.list` 里的类，Rust 无法提供
- **API 102 禁止 legacy API**：不能用 `XSharedPreferences`，只能用
  `RemotePreferences`（hook 侧只读）
- **小爱每个版本重新混淆**：升级后映射表失效，配置里的版本校验会拒绝安装
  （安全但功能停摆，必须补映射）
- **只有一台测试设备**（Vector v2.2）；LSPosed 官方版未验证

# 1.0.3

> **历史版本说明**：只记录该版本当时的内容，不代表当前实现。当前状态见 [v1.0.md](v1.0.md)。

> 2026-12-12 · versionCode 9 · SDK 0.4.0 · 与 1.0.2 同一把签名钥匙，可直接 `install -r` 覆盖

## 内容

**Rust 内核搬进 SDK。** 之前 `NativeCore`（JNI 入口）+ `libxiaoi_jni.so` 长在 `:hook`（GPL 的宿主实现）里，
于是设置页 App 为了读内核版本要 `import plus.xiaoi.module.hook.NativeCore`——壳直接依赖宿主实现，
「APP 只是壳」这句话在代码上不成立。

这一版把它拆成可发布的 **`plus.xiaoi:xiaoi-sdk-native:0.4.0`（AAR，Apache-2.0）**：

| 变化 | 细节 |
|---|---|
| 新模块 | `sdk-native`：`plus.xiaoi.sdk.kernel.XiaoiCore` + 预编译 `libxiaoi_jni.so`（arm64-v8a / armeabi-v7a / x86_64） |
| 集成方免 NDK | AAR 自带 `.so`，第三方拿到就能用；只有改本仓库 Rust 时才需要 NDK |
| 交叉编译搬家 | `buildRust` / `copyRustLibs` 从 `:hook` 移到 `:sdk-native` |
| JNI 符号 | `Java_plus_xiaoi_module_hook_NativeCore_*` → `Java_plus_xiaoi_sdk_kernel_XiaoiCore_*`（15 个） |
| 包名注意 | 不能叫 `plus.xiaoi.sdk.native`——`native` 是 Java 关键字 |
| 壳解耦 | `app` 里已无任何 `plus.xiaoi.module.hook.*` 引用；`app` 仍依赖 `:hook`，只为把模块入口打进同一个 APK |
| 版本 | **对外只有一个「SDK 版本」**（0.4.0）；关于页/设置页都不再单列 Rust 内核版本 |

顺带按计划（0.3.1 起的 deprecation 注记）删掉了 `Contract.RELAY_PORT`。

## 真机证据

同一台机（8.2.90.11316 / Vector 2.2）：

```
I xiaoi+ : 模块已加载 api=102 framework=Vector 2.2 内核=ok v0.2.0 已适配=…
I xiaoi+ : 版本号读不到（），按类名指纹判定映射表：8.2.90.11316
I xiaoi+ : hook 已生效 3/3（配置类 sm.a，内核 0.2.0）+ 视觉=on 标识=on 提示词=off
```

`内核=ok` 与 `hook 3/3` 说明重命名后的 15 个 JNI 符号全部对得上（`version` / `classFor` /
`override` / `supportsVision` / `providerId` 都真的被调到了）。设置页自己也从 AAR 里加载 `.so`，
「已适配的小爱版本」列表正常显示。

## 性能

未改界面布局。点底栏切页 release：p90 6ms、janky 0.10%、missed vsync 0（与 1.0.2 同水平）。

## 升级注意

1. 配置仍在 `files/xiaoi-plus/config.json`，与 1.0.2 完全一致，不需要迁移。
2. `.so` 的 ABI 集合不变（arm64-v8a / armeabi-v7a / x86_64）。
3. 如果你的项目以前直接依赖 `:hook` 拿 `NativeCore`，改成依赖 `plus.xiaoi:xiaoi-sdk-native`
   并用 `plus.xiaoi.sdk.kernel.XiaoiCore`。

校验和见 `artifacts/xiaoi-plus-1.0.3.apk.sha256`。

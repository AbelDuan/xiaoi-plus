# xiaoi-sdk

> 给小爱换个模型 —— 用 **libxposed modern API (102)** 重写的版本。
> 旧版（legacy API）见 [xiaoi-plus](https://github.com/xuanyuanluoxue/xiaoi-plus)。

**当前状态：骨架（skeleton）。** 能编译、能安装、能被框架识别；
hook 实际安装与设置页功能尚未实现。

---

## 这个项目是什么

一个 LSPosed / Vector 模块，把小米「超级小爱」的主对话请求指到你自己
的 OpenAI 兼容端点（BYOK）。

代码分两层：

| 层 | 许可证 | 说明 |
|---|---|---|
| `:sdk-protocol` `:sdk-client` `:core` | **Apache-2.0** | 纯 JVM，可独立发布，可被第三方集成 |
| `:hook` `:app` | **GPL-3.0** | Xposed 实现与设置界面 |

---

## 为什么用 modern API

| 项 | legacy (`de.robv.android.xposed`) | modern (`io.github.libxposed.api`) |
|---|---|---|
| hook 写法 | `new XC_MethodHook() { afterHookedMethod }` | `hook(m).intercept(chain -> v)` |
| 异常处理 | 每个 hook 手写 try/catch | `setExceptionMode(PROTECTIVE)` |
| 配置共享 | `XSharedPreferences`（绑包名） | `RemotePreferences`（有变更监听） |
| 热重载 | ❌ | ✅ API 102 |
| 资源 hook | ✅ | ❌ 已移除 |

**注意 API 102 的破坏性变更**：声明 `targetApiVersion=102` 后，
模块**不能再调用** `de.robv.android.xposed.*`。这是迁移必须一次到位的原因。

---

## 模块结构

```
sdk-protocol   Java 8    协议契约、ConfigProvider 端口、TargetConfig
sdk-client     Java 8    客户端（连 /mcp 与 /health），12 KB 无依赖
core           Java 17   版本映射表（XiaoiVersion）+ 决策逻辑
hook           Java 17   libxposed 实现，薄层
app            Kotlin    设置页
```

依赖方向固定，`sdk-*` 不依赖任何宿主模块，保证可独立发布。

---

## 关键设计：版本映射表

小爱每个版本都重新混淆，同一个类在不同版本里名字不同。
以前这些名字散落在 hook 代码里，新增版本要改十几处：

```java
Class.forName("sm.a")    // 配置
Class.forName("qm.i")    // 请求
```

现在集中在 `core/version/XiaoiVersion.java`：

```java
new Profile("8.2.70.8421", "模型重定向 / 请求头标识 / 调用统计 / 能力桥",
        "sm.a",     // CONFIG
        "sm.f",     // VISION
        "qm.i",     // REQUEST_BUILDER
        ...)
```

**新增一个版本 = 加一个常量。** 这是「替下游承担版本跟进」的前提。

已适配：`8.2.65.4714`、`8.2.70.8421`

---

## 构建

```bash
# 需要 JDK 21 构建（JDK 17 目标）
./gradlew :app:assembleDebug

# 只出 SDK
./gradlew :sdk-protocol:jar :sdk-client:jar
```

产物：`app/build/outputs/apk/debug/app-debug.apk`

---

## 安装与启用（重要）

骨架已在 **Vector v2.2** 上验证到「可安装、可被识别」，但**还需手动启用**：

1. 安装 APK
2. 打开 **Vector 管理器** → 模块列表 → 找到「小爱 SDK」
3. **启用模块**（`modules.enabled` 默认是 0）
4. 在作用域里**勾选「超级小爱」**（`scope` 表默认无记录）
5. 强制停止小爱并重新打开

> `META-INF/xposed/module.prop` 里已声明 `staticScope=true`，
> 但仍需管理器授予模块权限——这是框架的安全设计，不能用脚本绕过。

启用后在小爱启动时用 logcat 查看：

```bash
adb logcat -s "LSPosed" | grep "xiaoi+"
```

预期输出：

```
[xiaoi+] 模块已加载 api=102 framework=Vector v2.2
[xiaoi+] 目标包已加载: com.miui.voiceassist
[xiaoi+] 小爱版本: 8.2.70.8421 已适配=true
[xiaoi+] 命中映射表: 8.2.70.8421 → 模型重定向 / ...
[xiaoi+]   CONFIG = sm.a
```

---

## 尚未实现

- [ ] `hook`：按映射表解析 Class 并安装 hook（当前只打印映射表）
- [ ] `hook`：`RemotePreferences` 读配置
- [ ] `app`：设置页（模型 / 端点 / 密钥 / 令牌 / 日志）
- [ ] `core`：改写决策、幂等、降级策略
- [ ] `sdk-client`：搬运 + 测试
- [ ] 测试：JVM 单测 + 真机契约测试
- [ ] `maven-publish` 发布 SDK

---

## 版本策略

`versionName` 目前是 `1.0.0-skeleton`，表示骨架阶段。
正式版会从 `1.0.0` 开始，与旧仓库的 `0.x` 分开。

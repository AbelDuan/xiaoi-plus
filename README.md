# xiaoi-sdk

> 给小爱换个模型 —— 用 **libxposed modern API (102)** 重写的版本。
> 旧版（legacy API）见 [xiaoi-plus](https://github.com/xuanyuanluoxue/xiaoi-plus)。

**当前状态：v0.1（模型重定向）。** 真机已验证 hook 安装与实际改写；
验收细节见 [docs/v0.1-verification.md](docs/v0.1-verification.md)。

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

已在 **Vector v2.2** 上真机验证，但**还需在管理器里手动启用**：

1. 安装 APK
2. 打开 **Vector 管理器** → 模块列表 → 找到「小爱 SDK」
3. **启用模块**（`modules.enabled` 默认是 0）
4. 在作用域里**勾选「超级小爱」**（`scope` 表默认无记录）
5. 强制停止小爱并重新打开

> `META-INF/xposed/module.prop` 里已声明 `staticScope=true`，
> 但仍需管理器授予模块权限——这是框架的安全设计，不能用脚本绕过。

用 logcat 查看：

```bash
adb -s <设备> logcat -d | grep "xiaoi+"
```

预期输出：

```
xiaoi+ : hook 已生效 3/3（配置类 sm.a）
xiaoi+ : 生效 BASE_URL = https://你的端点        ← 小爱真正发起对话时出现
xiaoi+ : 生效 API_KEY = 已设置(nn 字符)
xiaoi+ : 生效 MODEL = 你的模型名
```

**没有「生效」那三行，说明 hook 装上了但没被调用**——小爱只在构建模型请求时读这些 getter，
单纯启动 App 不会触发。

### 出问题了怎么办

设置页底部有「**立即停用并恢复官方模型**」，只关开关、保留已填内容。

如果连设置页都进不去：

```bash
adb shell "am broadcast -a plus.xiaoi.DEBUG_SET_CONFIG -p plus.xiaoi.module --ez enabled false"
```

该广播只在 debug 包存在（`app/src/debug/` 的 manifest overlay）。

---

## 安全设计

| 机制 | 作用 |
|---|---|
| 端点预检 | 保存前 `GET /models` 探测，连不上直接拒绝——避免填错端点让小爱全程无法对话 |
| 原子安装 | 三个 getter 必须全部装上才生效，否则回滚，避免请求一半走新端点 |
| 版本+APK 绑定 | 配置里记录目标 versionName 与 APK 路径；小爱升级后自动失效，不拿旧映射硬套 |
| 明文传输限制 | 端点必须是 HTTPS |

---

## 尚未实现

- [ ] `sdk-client`：HTTP 实现与测试
- [ ] 真实端点端到端验证（当前只验证了「会改写」）
- [ ] 8.2.81 其余槽位核对（`SYSTEM_PROMPT` / `VISION` / `FACADE` 仍沿用 8.2.70）
- [ ] `maven-publish` 发布 SDK
- [ ] 提示词注入、能力桥（v0.2+）

---

## 版本策略

当前 `versionName = 0.1.0-dev`。
`1.0.0` 留给 SDK 正式发布（含 `maven-publish` 与稳定 API），与旧仓库的 `0.x` 区分开。

pluginManagement {
    repositories {
        // 本机到 dl.google.com 的 TLS 不稳定，优先走国内镜像；官方源保留兜底。
        maven("https://maven.aliyun.com/repository/google")
        maven("https://maven.aliyun.com/repository/central")
        maven("https://maven.aliyun.com/repository/gradle-plugin")
        gradlePluginPortal()
        google()
        mavenCentral()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        maven("https://maven.aliyun.com/repository/google")
        maven("https://maven.aliyun.com/repository/central")
        google()
        mavenCentral()
    }
}

// 产品名：小爱plus（ASCII 工程名用 xiaoi-plus，避免非 ASCII 路径问题）
rootProject.name = "xiaoi-plus"

// ---- 协议与客户端组件（Apache-2.0，纯 JVM，可被第三方按坐标引用） ----
// 源码在本仓库，但仍是独立可发布的模块：别人可以只依赖
// plus.xiaoi:xiaoi-sdk-protocol / :xiaoi-sdk-client，不必拉整个模块。
include(":sdk-protocol")
include(":sdk-client")
// 小爱宿主适配层：配置文件（单文件 JSON）+ 安装角色协商（纯 JVM）
include(":sdk-xiaoi")
// MCP 服务端：HTTP + 协议分发 + 工具注册表（纯 JVM，宿主只登记工具）
include(":sdk-server")
// Rust 内核的 JNI 入口 + 预编译 .so（AAR）。宿主与壳都用它，所以留在 SDK 侧。
include(":sdk-native")

// ---- 宿主实现（GPL-3.0） ----
include(":hook")   // libxposed API 102
include(":app")    // 设置页 + 模块入口
include(":tests")
// baseline profile 采集模块（com.android.test）：不打包、不出产物，只用来跑出 profile
include(":baselineprofile")

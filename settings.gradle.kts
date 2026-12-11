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

rootProject.name = "xiaoi-sdk"

// ---- 可发布 SDK（Apache-2.0，纯 JVM，无 Android / 无 Xposed） ----
include(":sdk-protocol")
include(":sdk-client")

// ---- 核心逻辑（Apache-2.0，纯 JVM；含版本映射与决策） ----
include(":core")

// ---- 宿主实现（GPL-3.0） ----
include(":hook")   // libxposed API 102
include(":app")    // 设置页 + 模块入口
include(":tests")

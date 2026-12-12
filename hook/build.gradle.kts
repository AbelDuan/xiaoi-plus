import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "plus.xiaoi.module.hook"
    compileSdk {
        version = release(37) {
            minorApiLevel = 0
        }
    }
    buildToolsVersion = "37.0.0"

    defaultConfig {
        minSdk = 26
        consumerProguardFiles("proguard-rules.pro")

    }

    // libxposed API 102 的产物是 JDK 17 字节码。
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    api(project(":sdk-protocol"))
    // 写 relay 客户端复用 SDK 的 HttpTransport（已测、带超时、零依赖）
    implementation(project(":sdk-client"))
    // Rust 内核（JNI 入口 + .so）现在是 SDK 的一部分，.so 由它的 AAR 带进来
    implementation(project(":sdk-native"))
    // MCP 服务端（HTTP/协议/注册表）：我们只登记自己的工具
    implementation(project(":sdk-server"))
    // SDK 的宿主适配层：配置文件（ConfigStore / XiaoiConfig）与角色协商
    implementation(project(":sdk-xiaoi"))

    // 只在编译期可见：框架在运行时注入实现，绝不能打包进 APK。
    compileOnly(libs.libxposed.api)
}

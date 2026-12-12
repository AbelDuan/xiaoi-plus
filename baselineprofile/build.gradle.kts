/**
 * Baseline Profile 采集模块（`com.android.test`）。
 *
 * 它不出产物、不进 APK：只是让 `:app:generateBaselineProfile` 能在真机上跑一遍
 * 关键旅程，把 ART 的 AOT 编译线索抓出来写进 `app/src/main/baseline-prof.txt`。
 *
 * 三条硬约束（搞反了会静默失败）：
 * 1. 只能测 **非 debuggable** 变体 → 所以 `:app` 有 `benchmark` 构建类型，本模块也只在
 *    那个变体上启用（见文件末尾的 `beforeVariants`）。
 * 2. 生成 profile 时 `isMinifyEnabled` 必须是 **false**，否则规则里的方法签名对不上；
 *    发布包才开 R8，由它把规则重写成混淆后的签名。
 * 3. `targetProjectPath = ":app"` 必须与 app 模块名一致。
 *
 * 注意：AGP 9 起 Kotlin 支持内建，**不能**再 apply `org.jetbrains.kotlin.android`
 * （会直接报 "no longer required since AGP 9.0"）。所以这里不写 kotlin 插件，
 * 也不写 `kotlin { compilerOptions { … } }`，JVM 目标由 `compileOptions` 决定。
 */
import java.util.Properties

plugins {
    alias(libs.plugins.android.test)
}

/**
 * 采集测试 APK 也要签名——`com.android.test` 默认产出的是未签名 APK，
 * 装到真机会直接 `INSTALL_PARSE_FAILED_NO_CERTIFICATES`。
 * 这里复用 app 的 `.secrets/keystore.properties`（同一把钥匙，省得维护两套）。
 */
val releaseKeyProps = Properties().apply {
    val f = rootProject.file(".secrets/keystore.properties")
    if (f.isFile) f.inputStream().use { load(it) }
}

android {
    namespace = "plus.xiaoi.module.baselineprofile"
    compileSdk {
        version = release(37) {
            minorApiLevel = 0
        }
    }
    buildToolsVersion = "37.0.0"

    defaultConfig {
        minSdk = 26
        targetSdk = 34
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    targetProjectPath = ":app"

    // 顺序要紧：signingConfigs 必须先声明，buildTypes 里才能按名字引用
    // （反过来会报 "SigningConfig with name 'profileSign' not found"）。
    signingConfigs {
        if (releaseKeyProps.isNotEmpty()) {
            create("profileSign") {
                storeFile = rootProject.file(".secrets/" + releaseKeyProps.getProperty("storeFile"))
                storePassword = releaseKeyProps.getProperty("storePassword")
                keyAlias = releaseKeyProps.getProperty("keyAlias")
                keyPassword = releaseKeyProps.getProperty("keyPassword")
            }
        }
    }

    // 测试模块的变体跟 target 的构建类型走；显式声明一份，确保出现 benchmark 变体
    // （否则只会生成 debug 变体，`generateBaselineProfile` 就找不到采集测试）。
    buildTypes {
        create("benchmark") {
            matchingFallbacks += listOf("release")
            isDebuggable = false
            if (releaseKeyProps.isNotEmpty()) {
                signingConfig = signingConfigs.getByName("profileSign")
            }
        }
        getByName("debug") {
            if (releaseKeyProps.isNotEmpty()) {
                signingConfig = signingConfigs.getByName("profileSign")
            }
        }
    }

    // BaselineProfileRule 需要进程自 instrumentation（profile 采集靠它自己驱动 App）。
    experimentalProperties["android.experimental.self-instrumenting"] = true
}

dependencies {
    implementation(libs.androidx.benchmark.macro.junit4)
    implementation(libs.androidx.test.junit)
    implementation(libs.androidx.test.uiautomator)
}

// 不按 buildType 过滤变体：AGP 9 的 com.android.test 变体不一定有 buildType 名，
// 一刀切会把所有变体都禁用，连测试任务都不生成（踩过）。让插件自己按 target 的变体对齐。

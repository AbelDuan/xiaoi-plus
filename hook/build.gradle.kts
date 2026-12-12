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

        // Rust 内核的 3 个 ABI。x86_64 只为模拟器/调试，正式包可去掉。
        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64")
        }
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

// ---------------------------------------------------------------- Rust 交叉编译
//
// 把 rust/xiaoi-core + xiaoi-jni 编成 libxiaoi_jni.so，按 ABI 放进 jniLibs。
// 工具链不在 PATH（新装的 rustup 不会刷新当前 shell），所以显式定位。

val rustDir = rootProject.file("rust")
val cargoBin = file("${System.getProperty("user.home")}/.cargo/bin/cargo.exe")
val ndkDir = file(
    "${System.getenv("LOCALAPPDATA")}/Android/Sdk/ndk/27.2.12479018"
)
val ndkBin = ndkDir.resolve("toolchains/llvm/prebuilt/windows-x86_64/bin")

/** cargo target → Android ABI 目录名 */
val abiMap = mapOf(
    "aarch64-linux-android" to "arm64-v8a",
    "armv7-linux-androideabi" to "armeabi-v7a",
    "x86_64-linux-android" to "x86_64",
)

val jniLibsOut = layout.buildDirectory.dir("generated/rustJniLibs")

val buildRust by tasks.registering(Exec::class) {
    workingDir = rustDir
    group = "build"
    description = "交叉编译 Rust 内核为各 ABI 的 .so"

    // 只把这些当输入，避免每次全量重编
    inputs.dir(rustDir.resolve("xiaoi-core/src"))
    inputs.dir(rustDir.resolve("xiaoi-jni/src"))
    inputs.file(rustDir.resolve("Cargo.toml"))
    inputs.file(rustDir.resolve("Cargo.lock"))
    inputs.file(rustDir.resolve("xiaoi-core/Cargo.toml"))
    inputs.file(rustDir.resolve("xiaoi-jni/Cargo.toml"))
    // 链接参数（16 KB 页对齐）在这里，改了必须重编
    inputs.file(rustDir.resolve(".cargo/config.toml"))
    outputs.dir(jniLibsOut)

    doFirst {
        if (!cargoBin.isFile) {
            throw GradleException(
                "找不到 cargo：$cargoBin\n" +
                    "Rust 内核是必需依赖，请先装 rustup 并执行 rustup target add。"
            )
        }
        if (!ndkBin.isDirectory) {
            throw GradleException(
                "找不到 Android NDK：$ndkDir\n" +
                    "安装：android.exe sdk install \"ndk;27.2.12479018\""
            )
        }
        // 每个 target 的 linker 必须显式指定，否则 cargo 会用宿主的 link.exe
        environment("PATH", ndkBin.absolutePath + ";" + System.getenv("PATH"))
        environment("RUSTUP_TOOLCHAIN", "stable-x86_64-pc-windows-gnu")
    }

    commandLine(
        buildList {
            add(cargoBin.absolutePath)
            add("build")
            add("--release")
            add("--package")
            add("xiaoi-jni")
            abiMap.keys.forEach { add("--target"); add(it) }
        }
    )
}

/** 把编好的 .so 按 ABI 收集到 jniLibs 目录结构。 */
val copyRustLibs by tasks.registering(Copy::class) {
    dependsOn(buildRust)
    group = "build"
    description = "复制 .so 到 jniLibs/<abi>/"

    abiMap.forEach { (target, abi) ->
        from(rustDir.resolve("target/$target/release")) {
            include("libxiaoi_jni.so")
            into(abi)
        }
    }
    into(jniLibsOut)
}

android.sourceSets.getByName("main").jniLibs.srcDir(jniLibsOut)

// 保证编译前 .so 已就位
tasks.named("preBuild") { dependsOn(copyRustLibs) }
tasks.withType<com.android.build.gradle.tasks.MergeSourceSetFolders>().configureEach {
    dependsOn(copyRustLibs)
}

dependencies {
    api(project(":sdk-protocol"))
    // 写 relay 客户端复用 SDK 的 HttpTransport（已测、带超时、零依赖）
    implementation(project(":sdk-client"))
    // SDK 的宿主适配层：配置文件（ConfigStore / XiaoiConfig）与角色协商
    implementation(project(":sdk-xiaoi"))

    // 只在编译期可见：框架在运行时注入实现，绝不能打包进 APK。
    compileOnly(libs.libxposed.api)
}

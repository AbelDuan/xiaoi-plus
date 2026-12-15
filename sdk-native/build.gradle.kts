plugins {
    alias(libs.plugins.android.library)
    `maven-publish`
}

// sdk-native：内核的 JNI 入口 + 预编译 .so（Apache-2.0）。
//
// 为什么是 AAR 而不是 jar：.so 要按 ABI 打包，且要读 android.os.Build 判断设备 ABI。
// 为什么放在 SDK 而不是 hook：宿主要用内核（类名/改写决策），壳也要（版本与适配信息）。
// 让两边都去依赖 hook 会把 GPL 的宿主实现拖进壳；内核本身是通用能力，属于 SDK。
//
// 使用者拿到 AAR 就自带 4 个 ABI 的 .so，**不需要装 NDK**；只有改本仓库 Rust 时才需要。
group = providers.gradleProperty("sdkGroup").get()
version = providers.gradleProperty("sdkVersion").get()

android {
    namespace = "plus.xiaoi.sdk.kernel"
    compileSdk {
        version = release(37) {
            minorApiLevel = 0
        }
    }
    buildToolsVersion = "37.0.0"

    defaultConfig {
        minSdk = 26
        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    publishing {
        singleVariant("release") {
            withSourcesJar()
        }
    }
}

// ---------------------------------------------------------------- Rust 交叉编译
//
// 与原本在 :hook 里的那套完全一致，只是产物落在本模块自己名下：
// rust/xiaoi-core + xiaoi-jni → libxiaoi_jni.so → build/generated/rustJniLibs/<abi>/

val rustDir = rootProject.file("rust")
val isWindows = System.getProperty("os.name").startsWith("Windows", ignoreCase = true)
val cargoBin = file(
    System.getenv("CARGO")?.takeIf { it.isNotBlank() }
        ?: "${System.getProperty("user.home")}/.cargo/bin/${if (isWindows) "cargo.exe" else "cargo"}"
)
val sdkRoot = System.getenv("ANDROID_SDK_ROOT")
    ?: System.getenv("ANDROID_HOME")
    ?: System.getenv("LOCALAPPDATA")?.let { "$it/Android/Sdk" }
    ?: ""
val ndkDir = file(
    System.getenv("ANDROID_NDK_HOME")?.takeIf { it.isNotBlank() }
        ?: "$sdkRoot/ndk/27.2.12479018"
)
val hostTag = when {
    isWindows -> "windows-x86_64"
    System.getProperty("os.name") == "Mac OS X" -> "darwin-x86_64"
    else -> "linux-x86_64"
}
val ndkBin = ndkDir.resolve("toolchains/llvm/prebuilt/$hostTag/bin")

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
    description = "交叉编译 内核为各 ABI 的 .so"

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
                    "内核是必需依赖，请先装 rustup 并执行 rustup target add。"
            )
        }
        if (!ndkBin.isDirectory) {
            throw GradleException(
                "找不到 Android NDK：$ndkDir\n" +
                    "安装：android.exe sdk install \"ndk;27.2.12479018\""
            )
        }
        // 每个 target 的 linker 必须显式指定，否则 cargo 会用宿主的 link.exe
        environment("PATH", ndkBin.absolutePath + File.pathSeparator + System.getenv("PATH"))
        if (isWindows) {
            environment("RUSTUP_TOOLCHAIN", "stable-x86_64-pc-windows-gnu")
        }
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

publishing {
    publications {
        create<MavenPublication>("maven") {
            afterEvaluate { from(components["release"]) }
            artifactId = "xiaoi-sdk-native"
            pom {
                name.set("xiaoi SDK native")
                description.set("内核（版本映射 / 改写决策 / 提示词）的 JNI 入口，AAR 内自带 4 个 ABI 的 .so")
                url.set("https://github.com/xuanyuanluoxue/xiaoi-sdk")
                licenses {
                    license {
                        name.set("Apache License 2.0")
                        url.set("https://www.apache.org/licenses/LICENSE-2.0")
                    }
                }
            }
        }
    }
    repositories {
        maven {
            name = "localRepo"
            url = uri(rootProject.layout.buildDirectory.dir("repo"))
        }
    }
}

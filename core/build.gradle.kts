plugins {
    `java-library`
}

java {
    // libxposed API 102 要求 JDK 17；core 不依赖 libxposed，但 hook 要用它，
    // 统一到 17 可以避免跨模块字节码不一致。
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

dependencies {
    api(project(":sdk-protocol"))
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release.set(17)
}

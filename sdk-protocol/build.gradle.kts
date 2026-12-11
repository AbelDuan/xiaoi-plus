plugins {
    `java-library`
    `maven-publish`
}

// SDK 坐标：group/version 来自 gradle.properties（单一来源）。
// 保留 maven-publish 是为了第三方仍能引用产物，即使源码就在本仓库。
group = providers.gradleProperty("sdkGroup").get()
version = providers.gradleProperty("sdkVersion").get()

java {
    // SDK 要能在 Android(API 26+) 与桌面 JVM 上同时使用，字节码固定 Java 8。
    sourceCompatibility = JavaVersion.VERSION_1_8
    targetCompatibility = JavaVersion.VERSION_1_8
    withSourcesJar()
    withJavadocJar()
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release.set(8)
}

publishing {
    publications {
        create<MavenPublication>("maven") {
            from(components["java"])
            artifactId = "xiaoi-sdk-protocol"
            pom {
                name.set("xiaoi SDK protocol")
                description.set("协议契约、配置端口、JSON、MCP 报文类型")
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

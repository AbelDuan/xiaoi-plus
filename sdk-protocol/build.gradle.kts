plugins {
    `java-library`
    `maven-publish`
}

java {
    sourceCompatibility = JavaVersion.VERSION_1_8
    targetCompatibility = JavaVersion.VERSION_1_8
    withSourcesJar()
    withJavadocJar()
}

group = property("sdkGroup") as String
version = property("sdkVersion") as String

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release.set(8)
}

// 发布到仓库内的 build/repo，便于本地验证与 CI 归档；
// 后续接 Maven Central / GitHub Packages 只需再加一个 repository。
publishing {
    publications {
        create<MavenPublication>("maven") {
            from(components["java"])
            artifactId = "xiaoi-sdk-protocol"
            pom {
                name.set("xiaoi SDK protocol")
                description.set("小爱 SDK 协议层：契约常量、配置端口、JSON、MCP 报文")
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

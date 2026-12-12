plugins {
    `java-library`
    `maven-publish`
}

// sdk-server：MCP 服务端（HTTP + JSON-RPC + 工具注册表 + 写闸门）。
// 纯 JVM、零第三方依赖——宿主只登记工具，协议层不认识任何具体工具名。
group = providers.gradleProperty("sdkGroup").get()
version = providers.gradleProperty("sdkVersion").get()

java {
    sourceCompatibility = JavaVersion.VERSION_1_8
    targetCompatibility = JavaVersion.VERSION_1_8
    withSourcesJar()
    withJavadocJar()
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release.set(8)
}

dependencies {
    api(project(":sdk-protocol"))
}

publishing {
    publications {
        create<MavenPublication>("maven") {
            from(components["java"])
            artifactId = "xiaoi-sdk-server"
            pom {
                name.set("xiaoi SDK server")
                description.set("MCP 服务端：HTTP 监听、JSON-RPC 分发、工具注册表、写操作确认闸门；纯 JVM")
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

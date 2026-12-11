plugins {
    `java-library`
    `maven-publish`
}

group = providers.gradleProperty("sdkGroup").get()
version = providers.gradleProperty("sdkVersion").get()

java {
    sourceCompatibility = JavaVersion.VERSION_1_8
    targetCompatibility = JavaVersion.VERSION_1_8
    withSourcesJar()
    withJavadocJar()
}

dependencies {
    // 只依赖协议层，保证客户端自包含。
    api(project(":sdk-protocol"))
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release.set(8)
}

publishing {
    publications {
        create<MavenPublication>("maven") {
            from(components["java"])
            artifactId = "xiaoi-sdk-client"
            pom {
                name.set("xiaoi SDK client")
                description.set("MCP JSON-RPC 2.0 over HTTP 客户端，零第三方依赖")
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

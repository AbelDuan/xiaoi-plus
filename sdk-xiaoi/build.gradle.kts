plugins {
    `java-library`
    `maven-publish`
}

// sdk-xiaoi：小爱宿主的配置与角色协商（纯 JVM，可单独测试）。
// 它不认识 Android，也不认识 Xposed——宿主（hook / app）负责把 File 与进程信息喂进来。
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
    // UsageProbe 要用零依赖的 HTTP 客户端去拉上游账本
    implementation(project(":sdk-client"))
}

publishing {
    publications {
        create<MavenPublication>("maven") {
            from(components["java"])
            artifactId = "xiaoi-sdk-xiaoi"
            pom {
                name.set("xiaoi SDK host: XiaoAI")
                description.set("小爱宿主的配置（单文件 JSON）与安装角色协商；纯 JVM，无 Android 依赖")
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

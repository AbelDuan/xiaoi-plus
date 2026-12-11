plugins {
    `java-library`
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

dependencies {
    testImplementation(project(":sdk-protocol"))
    testImplementation(project(":sdk-client"))
    testImplementation(project(":core"))
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release.set(17)
}

sourceSets.test { java.setSrcDirs(listOf("src")) }

val sdkChecks = tasks.register<JavaExec>("sdkChecks") {
    dependsOn(tasks.testClasses)
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass.set("plus.xiaoi.test.TestMain")
}
tasks.test {
    dependsOn(sdkChecks)
    failOnNoDiscoveredTests.set(false) // TestMain runs the assertions above.
}

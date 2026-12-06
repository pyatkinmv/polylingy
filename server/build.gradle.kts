plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.spring)
    alias(libs.plugins.spring.boot)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    jvmToolchain(libs.versions.jdk.get().toInt())
    compilerOptions {
        optIn.addAll("kotlin.uuid.ExperimentalUuidApi", "kotlin.time.ExperimentalTime", "kotlinx.serialization.ExperimentalSerializationApi")
        freeCompilerArgs.add("-Xjsr305=strict")
    }
}

dependencies {
    implementation(platform(libs.spring.boot.bom))
    implementation(project(":core"))
    implementation(libs.spring.boot.starter.webmvc)
    implementation(libs.jackson.kotlin)
    implementation(libs.spring.boot.starter.jdbc)
    implementation(libs.spring.boot.starter.flyway)
    implementation(libs.flyway.postgresql)
    runtimeOnly(libs.postgresql)
    implementation(libs.google.cloud.storage)

    testImplementation(libs.spring.boot.starter.test)
    testImplementation(libs.spring.boot.testcontainers)
    testImplementation(libs.testcontainers.postgresql)
    // LocalStorageHelper: a Storage in memory, so GcsFileStore is tried without a bucket.
    testImplementation(libs.google.cloud.nio)
    testImplementation(libs.testcontainers.junit)
    testImplementation(kotlin("test"))
    // The contract tests of core (core/src/commonTest/.../sync), run here against the real server over HTTP.
    testImplementation(files(rootProject.file("core/build/classes/kotlin/jvm/test")))
}

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
}
// The tests of core are on the test classpath as compiled classes (see above), so they are compiled first.
tasks.named("compileTestKotlin") { dependsOn(":core:jvmTestClasses") }

// BuildProperties carries the version of the app code this server reads courses with (docs/content-format.md, "min_app_version").
springBoot { buildInfo() }

tasks.bootJar { archiveFileName.set("server.jar") }

// The tests of the whole stack build the image from this jar (docker-compose.yml), so it is there before they run.
tasks.named<Test>("test") { dependsOn(tasks.bootJar) }

// The server stamps every course it publishes with its own version as the first app that can read it (docs/content-format.md, "min_app_version"),
// so it must not be newer than the last app released: otherwise learners would be told to update to an app that does not exist.
// Run before putting the server anywhere that others reach (scripts/server-up.ps1 does); `docs/released-app-version` is changed when an installer goes out.
tasks.register("checkDeploy") {
    val released = rootProject.file("docs/released-app-version")
    val properties = rootProject.file("gradle.properties")
    doLast {
        fun numbers(text: String) = text.trim().takeWhile { it.isDigit() || it == '.' }.split('.').map(String::toInt)
        val server = numbers(properties.readLines().first { it.startsWith("version=") }.removePrefix("version="))
        val app = numbers(released.readText())
        val newer = server.zip(app).firstOrNull { (a, b) -> a != b }?.let { (a, b) -> a > b } ?: false
        if (newer) throw GradleException("The server is ${server.joinToString(".")}, newer than the last released app ${app.joinToString(".")} (docs/released-app-version): release the app first, or the courses it publishes will ask for an app that does not exist.")
        println("Deploy check: server ${server.joinToString(".")} is not newer than the released app ${app.joinToString(".")}.")
    }
}

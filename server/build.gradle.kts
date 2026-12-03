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

    testImplementation(libs.spring.boot.starter.test)
    testImplementation(libs.spring.boot.testcontainers)
    testImplementation(libs.testcontainers.postgresql)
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

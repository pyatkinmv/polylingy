plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kotlin.multiplatform.library)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.kover)
}

kotlin {
    jvmToolchain(libs.versions.jdk.get().toInt())

    jvm()

    android {
        namespace = "com.polylingy.core"
        compileSdk = 37
        minSdk = 29
    }

    compilerOptions {
        optIn.addAll("kotlin.uuid.ExperimentalUuidApi", "kotlin.time.ExperimentalTime", "kotlinx.serialization.ExperimentalSerializationApi")
    }

    sourceSets {
        commonMain.dependencies {
            api(libs.kotlinx.datetime)
            api(libs.kotlinx.serialization.json)
            api(project(":content"))
            api(libs.kotlin.logging)
        }
        jvmMain.dependencies {
            // kotlin-logging writes through SLF4J on the JVM; the app picks the backend (logback).
            api(libs.slf4j.api)
        }
        androidMain.dependencies {
            api(libs.slf4j.api)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
        jvmTest.dependencies {
            implementation(libs.json.schema.validator)
        }
    }
}

kover {
    reports {
        verify {
            rule { minBound(90) }
        }
    }
}

tasks.named("check") { dependsOn("koverVerify") }

// JUnit 5, so that the server's tests can run the contract tests of this module (see SyncContractSupport) on the same platform.
tasks.withType<Test>().configureEach { useJUnitPlatform() }

import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kotlin.multiplatform.library)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.compose.compiler)
}

kotlin {
    jvmToolchain(libs.versions.jdk.get().toInt())

    jvm("desktop")

    android {
        namespace = "com.polylingy.app"
        compileSdk = 37
        minSdk = 29
    }

    compilerOptions {
        optIn.addAll("kotlin.uuid.ExperimentalUuidApi", "kotlin.time.ExperimentalTime")
    }

    sourceSets {
        commonMain.dependencies {
            implementation(project(":client"))
            implementation(project(":content-compose"))
            implementation(libs.compose.runtime)
            implementation(libs.compose.foundation)
            implementation(libs.compose.material3)
            implementation(libs.compose.ui)
            implementation(libs.androidx.lifecycle.viewmodel.compose)
            implementation(libs.androidx.navigation.compose)
        }
        getByName("desktopMain").dependencies {
            implementation(compose.desktop.currentOs)
            implementation(libs.logback.classic)
            implementation(libs.jlayer)
        }
        getByName("desktopTest").languageSettings.optIn("androidx.compose.ui.test.ExperimentalTestApi")
        getByName("desktopTest").dependencies {
            implementation(kotlin("test"))
            implementation(libs.compose.ui.test)
        }
    }
}

// APP_VERSION constant generated from `version` in gradle.properties, so the UI shows the built version.
val generateAppVersion = tasks.register("generateAppVersion") {
    val appVersion = project.version.toString()
    val stage = (project.findProperty("releaseStage") as String?).orEmpty().trim()
    inputs.property("stage", stage)
    val outputDir = layout.buildDirectory.dir("generated/appVersion")
    inputs.property("version", appVersion)
    outputs.dir(outputDir)
    doLast {
        val file = outputDir.get().file("com/polylingy/app/AppVersion.kt").asFile
        file.parentFile.mkdirs()
        file.writeText(
            """
            |package com.polylingy.app
            |
            |/** Generated from `version` in gradle.properties. */
            |const val APP_VERSION = "$appVersion"
            |
            |/** Generated from `releaseStage` in gradle.properties: empty for a final release, else e.g. "alpha". */
            |const val APP_STAGE = "$stage"
            |
            |/** What the UI shows: the version and, when there is one, the stage. */
            |const val APP_VERSION_LABEL = "$appVersion${if (stage.isEmpty()) "" else " $stage"}"
            |""".trimMargin(),
        )
    }
}
kotlin.sourceSets.commonMain { kotlin.srcDir(generateAppVersion) }

// UI tests save screenshots of key screens here for manual (or Claude's) inspection.
tasks.withType<Test>().configureEach {
    val screenshots = layout.buildDirectory.dir("screenshots")
    systemProperty("polylingy.screenshots", screenshots.get().asFile.absolutePath)
    systemProperty("polylingy.logs", layout.buildDirectory.dir("test-logs").get().asFile.absolutePath)
    outputs.dir(screenshots)
    jvmArgs("--enable-native-access=ALL-UNNAMED")
}

/** The app version for macOS packages: jpackage there needs a first number of at least 1, so 0.MINOR.PATCH becomes 1.MINOR.PATCH. */
val macVersion: String = project.version.toString().let { v -> if (v.startsWith("0.")) "1." + v.removePrefix("0.") else v }

// `./gradlew :app:run -PpolylingyServer=http://host:port` runs the app against that server instead of the one on this computer (only this run, never the installer).
tasks.withType<JavaExec>().configureEach {
    if (name == "run") providers.gradleProperty("polylingyServer").orNull?.let { systemProperty("polylingy.server", it) }
}

compose.desktop {
    application {
        mainClass = "com.polylingy.app.MainKt"
        // Run on the toolchain JDK the code is compiled for, not on the JDK running Gradle.
        javaHome = javaToolchains.launcherFor {
            languageVersion = JavaLanguageVersion.of(libs.versions.jdk.get().toInt())
        }.get().metadata.installationPath.asFile.absolutePath
        // sqlite-jdbc loads a native library; JDK 24+ warns about that unless it's allowed explicitly.
        jvmArgs += "--enable-native-access=ALL-UNNAMED"

        nativeDistributions {
            // Each system builds only its own: packageMsi on Windows, packageDmg on macOS.
            targetFormats(TargetFormat.Msi, TargetFormat.Dmg)
            packageName = "Polylingy"
            packageVersion = project.version.toString()
            description = "Spaced-repetition language learning"
            vendor = "Polylingy"
            // From ./gradlew :app:suggestRuntimeModules (run it when a library is added); java.desktop is always included. jdk.httpserver is the loopback server of the Google sign-in: without it the installed app fails with ClassNotFoundException on sign-in.
            modules("java.instrument", "java.management", "java.naming", "java.net.http", "java.sql", "jdk.httpserver", "jdk.unsupported")

            windows {
                iconFile = project.file("icons/polylingy.ico")
                menuGroup = "Polylingy"
                shortcut = true
                perUserInstall = true
                dirChooser = true
                // Must never change: lets a newer .msi upgrade an installed version in place.
                upgradeUuid = "024500e5-77f0-4b9a-93dd-5617686569a0"
            }

            macOS {
                iconFile = project.file("icons/polylingy.icns")
                bundleID = "com.polylingy.app"
                dockName = "Polylingy"
                // jpackage on macOS rejects a version whose first number is 0, so 0.8.6 is packaged as 1.8.6.
                packageVersion = macVersion
                dmgPackageVersion = macVersion
            }
        }
    }
}

// The installer under a name that says the stage: ./gradlew :app:releaseMsi -> app/build/release/Polylingy-0.8.0-alpha.msi
tasks.register<Copy>("releaseMsi") {
    group = "distribution"
    description = "Builds the Windows installer and copies it to build/release under a name with the version and stage."
    dependsOn("packageMsi")
    val stage = (project.findProperty("releaseStage") as String?).orEmpty().trim()
    val name = "Polylingy-${project.version}" + (if (stage.isEmpty()) "" else "-$stage") + ".msi"
    from(layout.buildDirectory.dir("compose/binaries/main/msi")) { include("*.msi"); rename { name } }
    into(layout.buildDirectory.dir("release"))
}

// The same for macOS: ./gradlew :app:releaseDmg -> app/build/release/Polylingy-0.8.6-alpha.dmg (the name has the app's own version, not the 1.x inside)
tasks.register<Copy>("releaseDmg") {
    group = "distribution"
    description = "Builds the macOS disk image and copies it to build/release under a name with the version and stage."
    dependsOn("packageDmg")
    val stage = (project.findProperty("releaseStage") as String?).orEmpty().trim()
    val name = "Polylingy-${project.version}" + (if (stage.isEmpty()) "" else "-$stage") + ".dmg"
    from(layout.buildDirectory.dir("compose/binaries/main/dmg")) { include("*.dmg"); rename { name } }
    into(layout.buildDirectory.dir("release"))
}

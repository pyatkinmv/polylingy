import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
}

// The Android app: a thin shell round the shared `app` module (screens) with what only Android has: the data folder, the sound, the picture decoder, the sign-in.
// The release key lives outside the repository: ~/.polylingy/android/keystore.properties (storeFile, storePassword, keyAlias, keyPassword)
// next to polylingy-release.jks. Without it the release APK is built unsigned.
val keystoreProperties = Properties().apply {
    val file = file(System.getProperty("user.home") + "/.polylingy/android/keystore.properties")
    if (file.isFile) file.inputStream().use { load(it) }
}

android {
    namespace = "com.polylingy.android"

    signingConfigs {
        if (keystoreProperties.isNotEmpty()) create("release") {
            storeFile = file(keystoreProperties.getProperty("storeFile"))
            storePassword = keystoreProperties.getProperty("storePassword")
            keyAlias = keystoreProperties.getProperty("keyAlias")
            keyPassword = keystoreProperties.getProperty("keyPassword")
        }
    }
    compileSdk = 37

    defaultConfig {
        applicationId = "com.polylingy.app"
        minSdk = 29
        targetSdk = 36
        // The same number the desktop app shows (gradle.properties); versionCode grows with it: 0.10.6 -> 10006.
        val parts = project.version.toString().split('.').map { it.toInt() }
        versionCode = parts[0] * 1_000_000 + parts[1] * 1_000 + parts[2]
        versionName = project.version.toString()
        // The OAuth client of type "Web application" in Google Cloud: the server checks ID tokens against it (POLYLINGY_GOOGLE_CLIENT_ID). The Android client is found by Google itself from the package name and the signing key.
        buildConfigField("String", "GOOGLE_WEB_CLIENT_ID", "\"1031200248691-6rr20idrt0l98m9e0c760mbe47j1a4in.apps.googleusercontent.com\"")
    }

    buildFeatures {
        buildConfig = true
    }

    buildTypes {
        release {
            signingConfigs.findByName("release")?.let { signingConfig = it }
            isMinifyEnabled = false
        }
    }
}

dependencies {
    implementation(project(":app"))
    implementation(project(":client"))
    implementation(project(":core"))
    implementation(libs.compose.runtime)
    implementation(libs.compose.foundation)
    implementation(libs.compose.ui)
    implementation(libs.androidx.activity.compose)
    implementation(libs.sqldelight.android.driver)
    // Logs of the app (kotlin-logging goes through SLF4J) to System.err, which Android shows in logcat; without a backend they are dropped.
    implementation(libs.slf4j.simple)
    implementation(libs.androidx.credentials)
    implementation(libs.androidx.credentials.play)
    implementation(libs.googleid)
}

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
}

// The Android app: a thin shell round the shared `app` module (screens) with what only Android has: the data folder, the sound, the picture decoder, the sign-in.
android {
    namespace = "com.polylingy.android"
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
        buildConfigField("String", "GOOGLE_WEB_CLIENT_ID", "\"138850965227-gd0ek056golh5p7rbj6moqk520b8ljtf.apps.googleusercontent.com\"")
    }

    buildFeatures {
        buildConfig = true
    }

    buildTypes {
        release {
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
    implementation(libs.androidx.credentials)
    implementation(libs.androidx.credentials.play)
    implementation(libs.googleid)
}

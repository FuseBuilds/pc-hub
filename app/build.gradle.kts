plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "dev.pchub"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }
    buildToolsVersion = "37.0.0"

    defaultConfig {
        applicationId = "dev.pchub"
        minSdk = 36
        targetSdk = 37
        versionCode = 1
        versionName = "0.1"
    }
    buildTypes {
        release {
            // The same key as the builds from this PC, so either kind installs over the other and keeps the saved PCs and passwords.
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    buildFeatures {
        compose = true
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.12.00"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.13.1")
    // Google's own QR scanner screen, so the app needs no camera permission.
    implementation("com.google.android.gms:play-services-code-scanner:16.1.0")
    constraints {
        implementation("androidx.fragment:fragment:1.8.9") { because("the scanner asks for an old version that breaks permission requests") }
    }
    // SSH, for shutting down.
    implementation("com.github.mwiede:jsch:2.28.10")
}

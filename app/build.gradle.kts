plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Google sign-in and crash reports need app/google-services.json from the Firebase project.
// Until it is there the app still builds and runs fully on the phone, just without sign-in.
if (file("google-services.json").exists()) {
    apply(plugin = "com.google.gms.google-services")
    apply(plugin = "com.google.firebase.crashlytics")
}

android {
    namespace = "app.apogeehabits.android"
    compileSdk = 36

    defaultConfig {
        // Play app ID. It can't change after the first Play upload.
        // The watch app (wear/build.gradle.kts) must use the same applicationId.
        applicationId = "app.apogeehabits.android"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "1.0.0"
        // crash reports only from builds people actually use, not from Android Studio runs
        manifestPlaceholders["crashlyticsEnabled"] = true
    }

    buildTypes {
        debug {
            manifestPlaceholders["crashlyticsEnabled"] = false
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
        // Same shrunk build as release, signed with the debug key so it installs from Android Studio
        create("releaseTest") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += "release"
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true; buildConfig = true }
}

dependencies {
    implementation(project(":core"))

    val composeBom = platform("androidx.compose:compose-bom:2025.05.00")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.0")
    implementation("androidx.lifecycle:lifecycle-process:2.9.0")
    implementation("androidx.profileinstaller:profileinstaller:1.4.1")
    // daily Drive backup and the Health Connect refresh run in the background
    implementation("androidx.work:work-runtime-ktx:2.10.1")

    // Home-screen widgets
    implementation("androidx.glance:glance-appwidget:1.1.1")

    // Firebase: Google sign-in and crash reports (no data is stored in Firebase)
    implementation(platform("com.google.firebase:firebase-bom:33.13.0"))
    implementation("com.google.firebase:firebase-auth")
    implementation("com.google.firebase:firebase-crashlytics")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.10.2")

    // "Sign in with Google" via Android Credential Manager
    implementation("androidx.credentials:credentials:1.5.0")
    implementation("androidx.credentials:credentials-play-services-auth:1.5.0")
    implementation("com.google.android.libraries.identity.googleid:googleid:1.1.1")
    // Backup: permission for the app's own hidden folder in the person's Google Drive (drive.appdata)
    implementation("com.google.android.gms:play-services-auth:21.4.0")

    // Steps, exercise, sleep, water... from Health Connect (Pixel Watch / Fitbit write there)
    implementation("androidx.health.connect:connect-client:1.1.0")

    // Talks to the Pixel Watch app
    implementation("com.google.android.gms:play-services-wearable:19.0.0")
}

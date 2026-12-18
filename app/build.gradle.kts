plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

android {
    namespace = "com.scatterbrain.scatterfit"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.scatterbrain.scatterfit"
        minSdk = 28
        targetSdk = 35
        // CI stamps the run number into the version so every sideload is
        // self-identifying (Settings > Apps > ScatterFit shows it). Locally
        // built (no CI env) it falls back to a static version.
        // CI builds = 100000 + run number, always outrank local 100000 builds (INSTALL_FAILED_VERSION_DOWNGRADE fix)
        versionCode = 100000 + (System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 0)
        versionName = "0.1." + (System.getenv("GITHUB_RUN_NUMBER") ?: "local")

        // arm64-v8a only. The APK carried ML Kit barcode-scanning's native
        // libraries for four ABIs (arm64, armeabi-v7a, x86, x86_64): 21.6MB, of
        // which the phone uses 5.0MB. Sam's phone is arm64, and 15.3MB of every
        // download was libraries it can never load.
        //
        // Found 2026-12-18: downloading a build in the Rool Android app failed
        // with "'writeFile' failed with: Failed to allocate a 63559976 byte
        // allocation ... 29MB until OOM" - the client buffers the whole file in
        // memory and 63.5MB does not fit its 256MB heap. Dropping the other
        // three ABIs is the fix on this side.
        ndk {
            abiFilters += listOf("arm64-v8a")
        }
    }

    signingConfigs {
        // Pinned debug keystore: every CI build signs with the SAME key so
        // sideloaded updates install over each other and KEEP their Health
        // Connect permissions (ephemeral CI keystores meant every build was a
        // different "publisher" — uninstall/reinstall wiped the grants).
        create("stableDebug") {
            storeFile = file("../signing/debug.keystore")
            storePassword = "scatterfit"
            storeType = "PKCS12"
            keyAlias = "scatterfit-debug"
            keyPassword = "scatterfit"
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("stableDebug")
        }
        release {
            isMinifyEnabled = false
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
        // VERSION_NAME for the Settings screen's Version row (BuildConfig).
        buildConfig = true
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-text-google-fonts")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")
    implementation("androidx.health.connect:connect-client:1.1.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")

    implementation("com.google.mlkit:barcode-scanning:17.3.0")
    implementation("androidx.camera:camera-camera2:1.4.0")
    implementation("androidx.camera:camera-lifecycle:1.4.0")
    implementation("androidx.camera:camera-view:1.4.0")
    implementation("com.google.guava:guava:33.3.1-android")
    implementation("androidx.work:work-runtime-ktx:2.9.1")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.8.1")
}

tasks.withType<Test>().configureEach {
    testLogging {
        events("failed")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}

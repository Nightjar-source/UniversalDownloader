import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Isolated Android Proof of Concept for a real yt-dlp extraction engine
// (youtubedl-android). Built by CI only; never consumed by :app.
// Honest status: this module compiles/tests in CI; a LIVE permitted download on a
// device is a separate, still-pending verification step (see README.md).

plugins {
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeCompiler)
}

android {
    namespace = "com.universaldownloader.poc"
    compileSdk = libs.versions.compileSdk.get().toInt()

    defaultConfig {
        applicationId = "com.universaldownloader.poc"
        minSdk = libs.versions.minSdk.get().toInt()
        targetSdk = libs.versions.targetSdk.get().toInt()
        versionCode = 1
        versionName = "0.1.0-poc"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildFeatures {
        compose = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
        // youtubedl-android ships native runtime pieces (Python/yt-dlp) that must be
        // extracted to a real filesystem path before execution (upstream README:
        // android:extractNativeLibs="true").
        jniLibs { useLegacyPackaging = true }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    kotlin {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_21)
        }
    }

    lint {
        abortOnError = true
        checkReleaseBuilds = false
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }

    buildTypes {
        getByName("debug") {
            // CI-only module. Debug is the instrumented-test target, so minify
            // it with the same rules the shipped :app uses; the emulator job
            // then proves the reflective Python/yt-dlp runtime survives R8.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            // The instrumented test APK is minified by AGP 9 as well, and it
            // consumes its own rule set (`testProguardFiles`), not the app set.
            // Without this, androidx.test's errorprone annotations failed R8.
            testProguardFiles("proguard-rules.pro")
        }
        getByName("release") {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            testProguardFiles("proguard-rules.pro")
        }
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.viewmodel)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.okhttp)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.ui)

    // Real yt-dlp engine (Approach A). GPL-3.0 upstream: PoC-only, see
    // docs/THIRD_PARTY_LICENSE_AUDIT.md.
    implementation(libs.youtubedl.android.library)
    implementation(libs.youtubedl.android.ffmpeg)
    // Optional external downloader (official upstream README). Initialized and
    // actually used in YtDlpPocEngine, not dead weight.
    implementation(libs.youtubedl.android.aria2c)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    // Test-only Jackson at the exact version the engine's POM ships, so the
    // parse→map tests exercise the real deserialization path.
    testImplementation(libs.jackson.databind)

    // Instrumented tests (androidTest): run on an Android emulator in CI to
    // observe the real yt-dlp runtime. Never shipped in release builds.
    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.rules)
}

import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Mergeable Android library / component. No app code, no network uploads, no
// credential collection. Consumers can depend on `project(":karrar-downloader")`
// or publish it after choosing their own license/notice requirements.
plugins {
    alias(libs.plugins.androidLibrary)
}

android {
    namespace = "com.karrar.downloadmanager.downloader"
    compileSdk = libs.versions.compileSdk.get().toInt()

    defaultConfig {
        minSdk = libs.versions.minSdk.get().toInt()
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildFeatures {
        compose = false
    }

    packaging {
        jniLibs { useLegacyPackaging = true }
        resources { excludes += "/META-INF/{AL2.0,LGPL2.1}" }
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
    }
}

dependencies {
    api(libs.kotlinx.coroutines.core)
    api(libs.okhttp)
    api(libs.androidx.core.ktx)

    // Bundled Android CPython + yt-dlp + QuickJS + FFmpeg.
    // GPL-3.0 youtubedl-android wrapper; see license docs. aria2c is not
    // bundled because the app never passes `--downloader` (PoC-only).
    api(libs.youtubedl.android.library)
    api(libs.youtubedl.android.ffmpeg)

    testImplementation(libs.junit)
}

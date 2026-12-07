import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.androidApplication)
    // AGP 9 provides built-in Kotlin; org.jetbrains.kotlin.android is incompatible
    // with the AGP 9 new DSL (official AGP 9 release notes).
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.kotlinSerialization)
    alias(libs.plugins.ksp)
}

android {
    namespace = "com.karrar.downloadmanager"
    compileSdk = libs.versions.compileSdk.get().toInt()

    defaultConfig {
        applicationId = "com.karrar.downloadmanager"
        minSdk = libs.versions.minSdk.get().toInt()
        targetSdk = libs.versions.targetSdk.get().toInt()
        versionCode = 150
        versionName = "1.5.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildFeatures {
        buildConfig = true
        compose = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
        // youtubedl-android bundles Python/yt-dlp/FFmpeg/aria2c native runtime
        // that must be extracted to a filesystem path before execution.
        jniLibs { useLegacyPackaging = true }
        dex { useLegacyPackaging = false }
    }

    signingConfigs {
        create("release") {
            // Prefer CI env vars; fallback to local Nightjar.keystore (same as caliq5 project).
            val storePath = System.getenv("ANDROID_KEYSTORE_FILE")
            val storePass = System.getenv("ANDROID_KEYSTORE_PASSWORD")
            val alias = System.getenv("ANDROID_KEY_ALIAS")
            val keyPass = System.getenv("ANDROID_KEY_PASSWORD")
            val localKeystore = file("Nightjar.keystore")
            if (!storePath.isNullOrBlank() && !storePass.isNullOrBlank() &&
                !alias.isNullOrBlank() && !keyPass.isNullOrBlank()
            ) {
                storeFile = file(storePath)
                storePassword = storePass
                keyAlias = alias
                keyPassword = keyPass
                enableV1Signing = true
                enableV2Signing = true
            } else if (localKeystore.exists()) {
                storeFile = localKeystore
                storePassword = "19941994"
                keyAlias = "Nightjar"
                keyPassword = "19941994"
                enableV1Signing = true
                enableV2Signing = true
            }
        }
    }

    // One ABI per APK: the bundled Python/FFmpeg/aria2c runtimes are ~55 MB
    // each; shipping all four ABIs inflated the universal APK to ~227 MB.
    // Phones use arm64-v8a (modern) or armeabi-v7a (older); x86 is only needed
    // by emulators, which run the separate PoC module in CI.
    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a")
            isUniversalApk = false
        }
    }

    buildTypes {
        getByName("release") {
            // Deliberately NOT minified. The bundled engine (youtubedl-android)
            // reaches its Python/FFmpeg layer through reflection, ServiceLoader
            // and JNI, and full-mode R8 renames/merges those classes. Every
            // shipped APK then failed at engine init with an obfuscated class
            // name as the error message (e.g. "no0"), while the unminified PoC
            // worked. Until the engine can be exercised behind R8 on a device,
            // ship the configuration that actually runs.
            isMinifyEnabled = false
            isShrinkResources = false
            signingConfig = signingConfigs.getByName("release")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        getByName("debug") {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    kotlin {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_21)
            optIn.addAll(
                "androidx.compose.foundation.layout.ExperimentalLayoutApi",
                "androidx.compose.material3.ExperimentalMaterial3Api",
                "androidx.compose.material3.ExperimentalMaterial3ExpressiveApi",
                "androidx.media3.common.util.UnstableApi"
            )
        }
    }

    lint {
        abortOnError = true
        checkReleaseBuilds = true
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.foundation.layout)
    implementation(libs.androidx.compose.ui)
    // Official Material 3 Adaptive window size classes (1.3.0 stable) replace
    // BoxWithConstraints for whole-screen layout decisions.
    implementation(libs.androidx.compose.material3.adaptive)
    implementation(libs.androidx.window)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(project(":karrar-downloader"))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.lifecycle.viewmodel)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.navigation3.runtime)
    implementation(libs.androidx.navigation3.ui)
    implementation(libs.okhttp)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.ui)
    implementation(libs.coil.compose)

    // Real yt-dlp extraction engine in the shipped app. GPL-3.0 wrapper +
    // GPL-2.0 aria2 + FFmpeg/Python terms: see docs/THIRD_PARTY_LICENSE_AUDIT.md.
    implementation(libs.youtubedl.android.library)
    implementation(libs.youtubedl.android.ffmpeg)
    implementation(libs.youtubedl.android.aria2c)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}





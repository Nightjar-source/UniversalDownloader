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
        versionCode = 220
        versionName = "1.8.43"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // App ships English + Arabic only; drop unused locale resources from deps.
        resourceConfigurations += listOf("en", "ar")
    }

    buildFeatures {
        buildConfig = true
        compose = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
            excludes += "/META-INF/*.version"
            excludes += "/META-INF/DEPENDENCIES"
            excludes += "/META-INF/INDEX.LIST"
            excludes += "**/*.kotlin_metadata"
            excludes += "DebugProbesKt.bin"
            excludes += "kotlin-tooling-metadata.json"
            // Documentation/licence text inside jars is never read at runtime.
            excludes += "/META-INF/LICENSE*"
            excludes += "/META-INF/NOTICE*"
            excludes += "/META-INF/*.txt"
        }
        // youtubedl-android bundles Python/yt-dlp/FFmpeg/aria2c native runtime
        // that must be extracted to a filesystem path before execution.
        jniLibs { useLegacyPackaging = true }
        dex { useLegacyPackaging = false }
    }

    // Play/AGP dependency metadata is not needed in a sideloaded APK.
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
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
            // R8 shrinks the unminified ~77 MB dex down to the classes the app
            // really reaches. Obfuscation stays off on purpose: the engine's
            // Python unzipper reported opaque class names (e.g. "no0") when R8
            // renamed merged Apache Commons classes, so names are kept while
            // unused code is still removed. The keep rules in proguard-rules.pro
            // pin the reflective engine surface, and the PoC emulator job runs
            // the same rules against a real minified release build.
            isMinifyEnabled = true
            isShrinkResources = true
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
                "androidx.compose.animation.ExperimentalSharedTransitionApi",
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
    implementation(libs.media3.session)
    implementation(libs.coil.compose)

    // Real yt-dlp extraction engine in the shipped app. FFmpeg is required for
    // video+audio merging and the guaranteed MP3 path. aria2c is bundled as
    // yt-dlp's external downloader (`libaria2c.so`) for faster multi-connection
    // transfers and resilient retries on large media.
    // GPL-3.0 wrapper + FFmpeg/Python/aria2 terms: see docs/THIRD_PARTY_LICENSE_AUDIT.md.
    implementation(libs.youtubedl.android.library)
    implementation(libs.youtubedl.android.ffmpeg)
    implementation(libs.youtubedl.android.aria2c)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}






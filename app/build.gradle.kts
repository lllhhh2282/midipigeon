// Copyright (C) 2026 GeekPigeon
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.plugin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

android {
    namespace = "io.geekpigeon.midiplayer"
    compileSdk = 37

    defaultConfig {
        applicationId = "io.geekpigeon.midiplayer"
        minSdk = 28
        targetSdk = 37
        versionCode = 10200
        versionName = "1.2.0"
        // T1.3 W-int: runner for the single instrumented smoke test (plan §13)
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        create("release") {
            // Signing material comes from the environment (CI secrets) or
            // ~/.gradle/gradle.properties — never from the repo. When the
            // variables are absent (e.g. F-Droid builds) release stays unsigned.
            val ksPath = System.getenv("MP_KEYSTORE_PATH")
                ?: providers.gradleProperty("midipigeon.keystorePath").orNull
            val storePw = System.getenv("MP_STORE_PASSWORD")
                ?: providers.gradleProperty("midipigeon.storePassword").orNull
            val keyPw = System.getenv("MP_KEY_PASSWORD")
                ?: providers.gradleProperty("midipigeon.keyPassword").orNull
            if (ksPath != null && storePw != null && keyPw != null) {
                storeFile = file(ksPath)
                storePassword = storePw
                keyAlias = System.getenv("MP_KEY_ALIAS") ?: "midipigeon"
                keyPassword = keyPw
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Sign only when the release signing material is present.
            signingConfigs.findByName("release")?.takeIf {
                it.storeFile != null && it.storePassword != null && it.keyPassword != null
            }?.let { signingConfig = it }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures { compose = true }

    packaging {
        jniLibs {
            // Keep uncompressed so the platform can mmap native libraries.
            useLegacyPackaging = false
            pickFirsts += "**/libmidipigeon.so"
        }
    }
}

dependencies {
    implementation(project(":core:model"))
    implementation(project(":core:data"))
    implementation(project(":core:ui"))
    // P0.5 W-int: DiagnoseActivity (src/debug) — NativeEngine (contract C) + SMF/transform checks
    implementation(project(":core:synth"))
    implementation(project(":core:midi"))
    // T1.2: PlaybackController + PlaybackService (manifest-declared)
    implementation(project(":core:playback"))
    // T3.5/T4: ExportService + MidiIoRouter + virtual MIDI device (manifest-declared)
    implementation(project(":core:midiio"))
    implementation(libs.androidx.glance.appwidget)
    implementation(project(":feature:player"))
    implementation(project(":feature:library"))
    implementation(project(":feature:soundfont"))
    implementation(project(":feature:settings"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.navigation.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.hilt.navigation.compose)

    // T1.3 W-int: the project's only androidTest (plan §13) needs JUnit4 on device.
    // toml is orchestrator-owned/frozen, so coordinates are inline; move them to
    // catalog aliases if instrumentation tests ever grow (they must not, plan §13).
    // Note: ext:junit alone does NOT contain AndroidJUnitRunner (device-only gap,
    // compile passes without it) — androidx.test:runner is required.
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
}

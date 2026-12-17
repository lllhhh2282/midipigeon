// Copyright (C) 2026 GeekPigeon
import com.android.build.api.variant.FilterConfiguration

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.plugin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

// Per-ABI split APKs are enabled by default so release outputs stay under
// IzzyOnDroid's 30 MB per-APK limit and local builds match CI / reproducible
// builds. Pass -PsplitAbi=false to build a single monolithic APK instead.
val enableAbiSplits = providers.gradleProperty("splitAbi")
    .map { it.toBoolean() }
    .getOrElse(true)

// Suffix offsets appended to `defaultConfig.versionCode * 10` when ABI splits
// are active. Ordering ensures 64-bit devices prefer their native split over
// 32-bit fallback, and every device prefers its native split over universal:
//   x86_64 (4) > [x86 (3)] > arm64-v8a (2) > armeabi-v7a (1) > universal (0)
// Using a suffix (rather than a prefix) keeps versionCodes strictly monotonic
// across releases regardless of ABI (e.g. 1.2.1 universal 102010 > 1.2.0 x86_64 102004).
val abiVersionOffsets = mapOf(
    "armeabi-v7a" to 1,
    "arm64-v8a" to 2,
    "x86" to 3,
    "x86_64" to 4,
)

android {
    namespace = "io.geekpigeon.midiplayer"
    compileSdk = 37
    // Match the NDK used by native/build_all.sh when present so AGP's stripReleaseDebugSymbols
    // finds llvm-strip on CI / F-Droid (skipped on the JVM-only PR job that has no NDK/jniLibs).
    val pinnedNdk = "27.0.12077973"
    val sdkRoot = System.getenv("ANDROID_HOME") ?: System.getenv("ANDROID_SDK_ROOT")
    if (sdkRoot != null && file("$sdkRoot/ndk/$pinnedNdk").isDirectory) {
        ndkVersion = pinnedNdk
    }

    defaultConfig {
        applicationId = "io.geekpigeon.midiplayer"
        minSdk = 28
        targetSdk = 37
        versionCode = 10201
        versionName = "1.2.1"
        // Runner for the single instrumented smoke test
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    splits {
        abi {
            isEnable = enableAbiSplits
            reset()
            include("armeabi-v7a", "arm64-v8a", "x86_64")
            isUniversalApk = true
        }
    }

    dependenciesInfo {
        // Omit Google's encrypted dependency metadata SigningBlock — required
        // for IzzyOnDroid & F-Droid inclusion and reproducible builds.
        includeInApk = false
        includeInBundle = false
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
            // Exclude transitive AndroidX native libs (e.g. libandroidx.graphics.path.so)
            // for ABIs that native/build_all.sh does not build, so the universal APK
            // never advertises an unsupported ABI without libmidipigeon.so.
            excludes += setOf("lib/x86/**", "lib/riscv64/**")
        }
    }
}

if (enableAbiSplits) {
    androidComponents {
        onVariants { variant ->
            variant.outputs.forEach { output ->
                val abiName = output.filters
                    .find { it.filterType == FilterConfiguration.FilterType.ABI }
                    ?.identifier
                val abiOffset = if (abiName != null) {
                    abiVersionOffsets[abiName]
                        ?: error("Unsupported ABI split '$abiName'; add it to abiVersionOffsets")
                } else {
                    0 // universal APK
                }
                val baseCode = output.versionCode.orNull
                    ?: error("defaultConfig.versionCode must be set")
                output.versionCode.set(baseCode * 10 + abiOffset)
            }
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

    // The project's single instrumented smoke test needs JUnit4 on device.
    // Inline coordinates; move to the version catalog if instrumentation tests grow.
    // Note: ext:junit alone does NOT contain AndroidJUnitRunner (device-only gap,
    // compile passes without it) — androidx.test:runner is required.
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
}

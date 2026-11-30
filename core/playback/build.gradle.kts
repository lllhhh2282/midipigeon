// Copyright (C) 2026 GeekPigeon
plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.hilt)
    alias(libs.plugins.ksp)
}

android {
    namespace = "io.geekpigeon.midiplayer.core.playback"
    compileSdk = 37

    defaultConfig { minSdk = 28 }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(project(":core:model"))
    implementation(project(":core:midi"))
    implementation(project(":core:synth"))
    implementation(project(":core:data")) // T6.1: LibraryRepository（Auto 媒体浏览数据源）

    implementation(libs.androidx.core.ktx)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.media3.session) // T1.6: MediaLibraryService + SimpleBasePlayer
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
}

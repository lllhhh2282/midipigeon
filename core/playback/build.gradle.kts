plugins {
    alias(libs.plugins.android.library)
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

    implementation(libs.androidx.core.ktx)
    implementation(libs.kotlinx.coroutines.core)
}

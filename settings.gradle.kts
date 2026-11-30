// Copyright (C) 2026 GeekPigeon
pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google\\.android.*")
                includeGroupByRegex("androidx.*")
                includeGroupByRegex("com\\.google\\.devtools\\.ksp.*")
                includeGroupByRegex("com\\.google\\.dagger.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    // Default PREFER_PROJECT mode on purpose: the local machine's global
    // init script (~/.gradle/init.d/aliyun-mirrors.gradle) injects Aliyun
    // mirrors at project level; FAIL_ON_PROJECT_REPOS would hard-fail there.
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "MIDIPigeon"

enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

include(
    ":app",
    ":core:model",
    ":core:midi",
    ":core:synth",
    ":core:playback",
    ":core:data",
    ":core:midiio",
    ":core:ui",
    ":feature:player",
    ":feature:library",
    ":feature:soundfont",
    ":feature:settings",
)

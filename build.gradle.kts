// Copyright (C) 2026 GeekPigeon
// Top-level build file. Plugins are declared here (apply=false) and applied
// in module build files. The version catalog lives in gradle/libs.versions.toml
// (orchestrator-owned shared file — tracks may only append entries, never
// delete or modify existing ones, see plan §15.2-3).

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.plugin.compose) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.hilt) apply false
}

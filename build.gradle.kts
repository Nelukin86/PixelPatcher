// Top-level build file for PixelPatcher multi-module Android project.
// AGP 9.x provides built-in Kotlin support; org.jetbrains.kotlin.android is intentionally omitted.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.hilt.android) apply false
}

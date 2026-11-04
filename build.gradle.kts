plugins {
    // AGP 9 has built-in Kotlin support; only the Compose compiler plugin is added on top.
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.ksp) apply false
}

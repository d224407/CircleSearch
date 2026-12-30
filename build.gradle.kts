buildscript {
    repositories { google(); mavenCentral() }
    // Overrides the Kotlin version bundled with AGP
    dependencies { classpath(libs.kotlin.gradle.plugin) }
}

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
}

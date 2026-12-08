// The Android and KSP plugins are applied only in :app, so :core builds without the Android SDK
// (./gradlew -PwithApp=false :core:test).
plugins {
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
}

subprojects {
    // Lock resolved versions so the CVE scan (OSV-Scanner) can read gradle.lockfile.
    dependencyLocking { lockAllConfigurations() }
}

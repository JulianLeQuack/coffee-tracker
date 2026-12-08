// Plugins are declared in the modules, not here: :app loads AGP and the Kotlin plugin together in one
// classloader (needed by AGP's built-in Kotlin), and :core builds without the Android SDK
// (./gradlew -PwithApp=false :core:test).

subprojects {
    // Lock resolved versions so the CVE scan (OSV-Scanner) can read gradle.lockfile.
    dependencyLocking { lockAllConfigurations() }
}

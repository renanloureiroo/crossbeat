// Versions confirmed against Google Maven and Maven Central on 2026-11-26 (research.md R13).
plugins {
    id("com.android.application") version "9.5.3" apply false
    // AGP 9 has built-in Kotlin; this plugin pins the Kotlin/Compose compiler to 2.4.21.
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.21" apply false
}

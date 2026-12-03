plugins {
    id("com.android.application") version "9.5.3" apply false
    // AGP 9 has built-in Kotlin; this plugin pins the Compose compiler.
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.21" apply false
    id("com.squareup.wire") version "7.2.2" apply false
}

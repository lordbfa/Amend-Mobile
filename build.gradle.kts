plugins {
    // AGP 9: Kotlin is built in (no separate kotlin-android plugin). The Compose compiler
    // plugin's version sets the Kotlin version for the whole build.
    id("com.android.application") version "9.5.3" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.3.21" apply false
}

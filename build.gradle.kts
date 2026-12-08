plugins {
    id("com.android.application") version "9.0.1" apply false
    // AGP 9 compiles Kotlin itself (built-in Kotlin, KGP 2.2.10); only the Compose compiler is a plugin
    id("org.jetbrains.kotlin.plugin.compose") version "2.2.10" apply false
}

plugins {
    application
    // the Android app's Kotlin version
    kotlin("jvm") version "2.1.0"
}

repositories {
    mavenCentral()
}

dependencies {
    // the JVM build of the same libsignal the Android app uses (libsignal-android 0.86.5)
    implementation("org.signal:libsignal-client:0.86.5")
    implementation("com.google.code.gson:gson:2.11.0")
}

kotlin {
    jvmToolchain(21)
    // the Android app's own protocol code (pure Kotlin): the "phones" in AndroidInterop
    sourceSets["main"].kotlin.srcDir("../../app/src/main/java/app/amend/messenger/core")
}

application {
    mainClass.set("Interop")
}

// browser (WebAssembly) against the real Android app code
tasks.register<JavaExec>("androidInterop") {
    group = "verification"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("AndroidInteropKt")
}

plugins {
    application
}

repositories {
    mavenCentral()
}

dependencies {
    // the JVM build of the same libsignal the Android app uses (libsignal-android 0.86.5)
    implementation("org.signal:libsignal-client:0.86.5")
    implementation("com.google.code.gson:gson:2.11.0")
}

java {
    toolchain { languageVersion.set(JavaLanguageVersion.of(21)) }
}

application {
    mainClass.set("Interop")
}

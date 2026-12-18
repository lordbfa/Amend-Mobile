plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    // Renders the real watch screens to PNGs (Play Store screenshots): ./gradlew :wear:recordRoborazziDebug
    id("io.github.takahirom.roborazzi") version "1.81.0"
}

android {
    namespace = "app.amend.wear"
    // Android 17 (API 37.2): what current AndroidX (Compose 1.13, tor-android 0.4.9) is built against
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        // Same app id as the phone app: Wear OS pairs them and Google Play ships them together.
        applicationId = "app.amend.messenger"
        minSdk = 30 // Wear OS 3+: Pixel Watch, Galaxy Watch4 and newer
        targetSdk = 36
        versionCode = 1_000_000 + (project.property("amend.versionCode") as String).toInt()
        versionName = project.property("amend.versionName") as String
    }

    signingConfigs {
        // public development key: debug builds only (see app/build.gradle.kts)
        create("dev") {
            storeFile = file("../app/amend-dev.keystore")
            storePassword = "amenddev"
            keyAlias = "amend"
            keyPassword = "amenddev"
        }
        // The private release key, only from outside the repository: environment variables
        // (CI secrets) or ~/.gradle/gradle.properties. Without it the release build is unsigned.
        val releaseStore = (System.getenv("AMEND_RELEASE_STORE_FILE") ?: project.findProperty("amend.release.storeFile") as String?)
            ?.let { file(it) }?.takeIf { it.isFile }
        if (releaseStore != null) {
            create("release") {
                storeFile = releaseStore
                storePassword = System.getenv("AMEND_RELEASE_STORE_PASSWORD") ?: project.findProperty("amend.release.storePassword") as String?
                keyAlias = System.getenv("AMEND_RELEASE_KEY_ALIAS") ?: project.findProperty("amend.release.keyAlias") as String?
                keyPassword = System.getenv("AMEND_RELEASE_KEY_PASSWORD") ?: project.findProperty("amend.release.keyPassword") as String?
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug" // pairs with the phone's debug build
            signingConfig = signingConfigs.getByName("dev")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = if (project.findProperty("amend.unsigned") == "true") null else signingConfigs.findByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true }
    testOptions { unitTests { isIncludeAndroidResources = true } }
    lint { checkReleaseBuilds = System.getenv("CI") != null }
}

kotlin {
    compilerOptions {
        jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2026.12.00")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.wear.compose:compose-material:1.4.1")
    implementation("androidx.wear.compose:compose-foundation:1.4.1")
    implementation("androidx.wear.compose:compose-navigation:1.4.1")
    implementation("androidx.wear:wear-input:1.1.0")
    implementation("androidx.wear.tiles:tiles:1.6.2")
    // play-services-wearable pulls in fragment 1.1.0, which Play reports as outdated
    implementation("androidx.fragment:fragment:1.9.1")
    implementation("androidx.wear.protolayout:protolayout:1.4.2")
    implementation("androidx.wear.protolayout:protolayout-material:1.4.2")
    implementation("com.google.guava:guava:33.3.1-android")
    implementation("com.google.android.gms:play-services-wearable:19.0.0")
    // the pairing QR code (open source, same library the phone uses to read it)
    implementation("com.google.zxing:core:3.5.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.9.0")

    testImplementation(composeBom)
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.18.1")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    testImplementation("io.github.takahirom.roborazzi:roborazzi:1.81.0")
    testImplementation("io.github.takahirom.roborazzi:roborazzi-compose:1.81.0")
    testImplementation("io.github.takahirom.roborazzi:roborazzi-junit-rule:1.81.0")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}

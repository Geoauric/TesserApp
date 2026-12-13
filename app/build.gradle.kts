plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("com.google.protobuf")
}

android {
    namespace = "dev.tesserapp"
    compileSdk = 34

    defaultConfig {
        applicationId = "dev.tesserapp"
        // LineageOS 16.0 = Android 9 = API 28 (and 17.1 = Android 10 = API 29, the first target device).
        // Everything used exists since API 26 (notification channels, adaptive icons, startForegroundService).
        minSdk = 28
        // Deliberately 29: the app is sideloaded (no Play Store), and 29 avoids the foreground-service-type
        // rules of API 34. An API 29 target runs fine on Android 9.
        targetSdk = 29
        versionCode = 1
        // CI appends the commit, so the running build can be told apart from older ones.
        versionName = "0.1.0+" + (System.getenv("GITHUB_SHA")?.take(7) ?: "local")
    }

    // Release signing is only configured when CI (or you) provide a keystore via env vars.
    val keystorePath: String? = System.getenv("ANDROID_KEYSTORE_FILE")
    signingConfigs {
        // A fixed debug key (committed on purpose, it protects nothing): every CI build is signed alike,
        // so `adb install -r` updates an installed build instead of failing on a signature mismatch.
        getByName("debug") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
        if (keystorePath != null) {
            create("release") {
                storeFile = file(keystorePath)
                storePassword = System.getenv("ANDROID_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("ANDROID_KEY_ALIAS")
                keyPassword = System.getenv("ANDROID_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            // R8 off: protobuf-lite + reflection-free code is small enough, fewer surprises.
            isMinifyEnabled = false
            if (keystorePath != null) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
        // Print what failed (and why) into the build output, not just "tests failed".
        unitTests.all {
            it.testLogging {
                events("failed")
                exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
            }
        }
    }

    // targetSdk 29 would otherwise trip the "expired target SDK" lint check on release builds.
    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
}

// No native code on purpose: the APK is pure JVM bytecode and therefore runs unchanged
// on 32-bit ARM (armeabi-v7a). Keep it that way, or add abiFilters when adding NDK code.

protobuf {
    protoc {
        artifact = "com.google.protobuf:protoc:3.25.3"
    }
    generateProtoTasks {
        all().forEach { task ->
            task.builtins {
                maybeCreate("java").option("lite")
            }
        }
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    implementation("com.google.protobuf:protobuf-javalite:3.25.3")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}

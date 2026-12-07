plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Test-1 packages no native library at all; test-2 adds exactly one .so. Everything else,
// including the signing key, compileSdk and AGP version, is the same as the real app.
val test2: Boolean = providers.gradleProperty("test2").isPresent

android {
    namespace = "com.soultechnologies.soultermx.diagtest"
    compileSdk = 34
    ndkVersion = "26.1.10909125"

    defaultConfig {
        applicationId = "com.soultechnologies.soultermx.diagtest"
        minSdk = 26
        targetSdk = 28
        versionCode = 1
        versionName = "1.0.0"
        ndk { abiFilters += listOf("arm64-v8a") }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    packaging {
        jniLibs {
            if (!test2) excludes += setOf("**/libdummytest.so")
        }
    }

    signingConfigs {
        create("soul") {
            storeFile = file("../app/soultermx.keystore")
            storePassword = "soultermx123"
            keyAlias = "soultermx"
            keyPassword = "soultermx123"
            enableV1Signing = true
            enableV2Signing = true
            enableV3Signing = true
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("soul")
        }
    }
}

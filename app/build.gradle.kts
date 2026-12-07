plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Diagnostic install tests. -Pdiag=a drops the Debian rootfs; -Pdiag=b drops the native
// libraries, the large assets and the microphone permission. Nothing else changes.
val diag: String = providers.gradleProperty("diag").orNull.orEmpty()
// -Pappid=... overrides the installed package name without touching the code or the namespace.
val appIdOverride: String = providers.gradleProperty("appid").orNull.orEmpty()
// -Pstub swaps the real launcher activity for a one-line stub.
val stub: Boolean = providers.gradleProperty("stub").isPresent

android {
    namespace = "com.soultechnologies.soultermx"
    compileSdk = 34
    ndkVersion = "26.1.10909125"

    defaultConfig {
        applicationId = appIdOverride.ifEmpty { "com.soultechnologies.soultermx" }
        minSdk = 26
        // targetSdk 28 on purpose: the mind executes binaries and shell tools from app storage,
        // which Android 10+ blocks for targetSdk >= 29. Same trick Termux and SoulTerm use.
        targetSdk = 28
        versionCode = 1
        versionName = "1.0.0"
        ndk { abiFilters += listOf("arm64-v8a") }
        externalNativeBuild {
            cmake {
                arguments += listOf("-DANDROID_STL=c++_shared")
                cppFlags += listOf("-O3", "-fexceptions", "-frtti")
            }
        }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    androidResources {
        noCompress += listOf("bin")
        when (diag) {
            "a" -> ignoreAssetsPattern = "!debian.bin"
            "b" -> ignoreAssetsPattern = "!debian.bin:!*.bin"
        }
    }

    sourceSets {
        // diag-b ships without the permissions the working app does not request either.
        if (diag == "b") getByName("release").manifest.srcFile("src/diagb/AndroidManifest.xml")
        if (stub) {
            getByName("main").java.exclude("com/soultechnologies/soultermx/MainActivity.kt")
            getByName("main").java.srcDir("src/diagstub")
        }
    }
    buildFeatures { compose = true }
    composeOptions { kotlinCompilerExtensionVersion = "1.5.14" }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }

    packaging {
        jniLibs {
            useLegacyPackaging = true
            if (diag == "b") excludes += setOf("**/*.so")
            // Never strip the proot and shell binaries. Everything else is stripped, which is what
            // the NDK does by default: libsoulmind.so was carrying 46 MB of debug data into the APK
            // and the whole download for a phone that has little space left.
            keepDebugSymbols += listOf(
                "**/libproot*.so",
                "**/libtalloc*.so",
                "**/libandroid-*.so",
                "**/libzx.so",
                "**/libresolv_wrapper.so",
                "**/libsshpass.so",
            )
        }
        resources.excludes += setOf(
            "META-INF/LICENSE*", "META-INF/NOTICE*", "META-INF/DEPENDENCIES",
            "META-INF/*.SF", "META-INF/*.RSA", "META-INF/*.DSA",
            "META-INF/versions/9/module-info.class", "module-info.class",
        )
    }

    signingConfigs {
        create("soul") {
            storeFile = file("soultermx.keystore")
            storePassword = "soultermx123"
            keyAlias = "soultermx"
            keyPassword = "soultermx123"
            enableV1Signing = true
            enableV2Signing = true
            enableV3Signing = true
        }
    }

    testOptions { unitTests.isReturnDefaultValues = true }

    lint {
        disable += setOf("SdCardPath", "ExpiredTargetSdkVersion", "ChromeOsAbiSupport", "GradleDependency")
        abortOnError = false
        warningsAsErrors = false
        checkReleaseBuilds = false
    }

    buildTypes {
        debug { signingConfig = signingConfigs.getByName("soul") }
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("soul")
        }
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.2")
    implementation(platform("androidx.compose:compose-bom:2024.06.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")

    implementation("org.apache.commons:commons-compress:1.26.2")
    implementation("org.tukaani:xz:1.9")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}

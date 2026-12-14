plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.soultechnologies.soultermx"
    compileSdk = 34
    ndkVersion = "26.1.10909125"

    defaultConfig {
        applicationId = "com.soultechnologies.soultermx"
        minSdk = 26
        // targetSdk 28 on purpose: the mind executes binaries and shell tools from app storage,
        // which Android 10+ blocks for targetSdk >= 29. Same trick Termux and SoulTerm use.
        targetSdk = 28
        // 4 / 1.0.3: the terminal on a real pty. Bumped every release so it installs in place.
        versionCode = 49
        versionName = "1.1.0"
        // Baked at build time from the RUNNER_TOKEN environment variable, which CI fills from a
        // repository secret. Empty in every local build and in the repo, and empty is fine: the
        // app says so at the moment the runner is used, because a missing token must never block a
        // model delivery. The value never appears on a command line.
        val runnerToken: String = System.getenv("RUNNER_TOKEN") ?: ""
        buildConfigField("String", "RUNNER_TOKEN", "\"$runnerToken\"")
        // The model download token: fine-grained, this repository only, Contents read only. Baked
        // the same way as the runner token, and empty is fine: RemoteToken falls back to the
        // runner token so a build with no narrow secret still fetches its own weights.
        val modelToken: String = System.getenv("GH_MODEL_TOKEN") ?: ""
        buildConfigField("String", "GH_MODEL_TOKEN", "\"$modelToken\"")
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

    androidResources { noCompress += listOf("bin", "gguf") }
    // BuildConfig carries the runner token so a build can ship it without him pasting anything.
    buildFeatures {
        compose = true
        buildConfig = true
    }
    composeOptions { kotlinCompilerExtensionVersion = "1.5.14" }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }

    packaging {
        // BouncyCastle ships the same OSGI manifest three times; the certificate code does not
        // need any of them, so the duplicates are excluded rather than merged.
        resources {
            excludes += setOf("META-INF/versions/9/OSGI-INF/MANIFEST.MF", "META-INF/versions/9/module-info.class")
        }
        jniLibs {
            // Diagnostic build: do not extract the native libraries. The installer then has no
            // staging/extraction step, and the loader maps the .so straight out of the APK.
            useLegacyPackaging = false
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
        val studioDebugKeystore = file("${rootDir}/debug.keystore")
        if (studioDebugKeystore.exists()) {
            create("debugConfig") {
                storeFile = studioDebugKeystore
                storePassword = "android"
                keyAlias = "androiddebugkey"
                keyPassword = "android"
            }
        }
        create("soul") {
            storeFile = file("soultermx.keystore")
            // The password comes from SOULTERMX_STORE_PASS (environment first, then a gradle
            // property) so it does not have to sit in the file. The fallback is the value every
            // build so far used: the same key must keep signing, because a new key would make him
            // uninstall and lose his data.
            val storePass: String = System.getenv("SOULTERMX_STORE_PASS")
                ?: (project.findProperty("SOULTERMX_STORE_PASS") as String?)
                ?: "soultermx123"
            storePassword = storePass
            keyAlias = "soultermx"
            keyPassword = storePass
            enableV1Signing = true
            enableV2Signing = true
            enableV3Signing = true
        }
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
        // The screenshot test reads the corpus assets, so the unit test JVM needs them.
        unitTests.isIncludeAndroidResources = true
        // The 342-tool library makes the corpus tests read the whole index, and the default test
        // JVM died with OutOfMemoryError on the first run that did so. 2 GB is for the test JVM
        // only; the app on the phone is untouched.
        unitTests.all {
            it.maxHeapSize = "2g"
            // Name the test in the log as it starts: the corpus tests died with OutOfMemoryError
            // and the default report says only "Test worker", which is no use in CI.
            it.testLogging {
                events("started", "failed")
                exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
            }
        }
    }

    lint {
        disable += setOf("SdCardPath", "ExpiredTargetSdkVersion", "ChromeOsAbiSupport", "GradleDependency")
        abortOnError = false
        warningsAsErrors = false
        checkReleaseBuilds = false
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.findByName("debugConfig")
                ?: signingConfigs.getByName("soul")
        }
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("soul")
        }
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("org.bouncycastle:bcprov-jdk18on:1.78.1")
    implementation("org.bouncycastle:bcutil-jdk18on:1.78.1")
    implementation("org.bouncycastle:bcpkix-jdk18on:1.78.1")
    implementation("androidx.work:work-runtime-ktx:2.9.0")
    implementation("com.google.zxing:core:3.5.3")
    implementation("androidx.activity:activity-compose:1.9.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.2")
    implementation(platform("androidx.compose:compose-bom:2024.06.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")

    implementation("org.apache.commons:commons-compress:1.26.2")
    implementation("org.tukaani:xz:1.9")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")

    // Renders the library screen on the JVM so the picture can be looked at without an emulator.
    // Robolectric draws with the real graphics stack; the emulator route needs KVM, and the CI
    // runners here do not have a usable /dev/kvm.
    testImplementation("org.robolectric:robolectric:4.13")
    testImplementation("androidx.test:core-ktx:1.6.1")
    testImplementation(platform("androidx.compose:compose-bom:2024.06.00"))
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}

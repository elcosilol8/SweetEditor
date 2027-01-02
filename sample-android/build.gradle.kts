// Runnable Android sample: thin application shell over :sample, whose
// commonMain SampleApp is shared with the desktop entry point. The
// native core arrives through :sweeteditor-native's AAR jniLibs.
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
}

android {
    namespace = "io.github.rotalexdev.sweeteditor.sample.app"
    compileSdk = 37

    defaultConfig {
        applicationId = "io.github.rotalexdev.sweeteditor.sample.app"
        minSdk = 24
        targetSdk = 37
        versionCode = 1
        versionName = "0.1.0"
    }

    // One APK per ABI: the native core only ships arm64-v8a + x86_64,
    // and a universal APK carries both JNI libraries for nothing.
    // assembleRelease builds both splits; install the arm64 one on a
    // phone, x86_64 on an emulator.
    flavorDimensions += "abi"
    productFlavors {
        create("arm64") {
            dimension = "abi"
            ndk { abiFilters += "arm64-v8a" }
        }
        create("x86_64") {
            dimension = "abi"
            ndk { abiFilters += "x86_64" }
        }
    }

    buildTypes {
        release {
            // Minified + resource-shrunk release is the proof that the
            // library survives R8: JNI entry points and the measurer
            // callbacks are name-based, so the keep rules (consumer
            // rules from :sweeteditor-native/:sweeteditor-compose plus
            // proguard-rules.pro here) are load-bearing, and CI builds
            // this variant and checks mapping + stripped .so.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }
    packaging {
        jniLibs {
            // Strip native libraries in the APK (the default); stated
            // explicitly so nobody re-adds debug symbols by accident.
            // keepDebugSymbols stays empty on purpose.
            useLegacyPackaging = false
        }
    }
    buildFeatures {
        compose = true
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(project(":sample"))
    implementation(libs.androidx.activity.compose)
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
}

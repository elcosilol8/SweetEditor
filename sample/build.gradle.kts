plugins { alias(libs.plugins.kotlin.multiplatform); alias(libs.plugins.android.kmp.library); alias(libs.plugins.compose.multiplatform); alias(libs.plugins.compose.compiler) }
kotlin {
    explicitApi()
    jvm()
    android { namespace = "io.github.rotalexdev.sweeteditor.sample"; compileSdk = 37; minSdk = 24 }
    iosArm64()
    iosSimulatorArm64()
    // Web sample executables: entry point in webMain (ComposeViewport),
    // host page in jsMain/wasmJsMain resources. Build with
    // :sample:jsBrowserDistribution / :sample:wasmJsBrowserDistribution.
    js(IR) { browser(); nodejs(); binaries.executable() }
    wasmJs { browser(); nodejs(); binaries.executable() }
    sourceSets {
        commonMain { dependencies {
            implementation(project(":sweeteditor-compose"))
            implementation(project(":sweeteditor-native"))
            implementation(libs.compose.ui); implementation(libs.compose.foundation); implementation(libs.compose.material3)
        } }
        // Desktop runtime for the runnable sample (`./gradlew :sample:run`).
        // currentOs resolves the Compose Desktop artifact (incl. the Skiko
        // runtime) for the host OS/arch at the plugin's CMP version; the
        // version catalog's compose-desktop entry stays for test use in
        // sweeteditor-compose and is not needed here.
        jvmMain { dependencies { implementation(compose.desktop.currentOs) } }
        commonTest { dependencies { implementation(kotlin("test")) } }
    }
}

// Runnable desktop sample: provides the `run` task (and the packaging
// tasks) for the jvm target. mainClass is the MainKt facade generated
// from src/jvmMain/.../Main.kt. No nativeDistributions block: packaging
// (createDistributable/packageDeb/...) is not configured yet, only
// running from Gradle is supported.
compose.desktop {
    application {
        mainClass = "io.github.rotalexdev.sweeteditor.sample.MainKt"
    }
}

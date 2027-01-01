plugins { alias(libs.plugins.kotlin.multiplatform); alias(libs.plugins.android.kmp.library); alias(libs.plugins.compose.multiplatform); alias(libs.plugins.compose.compiler) }
kotlin {
    jvm()
    android { namespace = "io.github.rotalexdev.sweeteditor.compose"; compileSdk = 36; minSdk = 24 }
    iosArm64()
    iosSimulatorArm64()
    js(IR) { browser(); nodejs() }
    wasmJs { browser(); nodejs() }
    sourceSets {
        commonMain { dependencies { api(project(":sweeteditor-core")); implementation(libs.compose.ui); implementation(libs.compose.foundation) } }
        commonTest { dependencies { implementation(kotlin("test")) } }
    }
}

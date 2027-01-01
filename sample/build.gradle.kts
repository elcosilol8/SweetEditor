plugins { alias(libs.plugins.kotlin.multiplatform); alias(libs.plugins.android.kmp.library); alias(libs.plugins.compose.multiplatform); alias(libs.plugins.compose.compiler) }
kotlin {
    explicitApi()
    jvm()
    android { namespace = "io.github.rotalexdev.sweeteditor.sample"; compileSdk = 37; minSdk = 24 }
    iosArm64()
    iosSimulatorArm64()
    js(IR) { browser(); nodejs() }
    wasmJs { browser(); nodejs() }
    sourceSets {
        commonMain { dependencies {
            implementation(project(":sweeteditor-compose"))
            implementation(project(":sweeteditor-native"))
            implementation(libs.compose.ui); implementation(libs.compose.foundation); implementation(libs.compose.material3)
        } }
        commonTest { dependencies { implementation(kotlin("test")) } }
    }
}

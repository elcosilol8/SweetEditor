plugins { alias(libs.plugins.kotlin.multiplatform); alias(libs.plugins.android.kmp.library) }
kotlin {
    jvm()
    android { namespace = "io.github.rotalexdev.sweeteditor.native"; compileSdk = 36; minSdk = 24 }
    iosArm64()
    iosSimulatorArm64()
    js(IR) { browser(); nodejs() }
    wasmJs { browser(); nodejs() }
    sourceSets {
        commonMain { dependencies { api(project(":sweeteditor-core")) } }
        commonTest { dependencies { implementation(kotlin("test")) } }
    }
}

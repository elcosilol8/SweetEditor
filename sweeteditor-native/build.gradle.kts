plugins { alias(libs.plugins.kotlin.multiplatform); alias(libs.plugins.android.kmp.library) }
kotlin {
    jvm()
    android { namespace = "io.github.rotalexdev.sweeteditor.native"; compileSdk = 36; minSdk = 24 }
    sourceSets {
        commonMain { dependencies { api(project(":sweeteditor-core")) } }
    }
}

plugins { alias(libs.plugins.kotlin.multiplatform); alias(libs.plugins.android.kmp.library) }
kotlin {
    jvm()
    android { namespace = "io.github.rotalexdev.sweeteditor.core"; compileSdk = 36; minSdk = 24 }
    sourceSets {
        commonMain { dependencies { implementation(libs.kotlinx.coroutines.core) } }
        commonTest { dependencies { implementation(kotlin("test")) } }
    }
}

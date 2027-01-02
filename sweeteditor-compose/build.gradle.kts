import java.net.URI

plugins { alias(libs.plugins.dokka); alias(libs.plugins.kotlin.multiplatform); alias(libs.plugins.android.kmp.library); alias(libs.plugins.compose.multiplatform); alias(libs.plugins.compose.compiler) }
kotlin {
    explicitApi()
    jvm()
    androidLibrary {
        namespace = "io.github.rotalexdev.sweeteditor.compose"
        compileSdk = 37
        minSdk = 24
    }
    iosArm64()
    iosSimulatorArm64()
    js(IR) { browser(); nodejs() }
    wasmJs { browser(); nodejs() }
    sourceSets {
        // compose.ui/material3 are api: public signatures expose their types
        // (Modifier, Color, ColorScheme), so consumers need them to compile.
        commonMain { dependencies { api(project(":sweeteditor-core")); api(project(":sweeteditor-native")); api(libs.compose.ui); implementation(libs.compose.foundation); api(libs.compose.material3) } }
        commonTest { dependencies { implementation(kotlin("test")) } }
        // currentOs (not the bare desktop-jvm artifact) so the Skiko
        // runtime for the host OS is present: the capture test renders
        // ImageComposeScene headless and needs libskiko loaded.
        jvmTest { dependencies { implementation(compose.desktop.currentOs) } }
    }
}

apply(plugin = "maven-publish")
group = "io.github.rotalexdev"
version = "0.1.0-SNAPSHOT"
extensions.configure<org.gradle.api.publish.PublishingExtension> {
    publications.withType<org.gradle.api.publish.maven.MavenPublication> {
        pom {
            licenses { license { name.set("Apache-2.0"); url.set("https://www.apache.org/licenses/LICENSE-2.0") } }
            developers { developer { id.set("rotalexdev"); name.set("rotalexdev") } }
            scm { url.set("https://github.com/elcosilol8/SweetEditor") }
        }
    }
}

// Dokka: API reference generated from KDoc in CI (artifact uploaded
// there). Source links point at the CI-account repo until the owner
// moves the project; reportUndocumented keeps missing KDoc visible
// in the CI log without failing the build on day one.
dokka {
    moduleName.set("SweetEditor Compose")
    dokkaSourceSets.configureEach {
        reportUndocumented.set(true)
        sourceLink {
            localDirectory.set(file("src"))
            remoteUrl.set(URI("https://github.com/elcosilol8/SweetEditor/tree/main/sweeteditor-compose/src"))
            remoteLineSuffix.set("#L")
        }
    }
}

// The AGP 9 KMP androidLibrary target exposes no consumer-rules DSL
// (consumerProguardFiles/optimization.keepRules do not resolve), so
// ship consumer-rules.pro as the AAR's proguard.txt directly. CI
// verifies it inside the published AAR; @Keep annotations on the
// JNI/measurer classes are the second line of defense.
tasks.withType<Zip>().matching { it.name.contains("Aar") }.configureEach {
    duplicatesStrategy = DuplicatesStrategy.INCLUDE
    from("consumer-rules.pro") { rename { "proguard.txt" } }
}

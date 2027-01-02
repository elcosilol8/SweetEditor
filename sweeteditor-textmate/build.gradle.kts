import java.net.URI

plugins { alias(libs.plugins.dokka); alias(libs.plugins.kotlin.multiplatform); alias(libs.plugins.android.kmp.library) }
kotlin {
    explicitApi()
    jvm()
    android { namespace = "io.github.rotalexdev.sweeteditor.textmate"; compileSdk = 37; minSdk = 24 }
    iosArm64()
    iosSimulatorArm64()
    js(IR) { browser(); nodejs() }
    wasmJs { browser(); nodejs() }
    sourceSets {
        commonMain { dependencies { api(project(":sweeteditor-core")) } }
        commonTest { dependencies { implementation(kotlin("test")) } }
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

dokka {
    moduleName.set("SweetEditor TextMate")
    dokkaSourceSets.configureEach {
        reportUndocumented.set(true)
        sourceLink {
            localDirectory.set(file("src"))
            remoteUrl.set(URI("https://github.com/elcosilol8/SweetEditor/tree/main/sweeteditor-textmate/src"))
            remoteLineSuffix.set("#L")
        }
    }
}

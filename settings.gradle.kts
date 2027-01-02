pluginManagement {
    // Owner's own JNI Gradle plugin (dev.rotalexdev.sweeteditor.jni), vendored
    // from RotaBlock into build-logic; package name kept as-is.
    includeBuild("build-logic")
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositories { google(); mavenCentral() }
    versionCatalogs {
        // Owner's shared catalog (rootLibs); module versions stay in the
        // local libs catalog (gradle/libs.versions.toml).
        create("rootLibs") {
            from("io.github.alexanderrotela20.catalog:version-catalog:1.2.7")
        }
    }
}
rootProject.name = "SweetEditor"
include(":sweeteditor-core", ":sweeteditor-compose", ":sweeteditor-native", ":sweeteditor-syntax", ":sweeteditor-textmate", ":sample", ":sample-android")

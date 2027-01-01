pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }
dependencyResolutionManagement { repositories { google(); mavenCentral() } }
rootProject.name = "SweetEditor"
include(":sweeteditor-core", ":sweeteditor-compose", ":sweeteditor-native", ":sample")

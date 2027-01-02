plugins { alias(libs.plugins.kotlin.multiplatform); alias(libs.plugins.android.kmp.library); alias(libs.plugins.compose.multiplatform); alias(libs.plugins.compose.compiler); id("dev.rotalexdev.sweeteditor.grammars") }

// Grammar automation: validates the sample's TextMate grammar and
// lexer manifest at build time and generates the typed registry
// compiled into jvmMain. Concrete tasks only, no conventions.
sweetEditorGrammars {
    textMateGrammars.from(fileTree("grammars") { include("**/*.json") })
    lexerDefinitions.from(files("lexers.json"))
    registryPackage.set("io.github.rotalexdev.sweeteditor.sample.generated")
}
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
            implementation(project(":sweeteditor-syntax"))
            implementation(project(":sweeteditor-textmate"))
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

// Served web sample: the browser distribution must carry the compiled
// core module next to the bundle. The view dynamic-imports
// ./sweeteditor_c_abi.js (which locates its .wasm relative to its own
// URL), so both files have to be served from the distribution root.
// Dependency resources are not guaranteed to land there, so copy them
// explicitly; INCLUDE makes the copy a no-op overwrite when the
// distribution already carries them.
tasks
    .matching { it.name == "jsBrowserDistribution" || it.name == "wasmJsBrowserDistribution" }
    .configureEach {
        // doLast + explicit destination: adding a from() CopySpec to
        // these tasks did not land the files in the distribution
        // (verified in CI: dist had bundle + skiko, no core module).
        doLast {
            val target = if (name.startsWith("js")) "js" else "wasmJs"
            copy {
                duplicatesStrategy = DuplicatesStrategy.INCLUDE
                from(rootProject.file("external/SweetEditor/prebuilt/wasm")) {
                    include("sweeteditor_c_abi.js", "sweeteditor_c_abi.wasm")
                }
                into(layout.buildDirectory.dir("dist/$target/productionExecutable"))
            }
        }
    }

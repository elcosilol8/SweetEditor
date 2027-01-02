import java.net.URI

plugins {
    alias(libs.plugins.dokka)
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kmp.library)
    // Owner's JNI plugin (vendored build-logic): the AGP 9 KMP library
    // plugin has no externalNativeBuild, so CMake + AAR jniLibs / jar
    // jni/<classifier> packaging goes through this plugin instead.
    id("dev.rotalexdev.sweeteditor.jni")
}

// Only ABIs with a simdutf prebuilt in the core: arm64-v8a + x86_64.
// abis.set(...) replaces the plugin convention (all four ABIs); the
// arm64V8a()/x86_64() helpers only add to that convention.
sweetEditorJni {
    android {
        cmakeLists.set("src/androidMain/jni/CMakeLists.txt")
        minSdk.set(24)
        abis.set(setOf("arm64-v8a", "x86_64"))
    }
    jvm {
        cmakeLists.set("src/jvmMain/jni/CMakeLists.txt")
    }
}

// JS/Wasm run the compiled MIT core: the Emscripten C ABI module shipped
// in the submodule (prebuilt/wasm/sweeteditor_c_abi.js + .wasm). Copy it
// into the js/wasmJs resources so Node tests load it from
// processedResources and browser bundles serve it next to the JS (the
// module locates its .wasm relative to its own URL). A missing submodule
// only warns here; preload and the web round-trip tests then fail loud,
// because there is no Kotlin fallback engine.
val sweetEditorCoreWasmDir =
    rootProject.layout.projectDirectory.dir("external/SweetEditor/prebuilt/wasm")
val copySweetEditorCoreWebResources by tasks.registering(Copy::class) {
    from(sweetEditorCoreWasmDir) {
        include("sweeteditor_c_abi.js", "sweeteditor_c_abi.wasm")
    }
    into(layout.buildDirectory.dir("generated/sweeteditor-core-web-resources"))
    doFirst {
        val js = sweetEditorCoreWasmDir.file("sweeteditor_c_abi.js").asFile
        val wasm = sweetEditorCoreWasmDir.file("sweeteditor_c_abi.wasm").asFile
        if (!js.isFile || !wasm.isFile) {
            logger.warn(
                "SweetEditor compiled core web artifacts missing under " +
                    "${sweetEditorCoreWasmDir.asFile}; JS/Wasm preload will fail " +
                    "until the external/SweetEditor submodule is checked out.",
            )
        }
    }
}

kotlin {
    explicitApi()
    // Shared webMain/webTest for js + wasmJs: session logic over the
    // Emscripten module is identical, only the JS interop actuals differ.
    applyDefaultHierarchyTemplate {
        common {
            group("web") {
                withJs()
                withWasmJs()
            }
        }
    }
    jvm()
    androidLibrary {
        namespace = "io.github.rotalexdev.sweeteditor.native"
        compileSdk = 37
        minSdk = 24
    }
    // iOS cinterop against the MIT core. The static library is built by CI
    // (macOS job) into <root>/build/native-ios/<target>/libsweeteditor.a
    // before any iOS compile/test; locally, build it the same way first
    // (see docs/NATIVE_LINKING.md). One shared def, per-target -libraryPath.
    iosArm64 {
        compilations.getByName("main") {
            cinterops.create("sweeteditor") {
                defFile(file("src/nativeInterop/cinterop/sweeteditor.def"))
                includeDirs(rootProject.file("external/SweetEditor/include"))
                extraOpts("-libraryPath", rootProject.file("build/native-ios/iosArm64").absolutePath)
            }
        }
        binaries.all { linkerOpts("-lc++") }
    }
    iosSimulatorArm64 {
        compilations.getByName("main") {
            cinterops.create("sweeteditor") {
                defFile(file("src/nativeInterop/cinterop/sweeteditor.def"))
                includeDirs(rootProject.file("external/SweetEditor/include"))
                extraOpts("-libraryPath", rootProject.file("build/native-ios/iosSimulatorArm64").absolutePath)
            }
        }
        binaries.all { linkerOpts("-lc++") }
    }
    js(IR) { browser(); nodejs() }
    wasmJs { browser(); nodejs() }
    sourceSets {
        commonMain { dependencies { api(project(":sweeteditor-core")) } }
        androidMain { dependencies { implementation(libs.androidx.annotation) } }
        commonTest { dependencies { implementation(kotlin("test")) } }
        // Compiled core module as a resource of both web targets.
        jsMain { resources.srcDir(copySweetEditorCoreWebResources) }
        wasmJsMain { resources.srcDir(copySweetEditorCoreWebResources) }
    }
}

// srcDir(task) already wires the dependency; name the process-resources
// tasks explicitly so the copy also runs for test/browser packaging
// paths that resolve resources without the source-set output.
tasks.matching { it.name == "jsProcessResources" || it.name == "wasmJsProcessResources" }
    .configureEach { dependsOn(copySweetEditorCoreWebResources) }

tasks.withType<Test> {
    System.getenv("SWEETEDITOR_LIBDIR")?.let { systemProperty("java.library.path", it) }
    // LargeFilePerfTest phase timings must land in CI logs.
    testLogging { showStandardStreams = true }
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
    moduleName.set("SweetEditor Native")
    dokkaSourceSets.configureEach {
        reportUndocumented.set(true)
        sourceLink {
            localDirectory.set(file("src"))
            remoteUrl.set(URI("https://github.com/elcosilol8/SweetEditor/tree/main/sweeteditor-native/src"))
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

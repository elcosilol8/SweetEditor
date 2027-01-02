# Native core linking — status and gate

Goal (owner decisions 2026-12-31 / 2027-01-01): link the compiled MIT
core (FinalScave/SweetEditor, submodule `external/SweetEditor`) on
every target — JNI on Android/JVM, cinterop on iOS, and an
Emscripten-compiled C ABI module on JS/Wasm. There is no Kotlin engine
and no fallback anywhere: a core that fails to load is an error state,
never a degraded editor. No lumkit code; wrapper Apache-2.0, core MIT
with attribution.

## Packaging (Android + JVM): owner's JNI plugin

The AGP 9 KMP library plugin (`com.android.kotlin.multiplatform.library`,
catalog `agp = "9.5.3"`) has no `externalNativeBuild`. Android/JVM native
packaging therefore uses the owner's own RotaBlock JNI Gradle plugin,
vendored into `build-logic/` (plugin id `dev.rotalexdev.sweeteditor.jni`,
package `dev.rotalexdev.sweeteditor.jni` kept as-is, included from
`settings.gradle.kts`). Its catalog setup is the owner's `rootLibs`
(`io.github.alexanderrotela20.catalog:version-catalog:1.2.7`) plus the
local `libs` catalog (`gradle/libs.versions.toml`).

Layout in `sweeteditor-native`:

- `src/androidMain/jni/CMakeLists.txt` — Android JNI library, built per
  ABI and injected into the AAR `jniLibs/` via the AGP variant API.
  ABIs are `arm64-v8a` + `x86_64` only (the ABIs with a simdutf prebuilt
  in the core), set with `abis.set(...)` in the `sweetEditorJni` block —
  the plugin's `arm64V8a()`/`x86_64()` helpers only add to its
  four-ABI convention and would not restrict it.
- `src/jvmMain/jni/CMakeLists.txt` — desktop JNI library for the host
  platform, packaged into the JVM jar under `jni/<classifier>/`
  (CI builds `jni/linux-x86_64/libsweeteditor_jni.so`; other desktop
  classifiers need a build on/for that platform).
- The JNI shim source still lives in `src/main/cpp/sweeteditor_jni.cpp`
  and both platform CMakeLists reference it directly. There is
  deliberately no `src/commonMain/jni/CMakeLists.txt`: the plugin
  injects every C/C++ file under `src/commonMain/jni` into the platform
  target when that file exists, which would compile the shim twice.
  When the shim moves to `src/commonMain/jni`, update the source path
  in the two platform CMakeLists (or switch to the common injection
  and drop the explicit source) — never both.
- Both CMakeLists add the core submodule as a static library and link
  it into `libsweeteditor_jni.so`, so the shipped library is
  self-contained apart from system libraries.

JVM loader (`sweeteditor-native` jvmMain `NativeLoad.kt`): the jar is
self-contained, desktop consumers do not set `java.library.path`. The
loader maps `os.name`/`os.arch` to a classifier (`linux-x86_64`,
`linux-aarch64`, `macos-x86_64`, `macos-aarch64`, `windows-x86_64`;
anything else has no bundled library), reads
`jni/<classifier>/libsweeteditor_jni.<ext>` from the jar (Windows also
tries `sweeteditor_jni.dll`, CMake's no-`lib`-prefix name), and extracts
it to a per-user cache keyed by the SHA-256 of the library bytes:
`<cache>/sweeteditor-jni/<classifier>/<sha256>/`, where `<cache>` is
`$XDG_CACHE_HOME` or `~/.cache` (Linux), `~/Library/Caches` (macOS) or
`%LOCALAPPDATA%` (Windows), overridable with the
`sweeteditor.native.cacheDir` system property. Extraction is verified
(executable magic + hash, re-hashed on cache reuse, symlinked entries
refused, owner-only permissions where POSIX applies) and atomic (temp
file + move), so concurrent processes never load a partial library and
a corrupted/tampered cache entry is refused in favour of a fresh temp
extraction of the jar bytes. Fallbacks: temp-dir extraction when the
cache is unwritable, then `System.loadLibrary("sweeteditor_jni")`
(`java.library.path`, for CI/dev CMake builds and unsupported
classifiers). If all fail, the load result names every cause and
session creation throws — no Kotlin fallback. On Android,
`System.loadLibrary` resolves the AAR `jniLibs` copy normally.

## Packaging (iOS): cinterop

`sweeteditor-native` wires cinterop for `iosArm64` and
`iosSimulatorArm64` against `src/nativeInterop/cinterop/sweeteditor.def`
(`staticLibraries = libsweeteditor.a`, `linkerOpts = -lc++`). One def is
shared by both targets, so the per-target search path is injected in
`sweeteditor-native/build.gradle.kts` via
`extraOpts("-libraryPath", "<root>/build/native-ios/<target>")` rather
than a `libraryPaths` line in the def. Binaries also get
`linkerOpts("-lc++")`.

The static library must exist before any iOS compile/test (cinterop
embeds it in the klib). CI's macOS job CMake-builds the core for device
(`iphoneos`) and simulator (`iphonesimulator`, arm64, deployment target
15.0) and merges every produced `.a` (core + bundled dependencies such
as simdutf) with `libtool -static` into
`build/native-ios/<target>/libsweeteditor.a`, then compiles all modules
and runs the simulator tests. Locally, run the same CMake builds first.

## Packaging (JS/Wasm): Emscripten C ABI module

JS and Wasm/JS run the same compiled core, built with Emscripten as a
C ABI module. Loading is asynchronous, so hosts go through
`preloadSweetEditorCore` before creating a session; `SweetEditorView`
does this behind a placeholder text and shows an error state if the
module fails to load or the session cannot be created. No target
renders or edits in Kotlin while waiting, or instead of the core.

## Status

Owner approved all-targets native linking (Q1=B) and editable on all
targets (Q2=B) on 2026-12-31. CI verifies the packaged artifacts, not
just compilation: the Ubuntu jobs check with `unzip -l` that the AAR
contains `jni/arm64-v8a/libsweeteditor_jni.so` and
`jni/x86_64/libsweeteditor_jni.so` and that the JVM jar contains
`jni/linux-x86_64/libsweeteditor_jni.so`, and the JVM round-trip test
runs against the packaged library. JS/Wasm load the Emscripten C ABI
module through `preloadSweetEditorCore`; the Kotlin engine and every
fallback path are removed, so all targets edit/render through the
compiled core session only. Soft-keyboard IME runs on every target via
a transparent Compose text field behind the Canvas.

## Remaining for full parity

1. Desktop classifiers beyond linux-x86_64 in CI (the JVM loader
   already extracts `jni/<classifier>/` from the jar; CI only builds
   and packages linux-x86_64 today).
2. iOS simulator round-trip test against the cinterop core.
3. Browser unit tests (Karma) for JS/Wasm against the Emscripten
   module. The served sample is already browser-tested in CI
   (`tools/web-sample-smoke.mjs`, headless Chrome over HTTP for both
   distributions); Karma would add per-module browser test runs.

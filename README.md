# SweetEditor (Compose)

Own Apache-2.0 Compose Multiplatform wrapper over the MIT
[FinalScave/SweetEditor](https://github.com/FinalScave/SweetEditor) C++ core
(git submodule: `external/SweetEditor`).

Status: v1 in development in `elcosilol8/SweetEditor` (CI account).
Transfer to `rotalexdev` and Maven publication happen only when the owner decides.

## Scope v1
Code surface: syntax highlighting, folding, selection, copy, tabs-per-file
state, autocomplete provider architecture, plus editable basics
(insert/delete, caret/drag selection, clipboard, undo/redo, hardware keys).
The compiled MIT core is the only editor on every target: it owns the
document, cursor/selection, undo stack, folding and layout, and the
Compose Canvas paints its render model verbatim. There is no Kotlin
engine and no fallback: `SweetEditorState` is only the snapshot /
decorations / completion / search mirror of the core session.
Syntax/fold inputs are host-configurable decoration providers
(`SweetEditorView(syntaxProvider = ..., foldProvider = ...)`),
defaulting to the built-in `BasicSyntaxProvider`/`BraceFoldProvider`;
null disables an input. Real highlighting lives in
`:sweeteditor-syntax` (incremental lexers for 26 languages — Kotlin, Java, C, C++,
XML, HTML, JSON, CSS, Markdown, JavaScript, TypeScript, Python,
Rust, Go, Shell, YAML, SQL, Swift, Dart, PHP, Ruby, TOML, Lua,
Scala, Groovy and Haskell,
including heredocs, syntax-derived folding (`SyntaxFoldProvider`),
outline symbols (`SyntaxOutlineProvider`) with sticky scroll
and embedded HTML
`<script>`/`<style>` bodies and Markdown fence bodies;
`syntaxHighlighter { ... }` DSL;
docs/SYNTAX.md) and is what the sample uses. An optional
`:sweeteditor-textmate` module highlights from a host-supplied
TextMate grammar JSON instead (own engine, no bundled grammars;
docs/TEXTMATE.md); the sample's `textmate` chip loads an embedded
grammar. The editor theme derives from the surrounding
Material 3 theme by default (`SweetEditorTheme.fromColorScheme(...)`
/ `sweetEditorThemeFromMaterialTheme()`), and an explicit
`SweetEditorTheme` pins a palette instead. Soft-keyboard IME on all
targets via Compose text input. While the core preloads the view shows
a Material 3 loading indicator; if loading or session creation fails
it shows an error state instead of a degraded editor. Full surface:
docs/API.md.

## Targets and limits

All modules (`sweeteditor-core`, `sweeteditor-compose`, `sweeteditor-native`, `sweeteditor-syntax`,
`sweeteditor-textmate`)
declare the full KMP target set: Android, JVM desktop, iOS arm64, iOS
simulator arm64, JS (browser + Node) and Wasm/JS (browser + Node). CI runs
JVM, JS/Node and Wasm/Node tests plus Android compilation on Ubuntu, and iOS
device/simulator compilation plus simulator tests on a macOS runner.

Compiled core on every target (docs/NATIVE_LINKING.md): Android/JVM via
JNI (the owner's RotaBlock JNI Gradle plugin, vendored `build-logic`,
`dev.rotalexdev.sweeteditor.jni`, because the AGP 9 KMP library plugin
has no `externalNativeBuild`): the AAR carries `jniLibs` for
`arm64-v8a` + `x86_64` (the ABIs with a simdutf prebuilt) and the JVM
jar carries the host library under `jni/<classifier>/` (CI:
`jni/linux-x86_64/`), both verified in CI with `unzip -l`. iOS
(`iosArm64` + `iosSimulatorArm64`) links the core static library via
cinterop (`-lc++`); CI builds it for device and simulator before
compiling. JS/Wasm run the same core compiled with Emscripten as a
C ABI module, loaded through `preloadSweetEditorCore` before any
session is created. Limits: desktop classifiers other than
linux-x86_64 are not built in CI yet, and a core that fails to load is
an error state, never a fallback editor. The Android sample also builds a minified release APK in CI (R8 +
resource shrink, stripped native libraries); the native/compose AARs
ship consumer keep rules for the name-based JNI entry points and
measurer callbacks, so minified consumers keep working. Dokka API
docs are generated in CI and uploaded as an artifact. JS is
test-verified on Node for all modules and Wasm on Node for
core/native (compose/Wasm cannot load Skiko in Node); on top of that,
CI builds both web sample distributions, serves them over HTTP, and
loads them in headless Chrome (`tools/web-sample-smoke.mjs`): console
or HTTP errors, a blank/placeholder frame, or typing that does not
edit through the compiled core all fail the job, and the screenshots
upload as the `sweeteditor-web-smoke` artifact. No Maven publication
yet.

## Sample

One shared sample composable (`:sample`) with an entry point per target:
desktop `./gradlew :sample:run`, Android APKs from `:sample-android`
(debug + minified release, per-ABI splits), iOS `MainViewController()`
for a host app to present, and web (JS/Wasm) via
`:sample:jsBrowserDistribution` / `:sample:wasmJsBrowserDistribution`
served over HTTP. CI compile-verifies every entry point, serves and
browser-tests both web distributions, assembles the Android APKs, and
uploads a real offscreen capture of the editor
(`sweeteditor-capture` artifact) rendered by the capture test.

Migrating from the lumkit wrapper: docs/MIGRATION.md.

## License
Wrapper code: Apache-2.0 (see LICENSE). Native core: MIT, attribution in NOTICE.
No code from any other Compose wrapper is used; behavior is implemented from
the MIT core's public C API headers/docs only.

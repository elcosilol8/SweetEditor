# SweetEditor (Compose)

Own Apache-2.0 Compose Multiplatform wrapper over the MIT
[FinalScave/SweetEditor](https://github.com/FinalScave/SweetEditor) C++ core
(git submodule: `external/SweetEditor`).

Status: v1 in development in `elcosilol8/SweetEditor` (CI account).
Transfer to `rotalexdev` and Maven publication happen only when the owner decides.

## Scope v1
Code surface: syntax highlighting, folding, selection, copy, tabs-per-file
state, autocomplete provider architecture (off), plus editable basics
(insert/delete, caret/drag selection, clipboard, undo/redo, hardware keys).
Pure-Kotlin engine fallback; native engine behind the same `EditorEngine`
interface. Soft-keyboard IME on all targets via Compose text input.

## Targets and limits

All modules (`sweeteditor-core`, `sweeteditor-compose`, `sweeteditor-native`)
declare the full KMP target set: Android, JVM desktop, iOS arm64, iOS
simulator arm64, JS (browser + Node) and Wasm/JS (browser + Node). CI runs
JVM, JS/Node and Wasm/Node tests plus Android compilation on Ubuntu, and iOS
device/simulator compilation plus simulator tests on a macOS runner.

Native core: CI builds the JNI library (desktop JVM + Android arm64) and
the iOS simulator static library from the submodule, with a real JVM
document round-trip test. Packaging natives into AAR/jar and iOS cinterop
wiring are the remaining steps (docs/NATIVE_LINKING.md). JS/Wasm use the
declared pure-Kotlin fallback. `sweeteditor-native` attempts `System.loadLibrary` on Android/JVM
and reports unavailable elsewhere; every target currently renders through
the pure-Kotlin engine. Browser tests (Karma) are not run in CI yet: JS is test-verified on Node for
all modules, Wasm on Node for core/native, and compose/Wasm is
compile-verified (main+test) because Skiko cannot load in Node. No Maven publication yet.

## License
Wrapper code: Apache-2.0 (see LICENSE). Native core: MIT, attribution in NOTICE.
No code from any other Compose wrapper is used; behavior is implemented from
the MIT core's public C API headers/docs only.

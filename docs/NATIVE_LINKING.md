# Native core linking — status and gate

Goal (owner decision 2026-12-31): link the MIT native core
(FinalScave/SweetEditor, submodule `external/SweetEditor`) via JNI on
Android/JVM first, cinterop on iOS, declared pure-Kotlin fallback on
JS/Wasm. No lumkit code; wrapper Apache-2.0, core MIT with attribution.

## Done in this iteration

- Editable basics in the pure-Kotlin engine (insert/delete/replace,
  caret/selection, copy/cut/paste, undo/redo, read-only) + Compose
  gestures/keys/clipboard + soft IME on all targets.
- `NativeDocumentBridge` API + JNI declarations (Android/JVM) + own JNI
  shim source (`sweeteditor-native/src/main/cpp/`) written from the
  public C header/docs (`create_document_from_utf8`,
  `get_document_utf8`, `free_document`).
- iOS cinterop def prepared (`src/nativeInterop/cinterop/sweeteditor.def`).

## Status

Owner approved all-targets native linking (Q1=B) and editable on all
targets (Q2=B) on 2026-12-31. CI now builds the JNI library for desktop
JVM (linux) and Android arm64-v8a from the submodule, runs a real JVM
document round-trip against the native core, and builds the core static
library for iOS simulator arm64 on a macOS runner. JS/Wasm keep the
declared pure-Kotlin fallback (behavioral parity, no native code).
Soft-keyboard IME runs on every target via a transparent Compose text
field behind the Canvas.

## Remaining for full parity

1. Package Android .so into the AAR (jniLibs) and desktop natives into jars.
2. iOS: wire cinterop to the built static lib + simulator round-trip test.
3. Editor handle + measurer trampolines + CoreProtocol codecs
   (see docs/CORE_API.md), then native render model behind EditorEngine.
4. Browser (Karma) runtime tests for JS/Wasm.

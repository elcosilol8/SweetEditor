# Native core linking — status and gate

Goal (owner decision 2026-12-31): link the MIT native core
(FinalScave/SweetEditor, submodule `external/SweetEditor`) via JNI on
Android/JVM first, cinterop on iOS, declared pure-Kotlin fallback on
JS/Wasm. No lumkit code; wrapper Apache-2.0, core MIT with attribution.

## Done in this iteration

- Editable basics in the pure-Kotlin engine (insert/delete/replace,
  caret/selection, copy/cut/paste, undo/redo, read-only) + Compose
  gestures/keys/clipboard. Soft-keyboard IME session still pending.
- `NativeDocumentBridge` API + JNI declarations (Android/JVM) + own JNI
  shim source (`sweeteditor-native/src/main/cpp/`) written from the
  public C header/docs (`create_document_from_utf8`,
  `get_document_utf8`, `free_document`).
- iOS cinterop def prepared (`src/nativeInterop/cinterop/sweeteditor.def`).

## Gate

Compiling/linking the upstream core (locally or in GitHub Actions) was
**not** done in this iteration: the cloned upstream content failed an
execution-risk check in the agent environment, which requires explicit
owner approval before building/running it. Until then every target
renders through the pure-Kotlin engine and `SweetEditorNative.load()`
reports unavailable; nothing crashes.

## Next steps after approval

1. CI job: CMake-build `sweeteditor_jni` (JVM linux + Android arm64/x86_64),
   confirm upstream CMake target name and simdutf prebuilt ABIs.
2. JVM/Android tests loading the real library, document round-trip.
3. iOS: build core static lib on macOS runner, wire cinterop, simulator test.
4. Editor handle + measurer trampolines + CoreProtocol codecs
   (see docs/CORE_API.md), then native render model behind EditorEngine.
5. Soft IME: Android InputConnection / iOS UITextInput session.

# Changelog
## Unreleased
- Breaking: the Kotlin engine is removed entirely — no fallback on any
  target. `EditorEngine`, `KotlinEditorEngine`, `RenderModel`,
  `RenderLine`, `SweetEditorState.render()` and its editing methods
  (insert/delete/undo/redo/move/select-all/IME-apply/fold toggles,
  cut/paste, replace-all, line ops, accept-completion),
  `EditorHistory`, `TextEdit`, `EditorUiState.canUndo/canRedo` and
  `SweetEditorNative.engineOrFallback()` are gone. The compiled MIT
  core session owns editing/undo/folding/layout everywhere;
  `SweetEditorState` is snapshot + decorations/completion/search
  helpers only, synced from the session. `BasicSyntaxProvider` /
  `BraceFoldProvider` remain as decoration inputs to the core.
- Editable basics through the core session: insert/delete/replace,
  caret + drag selection, clipboard copy/cut/paste, undo/redo,
  read-only mode, hardware-key editing and IME in Compose. The view
  preloads the core (`preloadSweetEditorCore`) behind a placeholder
  and shows an error state on load/session failure.
- Native core on all targets: JNI shim over the MIT core
  (Android/JVM), iOS cinterop static library, JS/Wasm via the
  Emscripten-compiled C ABI module.
- All KMP targets in CI: Android, JVM, iOS arm64+simulator, JS, Wasm.

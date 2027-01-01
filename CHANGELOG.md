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
- Sample: `SampleApp` now demonstrates a custom completion provider
  (keywords/function/snippet, closed on empty prefix), snapshot search
  with match count, light/dark `SweetEditorTheme` toggle, read-only
  toggle and link clicks, with corrected decoration coordinates.
  Still no entry point: compile-verified composable, not a runnable app.
- Docs: `docs/API.md` rewritten against the real public surface
  (decorations, completion, search, options, theme, both measurer
  seams, native session).
- Decorations and options reach the core session on every target
  (JNI, iOS cinterop, JS/Wasm ccall): `applyDecorations` forwards
  layer spans, diagnostics, inlay hints, ghost text, code lens,
  links and gutter icons (empty families cleared, wholesale
  replace), `applyOptions` applies the live option setters plus
  scrollbar config, and create-time option fields are encoded into
  `create_editor`. The view also sends theme render colors.
- Completion popup wired: the Material 3 `CompletionPopup` is the
  view's default slot with keyboard selection (Up/Down, Enter/Tab,
  Escape); slot signature is now `(items, selectedIndex, onPick)`.
- Search wired: Ctrl/Cmd+F opens the Material 3
  `SweetEditorSearchBar` over the core's own search (highlighting,
  navigation, replace/replace-all through the session), with
  `CoreSearchState` decoding on the session API.
- Known limits, stated plainly: `EditorDecorations.diff` is not
  forwarded (core diff needs removed-line text), and `lineNumbers`,
  `indentGuides`, `bracketMatching` have no core setter. Syntax/fold
  inputs are the built-in providers, not host-configurable on the
  view. No Material 3 theme integration yet.

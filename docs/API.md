# SweetEditor Compose — API

Apache-2.0 wrapper over the MIT FinalScave/SweetEditor core (submodule).
Name/package kept: `io.github.rotalexdev.sweeteditor.*`.
Maven publication is **not** done yet: first the repo moves to the owner's
main account (`rotalexdev`), then publishing is decided.

## Usage

```kotlin
val state = remember { SweetEditorState(EditorDocument(code, "kotlin")) }
state.decorations = EditorDecorations(
    diagnostics = listOf(Diagnostic(0, 4, 5, DiagnosticSeverity.WARNING, "unused")),
)
SweetEditorView(
    state = state,
    modifier = Modifier.fillMaxSize(),
    editable = true,
    completionProvider = WordCompletionProvider(listOf("println", "val", "fun")),
    onLinkClick = { link -> /* open link.target */ },
)
```

State hoisting: `SweetEditorState` is the snapshot/decorations mirror of
the compiled core session the view creates — document/cursor/selection
are synced from the session (`syncFromNative`), read them directly or
via the immutable `state.snapshot()` (`EditorUiState`), and replace
decorations/options wholesale. Editing, undo/redo, folding and layout
belong to the core session; there is no Kotlin editing/rendering API.
Pure snapshot helpers remain: `selectedText()`, `copy(clipboard)`,
`wordRangeAt`, `bracketMatch()`, `search(...)`, `completions(provider)`
and `completionPrefixRange()`. `BasicSyntaxProvider` /
`BraceFoldProvider` are decoration inputs (spans/fold ranges fed to the
core), not renderers. Slots: `completionPopup`.
Defaults: `SweetEditorDefaults.options`, `SweetEditorTheme()`.

The view preloads the compiled core (`preloadSweetEditorCore`) behind a
placeholder text and shows an error state if loading or session
creation fails; it never falls back to a Kotlin editor.

## Targets
Android, JVM desktop, iOS arm64 + simulator, JS, Wasm — editable on all,
compiled core on all: JNI on Android/JVM, cinterop static library on
iOS, and the Emscripten-compiled C ABI module on JS/Wasm
(docs/NATIVE_LINKING.md).

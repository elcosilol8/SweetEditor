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

State hoisting: read `state.snapshot()` (immutable `EditorUiState`) and
drive edits through `SweetEditorState` methods; decorations/options are
immutable values you replace wholesale. Slots: `completionPopup`.
Defaults: `SweetEditorDefaults.options`, `SweetEditorTheme()`.

## Targets
Android, JVM desktop, iOS arm64 + simulator, JS, Wasm — editable on all.
Native core linked in CI for JVM/Android (JNI) and iOS device (static);
JS/Wasm use the pure-Kotlin engine with the same behavioral surface.

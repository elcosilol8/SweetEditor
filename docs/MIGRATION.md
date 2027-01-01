# Migrating from lumkit SweetEditor-Compose

This project is an independent Apache-2.0 wrapper over the same MIT
FinalScave/SweetEditor core. It is not affiliated with lumkit, and no
lumkit code is used; "lumkit" is named here only to help its users migrate
(nominative use). The lumkit Compose wrapper is AGPL-3.0, which is why
Apache-2.0 projects need this alternative.

| Concept | lumkit wrapper | This wrapper |
|---|---|---|
| Artifact | `io.github.lumkit:sweeteditor-compose` | `io.github.rotalexdev:sweeteditor-compose` (not on Maven yet) |
| Editor composable | editor view with own state | `SweetEditorView(state, editable, completionProvider, ...)` |
| State | wrapper-owned | hoisted `SweetEditorState`, immutable `snapshot()` |
| Decorations | imperative setters | immutable `EditorDecorations` value |
| Completion | provider callback | `CompletionProvider` + slot popup |
| Targets | Android/JVM/iOS/JS/Wasm | same set, editable on all |

Migration steps: swap the dependency, replace the composable, move
diagnostics/inlay/ghost data into `EditorDecorations`, adapt the
completion provider to `CompletionContext`/`CompletionItem`.

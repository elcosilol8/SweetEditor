# Migrating from lumkit SweetEditor-Compose

This project is an independent Apache-2.0 wrapper over the same MIT
FinalScave/SweetEditor core. It is not affiliated with lumkit, and no
lumkit code is used; "lumkit" is named here only to help its users
migrate (nominative use). The lumkit Compose wrapper
(`io.github.lumkit:sweeteditor-compose`) is AGPL-3.0, which is why
Apache-2.0 projects need this alternative. Both wrappers drive the
same compiled core, so document behavior (layout, folding, undo,
selection) carries over; what changes is the Kotlin API surface.
The mapping below is by concept: the lumkit column names the concept
as its users know it, without reproducing its exact signatures.

## Concept mapping

| Concept | lumkit wrapper | This wrapper |
|---|---|---|
| Artifact | `io.github.lumkit:sweeteditor-compose` | `io.github.rotalexdev:sweeteditor-compose` (not on Maven yet) |
| Packages | `io.github.lumkit.*` | `io.github.rotalexdev.sweeteditor.core` / `.compose` / `.native` |
| Editor composable | editor composable | `SweetEditorView(state, ...)` with hoisted state |
| State | editor state | `SweetEditorState` owned by the host; `snapshot()` for an immutable view |
| Document | document text | `EditorDocument(text, languageId)` inside the state |
| Editable / read-only | view flag | `editable` parameter and/or `state.readOnly` |
| Theme | wrapper color scheme | `SweetEditorTheme`, or derived from Material 3 when `theme = null` |
| Syntax highlighting | host spans / provider | `SyntaxProvider`; `:sweeteditor-syntax` real lexers (26 languages) or `:sweeteditor-textmate` host-supplied TextMate JSON grammar (docs/TEXTMATE.md) |
| Folding | core folding | `FoldProvider` (`BraceFoldProvider` default; `SyntaxFoldProvider` derives from the lexers) |
| Outline / sticky scroll | — | `OutlineProvider` (`SyntaxOutlineProvider`), `SweetEditorOutline` panel, sticky header in the view |
| Decorations | decoration inputs | one immutable `EditorDecorations` value on the state |
| Diagnostics | decoration entries | `Diagnostic(line, start, end, severity, message, source)` |
| Inlay hints / ghost text | decoration entries | `InlayHint` / `GhostText` in `EditorDecorations` |
| CodeLens / links / gutter icons | decoration entries + clicks | `CodeLens` / `EditorLink` / `GutterIcon` + `onCodeLensClick` / `onLinkClick` / `onGutterIconClick` |
| Completion | provider callback | `CompletionProvider.complete(CompletionContext)` returning `CompletionItem`s (snippets supported) |
| Completion popup | built-in | Material 3 `CompletionPopup` default, replaceable through the `completionPopup` slot |
| Search / replace | core search | Ctrl/Cmd+F find/replace bar in the view; `state.search(query)` over the snapshot |
| Options | wrapper settings | immutable `EditorOptions` on `state.options` (wrap, tab size, gutter, scrollbar, ...) |
| Navigation | view methods | `state.requestGoto(line, column, behavior)` consumed by the view |
| Targets | Android/JVM/iOS/JS/Wasm | same set, editable on all |

## Steps

1. **Swap the dependency.** Remove the lumkit coordinate and add this
   wrapper's modules. There is no Maven publication yet, so today this
   means a composite build or a local publish
   (`./gradlew publishToMavenLocal` in this repo) until the owner
   publishes. Keep the Android consumer keep rules: the AAR ships them
   for the name-based JNI entry points, so minified consumers work
   without extra ProGuard configuration.

2. **Hoist the state.** Create the state in your composable and keep
   it across tab switches (one state per open file):

   ```kotlin
   val state = remember(fileId) {
       SweetEditorState(EditorDocument(code, "kotlin"))
   }
   MaterialTheme { // editor theme derives from this by default
       SweetEditorView(
           state = state,
           modifier = Modifier.fillMaxSize(),
           editable = true,
           completionProvider = myProvider,
           onLinkClick = { link -> open(link.target) },
       )
   }
   ```

   The view preloads the compiled core itself and shows a Material 3
   loading indicator, then an error state if loading fails. There is
   no Kotlin fallback editor to configure.

3. **Move decorations into one value.** Put every decoration family
   into a single immutable assignment; recompose with a new value when
   your analysis results change:

   ```kotlin
   state.decorations = EditorDecorations(
       diagnostics = diagnostics.map {
           Diagnostic(it.line, it.start, it.end, it.severity, it.message, it.source)
       },
       inlayHints = hints.map { InlayHint(it.line, it.col, it.text) },
       ghostText = ghosts.map { GhostText(it.line, it.col, it.text) },
       codeLens = lenses.map { CodeLens(it.line, it.title, it.commandId) },
       links = links.map { EditorLink(it.line, it.start, it.end, it.target) },
   )
   ```

   Coordinates are 0-based line/column, same as the core. Clicks come
   back through the `on*Click` callbacks; a null callback makes that
   decoration display-only.

4. **Adapt the completion provider.** Implement
   `CompletionProvider.complete(context)` and return `CompletionItem`s;
   `context` carries the prefix and trigger character. Snippet items
   use tabstop syntax (`${1:name}`, `$0`) with `snippet = true`.
   `WordCompletionProvider(words)` covers the plain word-list case.

5. **Move options and theme.** Editor settings become one
   `EditorOptions` value on `state.options`. For colors, either let
   the theme derive from your Material 3 `MaterialTheme`
   (`theme = null`, the default) or pin a `SweetEditorTheme` palette.

6. **Replace view-method navigation.** Calls that drove the lumkit
   view directly become state requests, e.g.
   `state.requestGoto(line, column, GotoBehavior.CENTER)`. Cursor,
   selection and document text are read from the state snapshot
   (`state.cursor`, `state.selection`, `state.document.text`,
   `state.selectedText()`), which the view keeps synced from the core
   session.

## Differences to expect

- **No Maven artifact yet.** Until publication, consume via composite
  build or `publishToMavenLocal`.
- **State is yours.** The wrapper does not retain editor state across
  composition disposal; hoist one `SweetEditorState` per document.
- **Decorations are values, not setters.** Every update is a new
  `EditorDecorations`; there is no incremental add/remove API.
- **Failure is loud.** If the compiled core cannot load on a target,
  the view shows an error state instead of a degraded editor.
- **Sample per target.** The `:sample` module has an entry point for
  every target (desktop `main`, Android `MainActivity` in
  `:sample-android`, iOS `MainViewController()`, web `ComposeViewport`)
  and is the reference for host wiring.

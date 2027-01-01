# SweetEditor Compose — API

Apache-2.0 wrapper over the MIT FinalScave/SweetEditor core (submodule
`external/SweetEditor`). Packages: `io.github.rotalexdev.sweeteditor.core`,
`.compose`, `.native`. No Maven publication yet; the repo currently lives
in `elcosilol8/SweetEditor`.

The compiled core is the only editor on every target: it owns the
document, cursor/selection, undo stack, folding and layout. Kotlin holds
a snapshot/decorations mirror (`SweetEditorState`) plus pure helpers.
There is no Kotlin editing/rendering engine and no fallback: while the
core preloads the view shows a placeholder, and a load/session failure
shows an error state.

## Usage

```kotlin
val state = remember { SweetEditorState(EditorDocument(code, "kotlin")) }
state.decorations = EditorDecorations(
    diagnostics = listOf(Diagnostic(0, 4, 5, DiagnosticSeverity.WARNING, "unused")),
    links = listOf(EditorLink(0, 0, 4, "https://example.com")),
)
SweetEditorView(
    state = state,
    modifier = Modifier.fillMaxSize(),
    theme = SweetEditorTheme(),          // plain value; copy() for light/dark
    editable = true,                     // default false
    completionProvider = WordCompletionProvider(listOf("println", "val", "fun")),
    onLinkClick = { link -> /* open link.target */ },
    // completionPopup = { items, onPick -> /* custom slot */ },
)
```

`SweetEditorView(state, modifier, theme, fontSizeSp = 14f, editable,
completionProvider, onLinkClick, completionPopup)` preloads the core
(`preloadSweetEditorCore`) behind a placeholder and creates the session
itself. Interaction: tap places caret, drag selects, double-tap /
long-press selects the word, gutter fold marker toggles the fold,
hardware keys edit (chars, Enter, Backspace, Delete, arrows, Home/End,
Ctrl/Cmd+A/C/X/V/Z/Y) through the platform clipboard, soft-keyboard IME
through a transparent Compose text field. Read-only when `editable` is
false or `state.readOnly` is true. Syntax spans and fold ranges fed to
the core come from the built-in `BasicSyntaxProvider` /
`BraceFoldProvider` (not yet host-configurable on the view).
The default popup slot is the Material 3 `CompletionPopup(items,
selectedIndex, onSelect)`; the slot signature is
`(items, selectedIndex, onPick)` so hosts can render their own with
the same keyboard selection (Up/Down move, Enter/Tab accept, Escape
dismisses). `DefaultCompletionPopup(items, theme, onPick)` remains
as a compatibility wrapper.

## State (`sweeteditor-core`)

`SweetEditorState(document)` is retained by the host across tab switches.
Read-only mirror, synced from the session: `document` (`EditorDocument`),
`cursor` (`Cursor`), `selection` (`Selection?`), `extraCursors`.
Host-set: `scrollLine`, `readOnly`, `options`, `decorations`,
`imeComposition`. `syncFromNative(text, cursorLine, cursorColumn,
selection)` is the view/session seam, not a host editing API.
`snapshot()` returns the immutable `EditorUiState` (document, cursor,
selection, readOnly, decorations; undo availability is not mirrored).

Pure snapshot helpers: `selectedText()`, `copy(clipboard)`,
`caretOffset()`, `selectionOffsets()`, `wordRangeAt(line, col)`,
`bracketMatch()`, `search(...)`, `completions(provider, triggerChar)`,
`completionPrefixRange()`, `addCursorAt(line, col)`,
`clearExtraCursors()`. Columns are 0-based UTF-16 code units everywhere.
`EditorClipboard` / `InMemoryClipboard` abstract the clipboard for
`copy(...)`; cut/paste go through the core session in the view.

## Decorations

`EditorDecorations` is an immutable value replaced wholesale on
`state.decorations`: `spans` (`LayerSpan` + `SpanLayer`
SYNTAX/SEMANTIC/OVERLAY), `diagnostics` (`Diagnostic` +
`DiagnosticSeverity` ERROR/WARNING/INFO/HINT, optional `source`),
`inlayHints` (`InlayHint` + `InlayKind` TYPE/PARAMETER/ICON),
`ghostText` (`GhostText`), `codeLens` (`CodeLens`), `links`
(`EditorLink`), `diff` (`DiffLine` + `DiffKind`), `gutterIcons`
(`GutterIcon`). `EditorDecorations.Empty` is the default.

The view forwards every family to the compiled core on each frame
(`applyDecorations` on the session): layer spans per layer (host
style ids must be registered first; host SYNTAX spans win on the
lines they cover over the built-in syntax provider), diagnostics,
inlay hints, ghost text (phantom texts), code lens, links and gutter
icons (with max-gutter-icons reservation). Empty families are
cleared in the core, so replacing `state.decorations` wholesale
never leaves stale decorations. `links` also drive tap →
`onLinkClick`. Only `diff` is not forwarded: the core diff model
needs removed-line text that `DiffLine` does not carry. Diagnostic
message/source and code-lens command strings stay host-side (the
core decorations carry severity / an integer command id only).

## Completion

`CompletionProvider` is the host seam: `enabled` (default false),
`triggerChars` (default `{'.'}`), `complete(CompletionContext)` returning
`CompletionItem(label, insertText, detail, kind, snippet)` with
`CompletionKind` TEXT/KEYWORD/FUNCTION/CLASS/PROPERTY/SNIPPET.
`WordCompletionProvider(words)` is the simple built-in. The view queries
`state.completions(provider)`, which filters by the word prefix before
the caret and sorts by label; an empty prefix matches everything, so a
provider that wants the popup closed until typing should return
`emptyList()` for an empty prefix without a trigger char (the sample
does). Accepting an item replaces `completionPrefixRange()` in the core
session; snippet items (`snippet = true`) expand `$1..$n`,
`${1:default}` and `$0` via `expandSnippet(...)` and place the caret at
the first tabstop.

## Search

`state.search(query, ignoreCase = false): List<SearchMatch>` returns all
non-overlapping matches as UTF-16 offsets (`SearchMatch(start, end)`)
over the snapshot (pure helper). The view additionally wires the
Material 3 `SweetEditorSearchBar` to the core's own search:
Ctrl/Cmd+F opens it, matches highlight in the render model,
Enter/Shift+Enter and the arrows navigate, replace / replace-all go
through the core session (editable only), Escape closes and clears.
Hosts driving a session directly use `search(...)`,
`findNextSearchMatch()`, `findPreviousSearchMatch()`,
`replaceCurrentSearchMatch(...)`, `replaceAllSearchMatches(...)`,
`clearSearch()` and `searchState(): CoreSearchState?`.

## Options

`EditorOptions` (immutable, copy to change; defaults in
`SweetEditorDefaults.options`, plus `FONT_SIZE_SP` /
`LINE_HEIGHT_MULTIPLIER`): `wrapMode` (`WrapMode`), `tabSize`,
`insertSpaces`, `autoIndent`, `foldArrowMode` (`FoldArrowMode`),
`gutterVisible`, `gutterSticky`, `lineNumbers`, `renderWhitespace`
(`WhitespaceMode`), `renderLineBreaks`, `indentGuides`,
`bracketMatching`, `scrollbarVisible`, `touchSlop`,
`doubleTapTimeoutMs`, `longPressMs`, `maxUndoStackSize`,
`keyChordTimeoutMs`. Set via `state.options`.

The view applies options to the core session (`applyOptions`):
wrap mode, tab size, fold-arrow mode, whitespace rendering, line
breaks, gutter sticky/visible, auto-indent, insert-spaces and
scrollbar visibility are live setters. Create-time fields
(`touchSlop`, `doubleTapTimeoutMs`, `longPressMs`,
`maxUndoStackSize`, `keyChordTimeoutMs`) are encoded into the
`create_editor` payload when the session is created from
`state.options`, so changing them needs a new session. `lineNumbers`,
`indentGuides` and `bracketMatching` have no core setter and remain
host-side declarations (`bracketMatching` is read by
`bracketMatch()`).

## Syntax and fold inputs

`SyntaxProvider` / `FoldProvider` are decoration inputs (spans / fold
ranges encoded for the core), never renderers. Built-ins:
`BasicSyntaxProvider` (keyword/string/number/comment/type spans,
`SyntaxSpan` + `TokenKind`) and `BraceFoldProvider` (`FoldRange` from
brace matching). The view currently always uses these two.

## Theme

`SweetEditorTheme(background, foreground, keyword, string, number,
comment, type, gutter, selection, cursor)` is a plain data class with a
dark default; `color(kind: TokenKind)` maps token kinds to colors.
Hosts build light/dark values and pass the chosen one to the view (the
sample toggles this way). There is no Material 3 theme integration yet.

## Measurers

Two distinct seams, do not confuse them:

- `NativeTextMeasurer` (`sweeteditor-native`) is what the compiled core
  actually measures with: `measureTextWidth(text, fontStyle)`,
  `measureInlayHintWidth(text)`, `measureIconWidth(iconId)`,
  `fontMetrics(): FloatArray`. The view supplies its own implementation
  from Compose text measurement; hosts only implement it when driving a
  session directly.
- `EditorTextMeasurer` + `MonospaceMeasurer` (`sweeteditor-core`) are a
  host/test utility surface. Nothing in the view or session consumes
  them today.

## Native session (`sweeteditor-native`)

For hosts driving the core without the Compose view:
`preloadSweetEditorCore()` (suspend; required before session creation on
JS/Wasm, no-op elsewhere), `createNativeEditorSession(initialText,
measurer): NativeEditorSession?` (throws on load/create failure; no
fallback). `NativeEditorSession` is synchronous and single-thread
confined: `text`, `cursorLine`, `cursorColumn`, `selection`,
`setViewport`, `setReadOnly`, `insertText`, `backspace`,
`deleteForward`, `undo`, `redo`, `selectAll`, `setCursor`,
`setSelection`, `moveCursor(direction, extendSelection)`,
`setBatchLineSpans(payload)`, `registerTextStyle(id, color,
backgroundColor, fontStyle)`, `setFoldRegions(payload)`,
`toggleFold(line)`, decoration batches
(`setDecorationBatch(kind, payload?)`, `setMaxGutterIcons`,
`clearAllDecorations`, plus the typed `applyDecorations(...)`
extension), options (`setEditorOption(kind, value)`,
`setScrollbarConfig(payload)`, `setRenderColors(payload)`, plus
`applyOptions(...)`), core search (above), `renderModel():
CoreRenderModel?`, `close()` (idempotent).
`createNativeEditorSession(initialText, measurer, options)` takes
the create-time `EditorOptions`. Payloads come from the
`encodeBatch*` / `encodeScrollbarConfig` / `encodeEditorRenderColors`
/ `encodeSearchRequest` encoders and frames decode via
`decodeCoreRenderModel` into
`CoreRenderModel` (`CoreVisualLine`, `CoreVisualRun`, `CoreCursor`,
`CoreRangeEffect`, `CoreGuideSegment`, `CoreGutterIcon`,
`CoreFoldMarker`, `CoreScrollbar`, selection handles) in
`sweeteditor-core`. Geometry is final: a renderer only draws it.

## Targets

Android, JVM desktop, iOS arm64 + simulator, JS, Wasm — editable on all,
compiled core on all: JNI on Android/JVM, cinterop static library on
iOS, Emscripten-compiled C ABI module on JS/Wasm
(docs/NATIVE_LINKING.md). The `sample` module's `SampleApp` composable
demonstrates decorations, a custom completion provider, snapshot
search, light/dark theme and read-only toggling; it has no entry point
yet and is compile-verified, not a runnable app.

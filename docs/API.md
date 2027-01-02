# SweetEditor Compose — API

Apache-2.0 wrapper over the MIT FinalScave/SweetEditor core (submodule
`external/SweetEditor`). Packages: `io.github.rotalexdev.sweeteditor.core`,
`.compose`, `.native`. No Maven publication yet; the repo currently lives
in `elcosilol8/SweetEditor`.

The compiled core is the only editor on every target: it owns the
document, cursor/selection, undo stack, folding and layout. Kotlin holds
a snapshot/decorations mirror (`SweetEditorState`) plus pure helpers.
There is no Kotlin editing/rendering engine and no fallback: while the
core preloads the view shows a Material 3 loading indicator, and a
load/session failure shows an error state.

## Usage

```kotlin
val state = remember { SweetEditorState(EditorDocument(code, "kotlin")) }
state.decorations = EditorDecorations(
    diagnostics = listOf(Diagnostic(0, 4, 5, DiagnosticSeverity.WARNING, "unused")),
    links = listOf(EditorLink(0, 0, 4, "https://example.com")),
)
MaterialTheme {                          // editor theme derives from this
    SweetEditorView(
        state = state,
        modifier = Modifier.fillMaxSize(),
        // theme = SweetEditorTheme(),   // optional: pin a palette instead
        editable = true,                 // default false
        completionProvider = WordCompletionProvider(listOf("println", "val", "fun")),
        // syntaxProvider = MySyntaxProvider,  // default BasicSyntaxProvider
        // foldProvider = MyFoldProvider,      // default BraceFoldProvider
        onLinkClick = { link -> /* open link.target */ },
        // completionPopup = { items, selectedIndex, onPick -> /* slot */ },
    )
}
```

`SweetEditorView(state, modifier, theme = null, fontSizeSp = 14f,
editable, completionProvider, syntaxProvider, foldProvider,
onLinkClick, completionPopup)` preloads the core
(`preloadSweetEditorCore`) behind a Material 3 loading indicator and
creates the session itself. Interaction: tap places caret, drag
selects, double-tap / long-press selects the word and raises the
Material 3 selection toolbar (`SweetEditorSelectionToolbar`, actions
from the pure `selectionToolbarActions(hasSelection, editable,
clipboardHasText)` rule: copy/cut/paste/select-all through the core
session), gutter fold marker toggles the fold, hardware keys edit
(chars, Enter, Backspace, Delete, arrows, Home/End,
Ctrl/Cmd+A/C/X/V/Z/Y, PageUp/PageDown by viewport,
Ctrl/Cmd+Left/Right by word, Ctrl/Cmd+Home/End to document edges;
navigation/copy also work read-only) through the platform clipboard,
soft-keyboard IME through a transparent Compose text field. The
caret blinks while editable and focused; the canvas carries a text
pointer icon and an accessibility content description. Snapshot
navigation helpers: `EditorDocument.wordBoundaryBefore/After(cursor)`
and `pageCursor(cursor, pages, pageLines)`.
Read-only when `editable` is false or `state.readOnly` is true. All
host seams are state-hoisted parameters: `theme` (null derives from
Material 3, see Theme), `syntaxProvider` / `foldProvider` (see Syntax
and fold inputs) and the completion popup slot.
The default popup slot is the Material 3 `CompletionPopup(items,
selectedIndex, onSelect)`; the slot signature is
`(items, selectedIndex, onPick)` so hosts can render their own with
the same keyboard selection (Up/Down move, Enter/Tab accept, Escape
dismisses). `DefaultCompletionPopup(items, theme, onPick)` remains
as a compatibility wrapper.
Diagnostics are readable in the view: with the caret on a diagnostic
the Material 3 `SweetEditorDiagnosticCard` shows severity, message,
source and position, with previous/next/close; F8 / Shift+F8 jump
between problems (also read-only), Escape dismisses until the caret
moves. The `diagnosticCard` slot replaces the card; pure helpers
`diagnosticsAt` and `adjacentDiagnostic` expose the same rules.
Hovering a diagnostic with the mouse raises the same card anchored
to the hovered row without moving the caret. Clickable decorations
report through host callbacks: `onLinkClick(EditorLink)`,
`onCodeLensClick(CodeLens)` and `onGutterIconClick(GutterIcon)`,
hit-tested against the core frame (caret untouched, hand pointer
over clickables); a null callback makes that decoration
display-only and clicks fall through to caret placement. Gutter
icons paint the host glyph from `gutterGlyphs` (icon id to glyph
text, also measured for gutter width) centered in their
core-resolved rectangles; unmapped ids paint as marker dots.
Host navigation: `state.requestGoto(line, column, behavior)`
(`GotoBehavior.TOP/CENTER/BOTTOM`) is consumed by the view on the
next frame; far jumps route through the estimated-scroll
workaround (`gotoPositionFast`/`scrollToLineFast` in
sweeteditor-native) instead of the core's exact goto, which lays
out every intervening line (see docs/PERFORMANCE.md). Near jumps
stay exact; on far jumps the caret lands exactly and only the
scroll position is estimated.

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
(`EditorLink`), `diff` (`EditorDiff` of `DiffChange`/`DiffSpan`, computed with `EditorDiff.compute(original, current)`), `gutterIcons`
(`GutterIcon`). `EditorDecorations.Empty` is the default.

The view forwards every family to the compiled core on each frame
(`applyDecorations` on the session): layer spans per layer (host
style ids must be registered first; host SYNTAX spans win on the
lines they cover over the view's syntax provider), diagnostics,
inlay hints, ghost text (phantom texts), code lens, links and gutter
icons (with max-gutter-icons reservation). Empty families are
cleared in the core, so replacing `state.decorations` wholesale
never leaves stale decorations. `links` also drive tap →
`onLinkClick`. `diff` is forwarded wholesale too: changes carry the
removed-line text the core diff model needs, removed-side intra-line
spans go through the core diff-span channel, and added-side spans
merge into the OVERLAY batch. `setDiff(diff)` / `clearDiff()` on the
session drive it directly.
Diagnostic message/source and code-lens command strings stay
host-side (the core decorations carry severity / an integer command
id only).

## Completion

`CompletionProvider` is the host seam: `enabled` (default false),
`triggerChars` (default `{'.'}`), `complete(CompletionContext)` returning
`CompletionItem(label, insertText, detail, kind, snippet, textEdit,
additionalTextEdits, filterText)` with
`CompletionKind` TEXT/KEYWORD/FUNCTION/CLASS/PROPERTY/SNIPPET.
`WordCompletionProvider(words)` is the simple built-in. The view queries
`state.completions(provider)`, which filters by the word prefix before
the caret and sorts by label; an empty prefix matches everything, so a
provider that wants the popup closed until typing should return
`emptyList()` for an empty prefix without a trigger char (the sample
does). Accepting an item replaces `completionPrefixRange()` in the core
session; snippet items (`snippet = true`) expand `$1..$n`,
`${1:default}` and `$0` via `expandSnippet(...)` and place the caret at
the first tabstop. LSP-style items set `textEdit`
(`CompletionTextEdit(range, newText)`), which replaces that range
instead of the prefix, plus `additionalTextEdits` (e.g. an import)
applied in the same undoable core operation; `filterText` is matched
against the typed prefix when it differs from the label.

## Keymap and context menu

`keymap` is a composable input built with the `editorKeymap {}` DSL
over the core keymap protocol:

```kotlin
SweetEditorView(
    state,
    keymap = editorKeymap {
        bind(KeyChord.ctrl('K'), EditorBuiltinCommand.SELECT_ALL)
        bind(KeyChord.ctrl('K'), KeyChord.ctrl('C'), EditorBuiltinCommand.COPY)
        bindCustom(KeyChord.ctrlShift('P'), commandId = 100)
    },
    onKeymapCommand = { commandId -> /* host command */ },
    contextMenuItems = listOf(
        EditorContextMenuItem("Go to top") { state.requestGoto(0, 0) },
    ),
)
```

Bound chords forward to the core before the view's own key handling,
so a host binding wins over a default; two-chord sequences arm on
the first chord. `EditorBuiltinCommand` ordinals are the core wire
ids; `bindCustom` ids above the built-in range execute nothing in
the core and report through `onKeymapCommand`. COPY/CUT/PASTE
bindings execute through the platform clipboard in the view, since
the core has none. `EditorKeymap.Empty` (the default) restores core
defaults. Function/media keys and Period cannot bind (no core key
code; ASCII 46 is Delete).

Right-click (secondary mouse button) raises the Material 3 desktop
context menu: Cut/Copy/Paste/Select all greyed by
selection/editable/clipboard state (`contextMenuActions(...)` is the
pure rule), host `contextMenuItems` below a divider, `contextMenu`
slot to render it differently. Right-clicking outside the selection
moves the caret there first; inside it keeps the selection. Escape
or a tap dismisses it.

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
`gutterVisible`, `gutterSticky`, `lineNumbers`/`relativeLineNumbers` (painter-honored), `renderWhitespace`
(`WhitespaceMode`), `renderLineBreaks`, `indentGuides`,
`bracketMatching`, `scrollbar` (`ScrollbarConfig`: `thicknessPx`,
`minThumbPx`, `thumbHitPaddingPx`, `mode` (`ScrollbarMode`:
ALWAYS/TRANSIENT/NEVER), `thumbDraggable`, `trackTapMode`
(`ScrollbarTrackTapMode`: JUMP/DISABLED), `fadeDelayMs`,
`fadeDurationMs`; defaults are the core's), `touchSlop`,
`doubleTapTimeoutMs`, `longPressMs`, `maxUndoStackSize`,
`keyChordTimeoutMs`, `currentLineMode` (`CurrentLineMode`:
BACKGROUND/BORDER/NONE), `showSplitLine`, `backspaceUnindent`,
`scale`, `lineSpacingAddPx`, `lineSpacingMultiplier`,
`contentStartPaddingPx`, `flingFriction`, `flingMinVelocity`,
`flingMaxVelocity`, `revealSelectionEndOnSelectAll`. Set via
`state.options`. Every core option setter has a field here.

The view applies options to the core session (`applyOptions`):
wrap mode, tab size, fold-arrow mode, whitespace rendering, line
breaks, gutter sticky/visible, auto-indent, insert-spaces,
current-line mode, split line, backspace-unindent, scale, line
spacing, content-start padding and the full scrollbar config are live
setters, on every target. Create-time fields (`touchSlop`,
`doubleTapTimeoutMs`, `longPressMs`, `flingFriction`,
`flingMinVelocity`, `flingMaxVelocity`, `maxUndoStackSize`,
`keyChordTimeoutMs`, `revealSelectionEndOnSelectAll`) are encoded
into the `create_editor` payload when the session is created from
`state.options`, so changing them needs a new session. `lineNumbers`,
`indentGuides` and `bracketMatching` have no core setter and remain
host-side declarations (`bracketMatching` is read by
`bracketMatch()`).

## Syntax and fold inputs

`SyntaxProvider` / `FoldProvider` (both `fun interface`s in
`sweeteditor-core`) are decoration inputs (spans / fold ranges encoded
for the core), never renderers. Built-ins: `BasicSyntaxProvider`
(keyword/string/number/comment/type spans, `SyntaxSpan` + `TokenKind`)
and `BraceFoldProvider` (`FoldRange` from brace matching). Real
highlighting is the `:sweeteditor-syntax` module
(`syntaxHighlighter { ... }.provider()`, incremental lexers for 26
languages including embedded HTML script/style, Markdown fence
bodies and Shell/Ruby/PHP heredocs; docs/SYNTAX.md). Alternatively,
the optional `:sweeteditor-textmate` module highlights from a
host-supplied TextMate grammar JSON (`TextMateGrammar.parse(json)`,
`TextMateHighlighter(grammar).provider()`, incremental with
`lastUpdateLinesLexed`; no bundled grammars, docs/TEXTMATE.md). The same
module's `SyntaxFoldProvider` (`highlighter.foldProvider()`)
derives folds from those lexers — heredocs, tags, indentation,
keyword blocks, brackets outside strings/comments — instead of
raw brace counting. Structure inputs work the same way:
`StructureProvider` (core) supplies indent guides, bracket-branch
guides and the caret bracket pair; the syntax module's
`SyntaxStructureProvider` (`highlighter.structureProvider()`)
derives them from the lexers, and the view feeds them to the core
gated by the `indentGuides` / `bracketMatching` options.
Outline works the same way: `OutlineProvider` (core) supplies the
`DocumentSymbol` tree; the syntax module's `SyntaxOutlineProvider`
(`highlighter.outlineProvider()`) derives it from the lexers with
string/comment masking and fold-derived body ranges. The view
takes `outlineProvider` plus `stickyScroll` (default on) and
`stickyScrollMaxRows`: the declarations enclosing the first
visible line pin to the viewport top and clicking a row jumps to
its declaration (`onOutlineSymbolClick` also fires). Hosts can
render the tree themselves with `SweetEditorOutline` (indented
rows, caret symbol highlighted, click reports the symbol), and
`enclosingSymbols` / `stickySymbols` / `flattenOutline` are pure
helpers over the tree.

The view takes them as state-hoisted parameters:
`syntaxProvider: SyntaxProvider? = BasicSyntaxProvider` and
`foldProvider: FoldProvider? = BraceFoldProvider`. A host with a real
parser passes its own (a lambda works, they are fun interfaces);
passing null disables that input entirely (an empty batch clears
whatever a previous provider fed). Providers are re-queried whenever
the document snapshot changes, so they must be cheap and side-effect
free; swapping the provider instance re-feeds the core on the next
frame. Host `EditorDecorations` SYNTAX spans still win over provider
spans on the lines they cover.

## Theme

`SweetEditorTheme(background, foreground, keyword, string, number,
comment, type, gutter, selection, cursor)` is a plain data class;
`color(kind: TokenKind)` maps token kinds to colors. The no-arg
default is the original dark scheme, unchanged for hosts that
construct it explicitly.

Material 3 integration: `SweetEditorView(theme = null)` — the default
— derives the editor theme from the surrounding `MaterialTheme`, so
the editor follows the app's light/dark and dynamic color with no
wiring (without a `MaterialTheme` ancestor it uses the default light
scheme, Material 3's own default). The derivation is public for hosts
that want the value themselves:
`SweetEditorTheme.fromColorScheme(colorScheme)` (pure,
non-composable) and the composable
`sweetEditorThemeFromMaterialTheme()`. Role mapping: background
`surface`, foreground `onSurface`, keyword/cursor `primary`, string
`tertiary`, number `secondary`, type `onPrimaryContainer`, comment
and gutter `onSurfaceVariant`, selection `primary` at 30% alpha.
Accent roles are designed as foregrounds on `surface`, which is why
they double as syntax colors; it is a starting palette, not a full
syntax theme — `copy(...)` over the derived value for richer colors,
or pass an explicit `SweetEditorTheme` to pin the editor palette
independently of the app. The built-in chrome (completion popup,
search bar, loading/error states) is real Material 3 components
following `MaterialTheme`; only the code canvas paints with the
editor theme.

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
search, light/dark theme and read-only toggling. It runs on desktop
JVM with `./gradlew :sample:run` and on Android through the
`:sample-android` application module
(`./gradlew :sample-android:assembleDebug`); other targets
compile-verify the same composable.

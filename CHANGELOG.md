# Changelog
## Unreleased
- Grammar Gradle plugin (`dev.rotalexdev.sweeteditor.grammars`, in
  build-logic beside the JNI plugin): concrete tasks, no conventions.
  `validateTextMateGrammars` and `validateLexerDefinitions` fail the
  build early on invalid host grammars/manifests (same rejected
  Oniguruma constructs as the runtime), `generateGrammarRegistry`
  emits a typed Kotlin registry plus grammar resources; the sample
  wires its SweetScript grammar and lexer manifest through it.
- Multi-line parameter lists classify parameters on continuation
  lines in both lexer families (depth carried in lexer state;
  nested default-value calls stay variables), including primary
  constructors and records.
- API audit round 2: removed inert `SyntaxHighlighter.theme` (the
  highlighter is color-free; `SyntaxTheme` remains the non-Compose
  ARGB palette), write-only `SweetEditorState.extraCursors` /
  `imeComposition`, and the dead `DefaultCompletionPopup` shim.
  Search is case-sensitive by default on every surface
  (`NativeEditorSession.search` / `encodeSearchRequest` flipped to
  match state and `SearchOptions`). `EditorOptions` validates its
  numeric fields at construction; wire ordinals are pinned by test
  and `api/sweeteditor.api` lists the batch encoders it missed.
- Semantic scope precision: new `TokenKind.PARAMETER` / `VARIABLE` /
  `INVALID` (appended, ordinals stable) with theme colors; TextMate
  mapping distinguishes parameters, variables, properties, function
  variables, invalid and definition punctuation; own lexers classify
  declaration parameters and variables; document highlights are
  scope-aware (sibling scopes and shadowing redeclarations stay
  dark, member accesses never mix with bare references, WRITE only
  on the exact declaration name).
- Dead-API audit: removed unconsumed `EditorTextMeasurer` /
  `MonospaceMeasurer`, `UnavailableNativeBridge` and the misleading
  `SweetEditorDefaults` font constants; changing a create-time
  `EditorOptions` field now recreates the view session instead of
  being silently ignored.
- Architecture gaps: `lineNumbers` is honored by the painter (was a
  dead host-side declaration) plus `relativeLineNumbers`;
  document highlights end to end (`DocumentHighlight` decorations
  forwarded to the core channel, `DocumentHighlightProvider` seam,
  syntax-module occurrences masked against strings/comments with
  WRITE on the declaration line); far-goto drift correction nudges
  scroll by the caret row's real delta after the estimated jump.
- Desktop context menu: right-click raises a Material 3 menu
  (Cut/Copy/Paste/Select all greyed by selection/editable/clipboard
  state, stable shape) plus host `contextMenuItems` below a divider,
  with a `contextMenu` slot; right-clicking outside the selection
  moves the caret there first, inside it keeps the selection.
- Completion `textEdit` semantics: `CompletionItem.textEdit`
  (LSP-style range replacement, snippet-expanded when `snippet`),
  `additionalTextEdits` applied in the same undoable core operation
  (imports), and `filterText` prefix matching.
- Composable keymap input: `keymap` parameter with the
  `editorKeymap {}` DSL (`KeyChord.ctrl('K')`, two-chord sequences,
  `EditorBuiltinCommand`, host command ids via `bindCustom` reported
  through `onKeymapCommand`) over the core keymap protocol; bound
  chords win over view defaults, COPY/CUT/PASTE execute through the
  platform clipboard. Sample wires all three.
- TextMate registry: `TextMateGrammarRegistry` resolves external
  includes (`source.other`, `source.other#name`) between
  host-supplied grammars, including mutually-including pairs;
  grammars register lazily by `scopeName`, `detect(fileName,
  firstLine)` matches `fileTypes` then `firstLineMatch`, and
  `foldingStartMarker`/`foldingStopMarker` drive
  `grammar.foldProvider()`. Incremental edit path splices cached
  spans instead of copying/flattening the document (50k-line file,
  one-line edit: 396 ms -> 31 ms measured locally).
- Folding affordance: gutter chevron emphasized on hover/caret
  line with hand cursor, Ctrl/Cmd+Shift+-/+ collapses/expands the
  block at the caret, folded-region count in the editor's
  accessibility description.
- Optional TextMate module `:sweeteditor-textmate`: own pure-Kotlin
  engine (no external TextMate/tree-sitter dependency, no bundled
  grammars — the host supplies grammar JSON and its license) loading
  TextMate JSON grammars (`patterns`/`repository`/`include`
  `#name`/`$self`/`$base`, `match`, `begin`/`end`, `begin`/`while`,
  captures incl. sub-patterns, `name`/`contentName`,
  `applyEndPatternLast`, end-pattern backreferences) into
  `SyntaxSpan`s on all targets, incremental per line with rule-stack
  resync and `lastUpdateLinesLexed`. Oniguruma patterns are
  translated to Kotlin `Regex` once at parse (POSIX classes, `\h`,
  `(?i)`/scoped flags/`(?x)`, lookaround, named groups, `\A`/`\z`/
  leading `\G`); unsupported constructs (atomic groups, possessive
  quantifiers, `\p{...}`, conditionals, subroutines, `\K`, external
  grammar includes, ...) fail loudly at parse with the pattern named.
  Earliest-match selection uses literal-prefix/first-character
  prefilters so most patterns never run their regex at a position.
  Scope-to-`TokenKind` mapping with host overrides. Sample gained a
  `textmate` chip loading an embedded own grammar from JSON. Tests:
  `TextMateGrammarTest`, `TextMateRegexTest`, `TextMatePerfTest`
  (50k lines + one-line edit). See docs/TEXTMATE.md.
- Outline and sticky scroll: new core `DocumentSymbol` /
  `SymbolKind` / `OutlineProvider` with pure `enclosingSymbols`
  (breadcrumb chain), `stickySymbols` and `flattenOutline`
  helpers; syntax-module `SyntaxOutlineProvider`
  (`highlighter.outlineProvider()`) deriving the symbol tree from
  the lexers — string/comment/preprocessor masking, fold-derived
  body ranges, types/functions/methods/properties per language
  family, Markdown headings, JSON/YAML keys, TOML sections,
  markup tags, CSS selectors, SQL objects; locals are not symbols
  and unknown language yields none. The view takes
  `outlineProvider` / `stickyScroll` / `stickyScrollMaxRows` /
  `onOutlineSymbolClick`: enclosing declarations pin to the
  viewport top, click jumps to the declaration. New
  `SweetEditorOutline` panel and `SweetEditorStickyScroll`
  composables; sample wires both (Outline toggle). Tests:
  `OutlineTest` (core + compose), `SyntaxOutlineTest`.
- Structure from syntax: new core `StructureProvider` /
  `BracketPair` and syntax-module `SyntaxStructureProvider`
  (`highlighter.structureProvider()`) deriving indent guides per
  level (blank-line bridging, tab stops), switch bracket-branch
  guides and caret bracket matching from the lexers — brackets in
  strings/comments/heredocs never match, markup angle brackets
  never match, unknown language gets indent guides only. The view
  takes `structureProvider` and feeds guides/matched pair to the
  core gated by the `indentGuides` / `bracketMatching` options
  (previously host-side declarations with no effect); null or
  option-off clears what a previous provider fed. Sample wires it.
  Tests: `SyntaxGuidesTest`.
- Four more syntax languages (26 total): Lua (`--` comments,
  `--[[ ]]`/`--[==[ ]==]` long comments and `[[ ]]` long strings
  with `=` levels as cross-line state, `function`/`if`/`for`/
  `repeat` keyword folding), Scala (nested block comments,
  `s`/`f`/`raw` interpolators — plain strings do not interpolate —
  symbol literals, backtick identifiers), Groovy (GString
  `$name`/`$person.name`/`${}` in double and triple-double quotes
  only, slashy and dollar-slashy strings by previous-token
  context, `1.5G`/`10I` suffixes, `build.gradle` detection) and
  Haskell (`--` comments with `-->` kept an operator, nested
  `{- -}` comments, `{-# #-}` pragmas, char literals vs prime
  identifiers, backtick infix, indentation + bracket folding).
  Sample selector gained Lua/Scala/Groovy/Haskell documents.
  Tests: `LuaScalaGroovyHaskellTest`. See docs/SYNTAX.md.
- Heredocs, syntax folding, five more languages: Shell/Ruby/PHP
  heredocs are cross-line lexer state (quoted delimiters without
  expansion, `<<-` tab-strip, Ruby `<<~` squiggly, PHP nowdoc and
  indented closing, multiple queued bodies; herestrings/shifts/
  appends are not openers) with incremental resync inside bodies.
  New `SyntaxFoldProvider` (`highlighter.foldProvider()`) derives
  folds from the lexers: brackets in strings/comments never fold,
  heredocs/block comments/raw strings/fences fold as units, markup
  by tag nesting, Python/YAML by indentation, Markdown by heading,
  Shell/Ruby keyword blocks. New lexers: Swift (nested comments,
  `\(...)` interpolation), Dart (templates in both quotes, triple
  strings), PHP (`<?php`, `$vars`, heredoc/nowdoc), Ruby (symbols,
  `@ivars`, `#{}` , `=begin`/`=end`, heredocs) and TOML (tables,
  keys, dates, multi-line strings) — 22 languages total. Sample
  selector gained Shell/PHP/Ruby/TOML/Swift/Dart documents and
  folds through the syntax provider. Tests: `HeredocFoldTest`.
- Syntax embedded languages + more languages: HTML `<script>` bodies
  now lex as JavaScript (TypeScript/JSON by `type=`), `<style>` as
  CSS, and Markdown fences with a known info string lex their body
  as that language (long fences nest shorter ones), all with the
  embedded lexer's own cross-line state and incremental resync;
  unknown embedded types stay plain/string, never guessed. New
  lexers: JavaScript, TypeScript, Python, Rust, Go, Shell, YAML and
  SQL (template literals, f-strings, raw strings, lifetimes/macros,
  shell variables, YAML block scalars, case-insensitive SQL), with
  golden tests per language and embedded tests
  (`EmbeddedSyntaxTest`). Sample selector gained HTML (embedded
  script/style), JavaScript, Python, Rust and YAML documents and
  scrolls horizontally. See docs/SYNTAX.md.
- Real syntax highlighting module `:sweeteditor-syntax`: incremental
  line lexers (pure Kotlin, all targets) for Kotlin, Java, C, C++,
  XML, HTML, JSON, CSS and Markdown; `syntaxHighlighter { ... }` DSL,
  `SyntaxTheme.Dark`/`Light` presets + theme DSL, spans fed to the
  compiled core through the view. `TokenKind` gained FUNCTION,
  PROPERTY, ANNOTATION, OPERATOR, PUNCTUATION, TAG, ATTRIBUTE,
  CONSTANT and PREPROCESSOR (appended; existing ordinals/style ids
  unchanged); `SweetEditorTheme` colors every kind and
  `fromColorScheme` maps Material 3 roles. Golden tests per language,
  incremental-correctness tests (one-line edit in 10k lines re-lexes
  <=3 lines, output equals from-scratch) and a 100k-line perf
  tripwire. Sample uses the module with a language selector
  (Kotlin/XML/JSON/Markdown/CSS/C++). Library research and declared
  limits: docs/SYNTAX.md.
- Large-file perf, more phases: `LargeFilePerfTest` now also gates
  near goto exact vs fast at short distance (20 hops of 25 lines each;
  fast must stay on the exact path), whole-file decorations (100k
  semantic spans in one batch + 1k diagnostics, apply/render/clear)
  and long lines under soft wrap (5,000 × ~1,200 chars, `WORD_BREAK`,
  frames + pixel scroll). Generous anti-flaky budgets (15 s near goto,
  30 s for the two shapes without a measured baseline yet),
  correctness asserted inside every phase; see docs/PERFORMANCE.md.
- JVM loader: the desktop jar is self-contained. The bundled
  `jni/<classifier>/libsweeteditor_jni.<ext>` is extracted to a
  per-user cache keyed by its SHA-256 (verified on reuse, atomic,
  owner-only, symlinks refused) and `System.load`-ed, so consumers no
  longer need `java.library.path`; that remains the fallback for
  CI/dev builds and unsupported os/arch, and total failure throws with
  every cause named (no Kotlin fallback). Cache root overridable via
  `sweeteditor.native.cacheDir`; see docs/NATIVE_LINKING.md.
- Served web sample proof: CI builds the JS and Wasm browser
  distributions (both now explicitly carry `sweeteditor_c_abi.js` +
  `.wasm` at the distribution root), serves each over HTTP, and loads
  it in headless Chrome via `tools/web-sample-smoke.mjs` — console or
  HTTP errors, a blank/placeholder frame, or typing that does not edit
  through the compiled core session fail the job; screenshots upload
  as the `sweeteditor-web-smoke` artifact. Previously the web entry
  points were only compile-verified — which hid a real bug the smoke
  caught on its first run: the JS/Wasm loaders' literal
  `require('fs')` / `import('node:fs')` made webpack fail the browser
  bundle ("Can't resolve 'fs'"). The Node filesystem probe now loads
  `node:fs` through the Function-constructor dynamic import, so
  browser bundles build and Node probing is unchanged.
- Capture test + sample on every target + migration guide: the
  screenshot test now renders the real `SweetEditorView` offscreen
  (`ImageComposeScene`, structural pixel assertions, PNG uploaded as
  the `sweeteditor-capture` CI artifact) instead of painting the
  document snapshot with AWT. The sample gained iOS
  (`MainViewController()`) and web (`ComposeViewport` in webMain,
  JS/Wasm browser executables with host pages) entry points, so every
  target has one; CI compile-verifies them all. docs/MIGRATION.md is
  now a full lumkit migration guide (concept mapping, steps,
  differences), naming lumkit nominatively only.
- Far goto host workaround: `gotoPositionFast` / `scrollToLineFast`
  (native) route far jumps through estimated pixel scroll +
  `setCursor` instead of the core's exact goto, which lays out
  every intervening line (~20 s per 11k unvisited lines measured);
  near jumps stay exact. Hosts navigate through
  `SweetEditorState.requestGoto(line, column, behavior)`, consumed
  by the view on the next frame. `GotoBehavior` (TOP/CENTER/BOTTOM)
  types the scroll-to-line behavior. The large-file perf test now
  gates 10 estimated far gotos on 100k lines.
- Gutter glyph mapping: `SweetEditorView(gutterGlyphs = mapOf(id to
  glyph))` paints the host glyph centered in the core-resolved icon
  rectangle and measures it for gutter width; unmapped ids keep
  the marker dot.
- Hover + clickable decorations: hovering a diagnostic with the
  mouse raises the diagnostic card anchored to the hovered row
  without moving the caret; clicking a CodeLens label or gutter
  icon reports through new `onCodeLensClick` / `onGutterIconClick`
  callbacks (hit-tested against the core frame, hand pointer over
  clickables, gutter icons now painted as marker dots).
- Perf investigation: far goto-line cost traced in the core
  (`scrollToLine` lays out every line from 0 to the target);
  root cause, proposed core fix and host guidance in
  docs/PERFORMANCE.md. No core code changed.
- Diagnostic card: caret on a diagnostic shows a Material 3 card
  (severity, message, source, position) with previous/next/close;
  F8 / Shift+F8 navigate problems, Escape dismisses. Slot
  `diagnosticCard` plus pure `diagnosticsAt`/`adjacentDiagnostic`.
- KDoc: every public type/member/function in core and native now
  carries KDoc (29 undocumented real API entries closed; constructor
  properties stay covered by their class KDoc).
- Perf finding: scroll jumps on a 100k-line document measure
  ~1.2 s per 1k-line jump and ~20 s per 11k-line jump inside the core;
  documented in docs/PERFORMANCE.md with a tripwire test.
- Large-file perf: deterministic 100k-line native test (open, render,
  scroll, search, edit) with generous anti-flaky budgets, run in the
  native CI job; see docs/PERFORMANCE.md.
- APK size: the core is built static-only and linked into the JNI
  library, so no separate `libsweeteditor.so` (24+ MB per ABI with
  debug info) ships in the AAR/APK/jar; `:sample-android` builds
  per-ABI splits (arm64 / x86_64 flavors) instead of one universal
  APK, and CI gates each release split under 12 MB with only its own
  ABI inside. The universal release APK was 53 MB.
- Selection toolbar floats anchored to the selection geometry from
  the core frame (above it, below near the top edge, clamped to the
  viewport) instead of fixed at the top center.
- Dokka Gradle plugin V2 (`V2Enabled`, `dokkaGeneratePublicationHtml`); setup-java v5.
- Release proof: `:sample-android` release builds with R8 minify +
  resource shrink; `:sweeteditor-native` and `:sweeteditor-compose`
  ship consumer keep rules for the name-based JNI entry points and
  measurer callbacks, and CI assembles the release APK and verifies
  mapping keeps, stripped `.so` (no `.symtab`), JNI symbols present
  and a smaller APK than debug.
- Dokka: modules configure name/source links/report-undocumented;
  CI verifies the generated HTML and uploads it as an artifact.
- View parity: long-press/word-select raises a Material 3 selection
  toolbar (copy/cut/paste/select-all, pure enablement rule),
  PageUp/PageDown move by a viewport, Ctrl/Cmd+Left/Right jump by
  word, Ctrl/Cmd+Home/End go to document edges, navigation/copy keys
  work read-only, the caret blinks while editable+focused, text
  pointer icon and accessibility content description on the canvas.
- Scrollbar: `EditorOptions.scrollbar` is a typed `ScrollbarConfig`
  (thickness, min thumb, hit padding, ALWAYS/TRANSIENT/NEVER mode,
  draggable thumb, track-tap mode, fade timings) forwarded whole to
  the core; both scrollbar axes paint from the render model.
  Breaking: replaces the `scrollbarVisible` boolean.
- Tests: native session tests now exercise the previously untested
  bound surface (gestures, keymap, text edits, linked editing, IME
  text updates, guides, document highlights, single-line
  decorations, cursor moves, selection, document bridge) against the
  compiled core with observable-effect assertions.
- Sample: `:sample-android` application module runs the shared
  `SampleApp` on Android; CI assembles the debug APK and uploads it
  as an artifact.
- Options: every core option setter now has a host field on
  `EditorOptions` — `currentLineMode` (new `CurrentLineMode`),
  `showSplitLine`, `backspaceUnindent`, `scale`, `lineSpacingAddPx`,
  `lineSpacingMultiplier` and `contentStartPaddingPx` are live setters
  forwarded by `applyOptions` on all targets; `flingFriction`,
  `flingMinVelocity`, `flingMaxVelocity` and
  `revealSelectionEndOnSelectAll` join the create-time payload
  (previously hardcoded to the core defaults, which remain the field
  defaults).
- Core coverage: 153 of the 155 non-Windows C API functions of the MIT
  core are now bound in the native session on every target (was 68);
  only `create_document_from_file` and `get_document_line_utf16` are
  not. New dispatch primitives + typed extensions cover scroll,
  gestures, animation ticks, IME sessions (command + text-update),
  key events/keymap, text edits, line operations, linked editing,
  guides, document highlights, single-line decorations, bracket /
  auto-closing pairs and layout/scroll/IME queries. CoreProtocol
  codecs for gesture/action-result/scroll+layout metrics/IME/keymap/
  text-edits/linked/guides added in sweeteditor-core with golden tests.
- View: mouse-wheel and read-only drag scroll through core gestures
  (fling/scrollbar/edge-scroll in the core), selection-handle dragging,
  drag magnifier, edge autoscroll, animation tick loop, and a COMMAND
  IME session mirroring composition state (text still enters once via
  the field diff). Behavior reimplemented from generic editor
  conventions over the MIT core; no AGPL wrapper code used.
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
  preloads the core (`preloadSweetEditorCore`) behind a Material 3
  loading indicator and shows an error state on load/session failure.
- Native core on all targets: JNI shim over the MIT core
  (Android/JVM), iOS cinterop static library, JS/Wasm via the
  Emscripten-compiled C ABI module.
- All KMP targets in CI: Android, JVM, iOS arm64+simulator, JS, Wasm.
- Sample: `SampleApp` now demonstrates a custom completion provider
  (keywords/function/snippet, closed on empty prefix), snapshot search
  with match count, light/dark `SweetEditorTheme` toggle, read-only
  toggle and link clicks, with corrected decoration coordinates.
  Still no entry point: compile-verified composable, not a runnable
  app. (Runnable sample entry point: in progress in a separate lane,
  not landed yet.)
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
- Host-configurable syntax/fold inputs: `SweetEditorView` takes
  state-hoisted `syntaxProvider: SyntaxProvider?` /
  `foldProvider: FoldProvider?` parameters (the existing core fun
  interfaces), defaulting to `BasicSyntaxProvider` /
  `BraceFoldProvider`; null disables that input. Host SYNTAX
  decoration spans still win on the lines they cover.
- Material 3 theme integration: `SweetEditorView(theme = null)` (the
  new default) derives the editor theme from the surrounding
  `MaterialTheme`; `SweetEditorTheme.fromColorScheme(colorScheme)`
  and `sweetEditorThemeFromMaterialTheme()` expose the derivation.
  Passing an explicit `SweetEditorTheme` pins a palette as before,
  and `SweetEditorTheme()` keeps its original dark defaults.
  Loading/error states are real Material 3 components
  (`CircularProgressIndicator`/`Text`), like the completion popup
  and search bar already were. `compose.ui`/`compose.material3` are
  now `api` dependencies of `sweeteditor-compose` because public
  signatures expose their types (`Modifier`, `Color`, `ColorScheme`).
- Diff model: `EditorDiff`/`DiffChange`/`DiffSpan` replace `DiffLine`;
  `EditorDiff.compute(original, current)` is a deterministic bounded
  Myers diff in pure Kotlin, and `applyDecorations` forwards changes
  (with removed-line text) plus removed-side spans to the core on
  every target. `setDiff`/`clearDiff` drive it directly.
- Sample runs on desktop JVM (verified in CI): `./gradlew :sample:run` opens
  `SampleApp` in a Compose Desktop window; CI verifies the entry
  point class and the `run` task. No Android launcher module yet.
- Known limits, stated plainly: `lineNumbers`, `indentGuides`,
  `bracketMatching` have no core setter; no scroll/gesture forwarding
  in the view yet.

<!-- CI retrigger: iOS job cancelled while queued on 6866290d -->

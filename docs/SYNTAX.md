# Syntax highlighting (`:sweeteditor-syntax`)

Real highlighting as its own module, not host example spans. The view
feeds the spans to the compiled core (style id = `TokenKind.ordinal + 1`),
so colors render through the core render model on every target.

## Why an own lexer (library research)

Requirements: spans (line/column/kind) on every KMP target including
JS/Wasm/iOS, incremental re-lexing after edits, no Compose coupling in
the highlighting module, license compatible with Apache-2.0.

- Known KMP highlighters (e.g. Highlight, KodeView-style libraries) are
  oriented to Compose `AnnotatedString` output, not incremental spans
  for an external render core, and do not cover all targets here.
- Tree-sitter would mean a native grammar per language per target
  (JNI/cinterop/Emscripten matrix), the opposite of lightweight.
- Note honestly: the web search used for this research failed with a
  tool error on 2027-01-02, so no candidate license could be verified
  that day; an unverified-license dependency is a blocker by project
  rule, and none of the known candidates fit the requirements anyway.

Decision: own incremental line lexers, pure Kotlin common code, zero
dependencies beyond `:sweeteditor-core`.

## Languages

Kotlin, Java, C, C++, XML, HTML, JSON, CSS, Markdown
(`SyntaxLanguage`, with `fromId` aliases and `detect(fileName)`).

Coverage per family: keywords, types, functions (call/declaration),
properties, annotations, operators, punctuation, constants
(true/false/null family, ALL_CAPS), numbers (hex/binary/suffixes),
strings with escapes, Kotlin `${}`/`$name` templates, raw strings
(Kotlin `"""`, Java text blocks, C++ `R"delim()"`), line/block comments
(nested in Kotlin), C/C++ preprocessor lines, XML/HTML tags/attributes/
entities/comments/CDATA, JSON keys vs values, CSS selectors/properties/
values/at-rules/hex colors, Markdown headings/emphasis/code/links/
lists/quotes/fences.

Declared limits: HTML `<script>`/`<style>` bodies and Markdown fence
bodies are not embedded-language lexed (fence body is string-colored);
CSS property-vs-selector uses line-local context (formatted sheets);
classification is lexical, not semantic (no symbol resolution).

## API (DSL)

```kotlin
val provider = syntaxHighlighter {
    language(SyntaxLanguage.KOTLIN)   // default when document has no languageId
    theme(SyntaxTheme.Dark)          // or Light, or syntaxTheme(base) { color(...) }
}.provider()

SweetEditorView(state = state, syntaxProvider = provider, theme = theme)
```

Language resolution per document: `EditorDocument.languageId`, else the
DSL default, else plain text (unknown language is never guessed).
`SyntaxHighlighter.highlight(doc)` / `highlight(text, language)` give
one-shot spans; `IncrementalHighlighter` exposes
`lastUpdateLinesLexed` so hosts can prove incrementality.

## Incremental model

Per-line start-state + span cache. An edit re-lexes from the first
changed line and stops when a line's start state matches the cached
state for the corresponding old line; the rest is reused (shifted on
insert/delete). A one-line edit in a 100k-line Kotlin file re-lexes
≤3 lines (asserted in `IncrementalTest`/`SyntaxPerfTest`); incremental
output is asserted equal to a from-scratch highlight.

## Themes

`SyntaxTheme.Dark` (on `#0A1128`) and `SyntaxTheme.Light` presets with
ARGB colors per `TokenKind`, plus a `syntaxTheme(base) { ... }` DSL.
In Compose, `SweetEditorTheme` carries matching fields for every kind
and `SweetEditorTheme.fromColorScheme(...)` maps Material 3 roles, so
the editor follows the app's light/dark/dynamic color.

## Tests

Golden spans per language (`SyntaxGoldenTest`), incremental
correctness (`IncrementalTest`), 100k-line perf tripwire
(`SyntaxPerfTest`, JVM). CI runs the module on JVM, JS/Node,
Wasm/Node, Android compile, iOS compile + simulator tests, and Dokka.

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

Kotlin, Java, C, C++, XML, HTML, JSON, CSS, Markdown, JavaScript,
TypeScript, Python, Rust, Go, Shell, YAML, SQL, Swift, Dart, PHP,
Ruby and TOML (`SyntaxLanguage`, with `fromId` aliases and
`detect(fileName)`, including `Gemfile`/`Cargo.toml`-style names).

Coverage per family: keywords, types, functions (call/declaration),
properties, annotations/decorators, operators, punctuation, constants
(true/false/null family, ALL_CAPS), numbers (hex/binary/octal/
underscores/suffixes), strings with escapes, Kotlin `${}`/`$name`
templates, JS/TS template literals with `${}` interpolation, Python
f-strings and triple-quoted strings, raw strings (Kotlin triple-quote,
Java text blocks, C++ `R"delim()"`, Rust `r#"..."#`, Go backticks),
line/block comments (nested in Kotlin and Rust), C/C++ preprocessor
lines, XML/HTML tags/attributes/entities/comments/CDATA, JSON keys
vs values, CSS selectors/properties/values/at-rules/hex colors,
Markdown headings/emphasis/code/links/lists/quotes/fences, JS regex
literals (previous-token context), Rust lifetimes/macros, shell
variables (`$name`, `${name}`, `$(...)`), YAML keys/anchors/tags/
block scalars, SQL keywords case-insensitively, Swift `\(...)`
interpolation and nested block comments, Dart `$name`/`${}`
templates in both quote kinds and triple-quoted strings, PHP
`<?php` tags and `$variables`, Ruby symbols/`@ivars`/`#{}` and
`=begin`/`=end` blocks, and TOML tables/keys/dates/multi-line
strings.

Heredocs are cross-line state in Shell (`<<EOF`, `<<-'EOF'` with
tab-stripped terminator, multiple queued bodies on one line,
expansion split out of unquoted bodies; `<<<` herestrings and
`((a << b))` shifts are not openers), Ruby (`<<~SQL` squiggly,
`<<-EOS`; spaced `arr << item` stays append) and PHP (`<<<EOT`,
nowdoc `<<<'EOT'` without expansion, indented closing marker).
Editing inside a body resynchronizes incrementally like any other
region.

Embedded languages: HTML `<script>` bodies lex as JavaScript by
default, TypeScript for `type="text/typescript"`, JSON for
`application/json`/`importmap`; `<style>` bodies lex as CSS. The
embedded lexer keeps its own cross-line state (block comments,
template literals), an unknown `type=` body stays plain text, and
`</script>` ends the body even inside a JS string, matching HTML's
script-data rule. Markdown fences whose info string names a known
language (```kotlin, ~~~python, a four-backtick fence nesting a
shorter one) lex the body as that language; unknown/absent info
strings keep the body string-colored. Embedded edits resynchronize
incrementally like top-level edits (asserted in
`EmbeddedSyntaxTest`).

Declared limits: CSS property-vs-selector uses line-local context
(formatted sheets); JS regex-vs-division is previous-token context,
not a parse; YAML plain multi-line scalars are not state-tracked;
classification is lexical, not semantic (no symbol resolution).

## Folding from syntax

`SyntaxFoldProvider` (or `highlighter.foldProvider()`, sharing the
default language) derives fold ranges from the same lexers instead
of raw brace counting: brackets inside strings/comments never
fold, heredoc bodies, block comments, raw/triple strings and
Markdown fences fold as units (from lexer start/end states, so
folding cannot disagree with highlighting), XML/HTML folds by tag
nesting (void/self-closing tags never open), Python/YAML by
indentation, Markdown by heading section, and Shell/Ruby keyword
blocks (`if`/`fi`, `def`/`end`, ...) by keyword matching over
unmasked words. Wire it as the view's `foldProvider`; the core
still owns folded state and hidden-line layout.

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

Golden spans per language (`SyntaxGoldenTest`), embedded
script/style/fence lexing (`EmbeddedSyntaxTest`), heredocs +
syntax folding + Swift/Dart/PHP/Ruby/TOML goldens
(`HeredocFoldTest`), incremental correctness (`IncrementalTest`),
100k-line perf tripwire (`SyntaxPerfTest`, JVM). CI runs the module on JVM, JS/Node,
Wasm/Node, Android compile, iOS compile + simulator tests, and Dokka.

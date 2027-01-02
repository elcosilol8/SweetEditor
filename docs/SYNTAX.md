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
Ruby, TOML, Lua, Scala, Groovy and Haskell (26 languages;
`SyntaxLanguage`, with `fromId` aliases and `detect(fileName)`,
including `Gemfile`/`Cargo.toml`-style names and `build.gradle` /
`build.sbt` by extension).

Coverage per family: keywords, types, functions (call/declaration),
properties, annotations/decorators, operators, punctuation, constants
(true/false/null family, ALL_CAPS), numbers (hex/binary/octal/
underscores/suffixes), strings with escapes, Kotlin `${}`/`$name`
templates, JS/TS template literals with `${}` interpolation, Python
f-strings and triple-quoted strings, raw strings (Kotlin triple-quote,
Java text blocks, C++ `R"delim()"`, Rust `r#"..."#`, Go backticks),
line/block comments (nested in Kotlin, Rust, Scala and Haskell),
C/C++ preprocessor
lines, XML/HTML tags/attributes/entities/comments/CDATA, JSON keys
vs values, CSS selectors/properties/values/at-rules/hex colors,
Markdown headings/emphasis/code/links/lists/quotes/fences, JS regex
literals (previous-token context), Rust lifetimes/macros, shell
variables (`$name`, `${name}`, `$(...)`), YAML keys/anchors/tags/
block scalars, SQL keywords case-insensitively, Swift `\(...)`
interpolation and nested block comments, Dart `$name`/`${}`
templates in both quote kinds and triple-quoted strings, PHP
`<?php` tags and `$variables`, Ruby symbols/`@ivars`/`#{}` and
`=begin`/`=end` blocks, TOML tables/keys/dates/multi-line
strings, Lua `--` comments, `--[[ ]]`/`--[==[ ]==]` long comments
and `[[ ]]` long strings with `=` levels (cross-line state; table
indexing `t[1]` is not a string), Scala `s`/`f`/`raw` interpolators
(plain strings do not interpolate), symbol literals and backtick
identifiers, Groovy GStrings (`$name`, `$person.name`, `${}`) in
double/triple-double quotes only, slashy `/.../` and dollar-slashy
`$/.../$` strings (previous-token context, like JS regex vs
division) and `1.5G`/`10I` number suffixes, and Haskell `--`
comments (`-->` stays an operator), nested `{- -}` comments,
`{-# #-}` pragmas, char literals vs prime identifiers (`foldl'`)
and backtick infix operators.

Declared limits for these four: Scala custom interpolators
(`json"..."`) lex as plain strings; Groovy slashy strings use
previous-token context and a GString interpolation that opens on a
continuation line of a triple/slashy string is string-colored
(the opening line splits `${}`/`$name`); Lua standalone
`do ... end` does not fold (see below); Haskell classification is
lexical (layout is indentation folding, not a parse).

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
nesting (void/self-closing tags never open), Python/YAML/Haskell
by indentation (Haskell also folds brackets), Markdown by heading
section, and Shell/Ruby/Lua keyword blocks (`if`/`fi`, `def`/`end`,
`function`/`end`, `repeat`/`until`, ...) by keyword matching over
unmasked words. Lua `do` is not an opener: `for ... do` /
`while ... do` share one `end` with the loop, so a standalone
`do ... end` block does not fold. Scala/Groovy fold by brackets
like the other C-family languages. Wire it as the view's `foldProvider`; the core
still owns folded state and hidden-line layout.

## Structure: indent guides and bracket matching

`SyntaxStructureProvider` (or `highlighter.structureProvider()`)
derives structure from the same lexers: indent guides per level
(blank lines bridge a run, single-line runs get no guide, tabs
count as tab stops), bracket-branch guides for switch-like blocks
(a multi-line brace pair with at least two direct `case`/`default`
labels), and caret bracket matching (bracket at the caret, else
immediately before it; brackets inside strings/comments/heredocs
never match, markup pairs by tag so angle brackets never match).
Wire it as the view's `structureProvider`; the core paints the
guides and the matched pair, gated by the `indentGuides` /
`bracketMatching` options. With no known language, indent guides
still compute from leading whitespace but bracket matching returns
null instead of guessing.

## Outline and sticky scroll

`SyntaxOutlineProvider` (or `highlighter.outlineProvider()`)
derives the document symbol tree from the same lexers: declaration
patterns run on lines with string/comment/preprocessor spans
masked out, so a `class` inside a comment, string or heredoc body
never becomes a symbol, and symbol body ranges reuse the fold
ranges, so outline, folding and sticky scroll agree on where a
declaration ends. Covered per language family: types, functions,
methods, properties and constants (C-family, JS/TS, Python, Rust
`impl` blocks, Go receivers, Ruby/Lua/Shell/PHP/Haskell), Markdown
headings (fence bodies skipped), JSON/YAML keys, TOML sections and
keys, XML/HTML tags (id/class as detail), CSS selectors including
`@media`, and SQL `CREATE` objects. Local variables are not
symbols. This is lexical outline, not semantic analysis: no type
resolution, and an unknown language yields no symbols instead of a
guess. Wire it as the view's `outlineProvider` for sticky scroll
(the enclosing declarations pin to the viewport top, click jumps
to the declaration), and/or render `SweetEditorOutline` beside the
editor as a symbol panel. Core model: `DocumentSymbol` /
`SymbolKind` / `OutlineProvider`, with `enclosingSymbols(line)`
(breadcrumb chain) and `stickySymbols(firstVisibleLine, maxCount)`
as pure helpers.

## API (DSL)

```kotlin
val provider = syntaxHighlighter {
    language(SyntaxLanguage.KOTLIN)   // default when document has no languageId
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
ARGB colors per `TokenKind`, plus a `syntaxTheme(base) { ... }` DSL,
for non-Compose hosts registering style colors with the core. The
highlighter itself is color-free: spans carry kinds only.
In Compose, `SweetEditorTheme` carries matching fields for every kind
and `SweetEditorTheme.fromColorScheme(...)` maps Material 3 roles, so
the editor follows the app's light/dark/dynamic color.

## Tests

Golden spans per language (`SyntaxGoldenTest`), indent guides /
bracket matching / switch branch guides (`SyntaxGuidesTest`),
embedded
script/style/fence lexing (`EmbeddedSyntaxTest`), heredocs +
syntax folding + Swift/Dart/PHP/Ruby/TOML goldens
(`HeredocFoldTest`), Lua/Scala/Groovy/Haskell goldens + folds
(`LuaScalaGroovyHaskellTest`), incremental correctness
(`IncrementalTest`),
100k-line perf tripwire (`SyntaxPerfTest`, JVM). CI runs the module on JVM, JS/Node,
Wasm/Node, Android compile, iOS compile + simulator tests, and Dokka.

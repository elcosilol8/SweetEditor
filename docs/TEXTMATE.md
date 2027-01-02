# TextMate grammars (`:sweeteditor-textmate`)

Optional module: highlight with a host-supplied TextMate grammar
(JSON form) instead of, or beside, the built-in lexers in
`:sweeteditor-syntax` (docs/SYNTAX.md). Own engine, pure Kotlin
common code, no dependencies beyond `:sweeteditor-core`, same KMP
targets as every module (Android, JVM, iOS, JS, Wasm). No external
TextMate/tree-sitter library is used.

## License: the host supplies grammars

This module bundles **no grammars**. Many widely used TextMate
grammars (the VS Code built-ins and their upstreams) carry their own
licenses and attribution requirements, so shipping them here would
need per-grammar verification. The host app loads grammar JSON it has
the right to use and passes the string in; the sample embeds a small
grammar written for this project.

## Usage

```kotlin
val grammar = TextMateGrammar.parse(grammarJson) // throws TextMateException
val highlighter = TextMateHighlighter(grammar)
val provider = highlighter.provider() // incremental SyntaxProvider for the view

val spans = highlighter.highlight(text) // one-shot, from scratch
```

`TextMateGrammar.parse` compiles every pattern up front: invalid
JSON, invalid rule shapes, unknown includes and unsupported regex
constructs fail there with `TextMateException` (JSON errors carry the
character `position`; rule/regex errors name the rule path and
pattern), never as silently wrong highlighting later.

Scope names map to `TokenKind` by longest dot-boundary prefix
(`TextMateScopeMapping.Default`): `comment` → COMMENT, `string` →
STRING, `constant.numeric` → NUMBER, `constant` → CONSTANT,
`keyword`/`storage` → KEYWORD, `keyword.operator` → OPERATOR,
`entity.name.type`/`support.type` → TYPE,
`entity.name.function`/`support.function` → FUNCTION,
`variable.parameter` → PARAMETER, `variable.other.property`/`property`
→ PROPERTY, `variable` → VARIABLE, `invalid` → INVALID,
`punctuation.definition.string` → STRING (definition punctuation
inherits its construct), `entity.name.tag` → TAG,
`entity.other.attribute-name` → ATTRIBUTE, `punctuation` →
PUNCTUATION, annotation/preprocessor prefixes likewise. Unknown
scopes (most `meta.*`, the root `source.*`) are transparent: the
enclosing scope shows through. Hosts override per prefix:

```kotlin
val mapping = TextMateScopeMapping(
    mapOf("comment" to TokenKind.PLAIN, "meta.function" to TokenKind.FUNCTION),
)
val highlighter = TextMateHighlighter(grammar, mapping)
```

Mapping a prefix to `PLAIN` suppresses coloring explicitly.

## Supported grammar features

- `patterns`, `repository` (including a repository nested in a rule
  or capture), `include` of `#name`, `$self` and `$base`.
- `match` rules; `begin`/`end` and `begin`/`while` rules spanning
  lines; `applyEndPatternLast`.
- `captures`, `beginCaptures`, `endCaptures`, `whileCaptures`
  (falling back to `captures`), including capture `patterns`
  sub-lexing inside the captured range.
- `name` and `contentName` scopes; patterns-only containers pass
  their scopes to inner matches.
- Backreferences in `end`/`while` patterns (`\1`..`\9`,
  `\k<name>`), substituted with the literal text the `begin` match
  captured (heredoc delimiters, matching tags).
- Earliest match wins at each position; pattern order breaks ties,
  and the end pattern wins ties unless `applyEndPatternLast`.
- Empty matches advance one character; an iteration/stack cap stops
  pathological grammars from hanging a line.

External includes resolve through `TextMateGrammarRegistry`:
register host grammar JSON by `scopeName` (parsed lazily), then
`include: "source.other"` embeds a whole grammar and
`include: "source.other#name"` one repository entry of it.
Mutually-including grammars (HTML <-> JS) resolve via a shell
registered before patterns build. Without a registry, or with an
unregistered scope, parse fails naming the missing scope.
`registry.detect(fileName, firstLine)` matches declared
`fileTypes` first, then `firstLineMatch` (shebangs).
`foldingStartMarker`/`foldingStopMarker` pair as a stack in
`grammar.foldRanges(lines)` / `grammar.foldProvider()`.

Not supported, failing loudly at parse: the regex constructs
below.

## Regex subset (Oniguruma → Kotlin)

Grammars are written for Oniguruma; Kotlin `Regex` is JVM regex,
JS `RegExp`, or ICU depending on target, and none accept Oniguruma
verbatim (JS throws on `(?i)`). Patterns are translated once at
parse time.

Supported, translated faithfully:

- Alternation, groups, non-capturing groups, quantifiers (greedy and
  lazy), character classes and ranges, anchors `^`/`$`, dot.
- Lookahead `(?=)`/`(?!)` and lookbehind `(?<=)`/`(?<!)` (JS needs a
  modern engine for lookbehind; older Safari lacks it).
- Backreferences `\1`..`\9` inside a pattern; named groups
  `(?<name>)`, `(?'name')`, `(?P<name>)` (compiled to plain capturing
  groups, numbering preserved) with `\k<name>` / `(?P=name)`.
- Inline flags: a lone leading `(?i)` becomes
  `RegexOption.IGNORE_CASE`; scoped `(?i:...)`, mid-pattern `(?i)` /
  `(?-i)` and `(?x)` extended mode are expanded by the translator
  (ASCII case folding for the expanded form). `(?m)`/`(?s)` are
  no-ops: matching is per line without the newline, so dot already
  covers the line. `(?u)` is accepted and ignored.
- POSIX classes inside `[...]`: `alpha digit alnum upper lower
  xdigit space blank word punct cntrl print graph ascii` (ASCII
  definitions).
- `\h`/`\H` hex digit, `\A` (line start), `\z`/`\Z` (line end),
  `\G` at the very start of a pattern (anchor at the search
  position), `\b`/`\B`, `\d\D\s\S\w\W`, `\e`, `\a`, `\xHH`,
  `\x{...}`, `\uHHHH`, `\u{...}`, `\o{...}`, octal, `\cX`, `\C-x`,
  `\Q...\E`, `(?#...)` comments.
- A leading `^` in a `while` pattern anchors at the current position
  after outer while prefixes, so nested block quotes continue.

Unsupported, rejected at parse with the pattern named:

- Atomic groups `(?>...)`, possessive quantifiers (`a++`, `a*+`).
- Unicode properties `\p{...}` / `\P{...}` (JS `RegExp` needs the
  `u` flag, which Kotlin does not set; passing them through would
  match literal `p` on JS/Wasm).
- Conditionals `(?(...)...)`, subroutines `(?&name)`, `\g<...>`,
  branch reset `(?|...)`, absent patterns `(?~...)`.
- `\K`, `\X`, `\R`, `\y`, `\b{...}`/`\B{...}`, `\M-x`, `\N{...}`,
  encoding options `(?a)`/`(?d)`/`(?l)`/`(?w)`, negated POSIX
  classes `[:^alpha:]`, class intersection `&&`, `\H` inside a
  class, `\G` anywhere but the pattern start, unknown escapes.

Platform differences that remain: `\w`/`\d`/`\s` are ASCII on
JVM/JS/Wasm and Unicode-aware on iOS (ICU); lookbehind must be
bounded-length on JVM/iOS (an unbounded one fails at parse there,
loudly, while JS accepts it); case folding for a
leading `(?i)` is the platform's, for expanded scoped `(?i:...)`
it is ASCII. Capture ranges are recovered with auxiliary patterns
(common Kotlin exposes capture values, not ranges); a capture inside
a repeated construct falls back to searching for the captured value,
which can misplace it when the same text repeats inside the match.

## Efficiency design

- Patterns compile once at parse; flattened candidate lists (includes
  and containers expanded) are computed once per rule and cached.
- Earliest-match selection does not run every pattern's regex at
  every position: each pattern carries a prefilter — a literal prefix
  located with `indexOf`, a first-character set scanned for directly,
  or a line-start anchor — and a candidate whose earliest possible
  match cannot beat the current best never runs its regex. The
  analysis is conservative: anything unprovable means "can match
  anywhere", so the prefilter only skips work, never matches.
- Incremental state between lines is the stack of open rules with
  resolved end/while sources: cheap to compare, which is what makes
  resync after an edit exact. `lastUpdateLinesLexed` exposes the
  re-lexed line count (asserted in tests and the perf tripwire).
- Scoped segments are painted into per-character arrays by priority
  (innermost scope wins) and merged into non-overlapping spans; scope
  mapping results are cached per scope name. End/while patterns are
  cached by resolved source, so repeated heredoc delimiters compile
  once.
- One highlighter/provider per document and thread (caches are not
  synchronized), same contract as the syntax module.

`TextMatePerfTest` (jvmTest) highlights 50k synthetic lines with the
test grammar and asserts a one-line edit re-lexes at most 3 lines,
printing both timings for CI logs.

package io.github.rotalexdev.sweeteditor.syntax

import io.github.rotalexdev.sweeteditor.core.TokenKind

/** JSON lexer: keys as properties, string/number/constant values, punctuation. */
internal object JsonLexer : LineLexer {
    override fun lex(line: String, lineIndex: Int, start: LexState): LineResult {
        val sink = SpanSink(lineIndex)
        var i = 0
        val n = line.length
        while (i < n) {
            val c = line[i]
            when {
                c.isWhitespace() -> i++
                line.startsWith("//", i) -> {
                    sink.add(i, n, TokenKind.COMMENT)
                    i = n
                }
                c == '"' -> {
                    var j = i + 1
                    while (j < n && line[j] != '"') {
                        if (line[j] == '\\') j++
                        j++
                    }
                    j = minOf(j + 1, n)
                    var k = j
                    while (k < n && line[k].isWhitespace()) k++
                    val kind = if (k < n && line[k] == ':') TokenKind.PROPERTY else TokenKind.STRING
                    sink.add(i, j, kind)
                    i = j
                }
                c.isDigit() || c == '-' -> {
                    var j = i + 1
                    while (j < n && (line[j].isDigit() || line[j] in ".eE+-")) j++
                    sink.add(i, j, TokenKind.NUMBER)
                    i = j
                }
                c.isLetter() -> {
                    var j = i
                    while (j < n && line[j].isLetter()) j++
                    val word = line.substring(i, j)
                    sink.add(
                        i, j,
                        if (word in setOf("true", "false", "null")) {
                            TokenKind.CONSTANT
                        } else {
                            TokenKind.PLAIN
                        },
                    )
                    i = j
                }
                c in "{}[]:," -> {
                    sink.add(i, i + 1, TokenKind.PUNCTUATION)
                    i++
                }
                else -> i++
            }
        }
        return LineResult(sink.build(), LexState.Initial)
    }
}

/**
 * CSS lexer: selectors, properties, values, at-rules, comments,
 * strings, numbers with units, hex colors, functions. Block depth is
 * not tracked across lines beyond comments/strings: property vs
 * selector is decided by a following `:` before any `{`/`;` on the
 * line, which covers formatted stylesheets; minified one-liners still
 * color strings/numbers/at-rules correctly.
 */
internal object CssLexer : LineLexer {
    override fun lex(line: String, lineIndex: Int, start: LexState): LineResult {
        val sink = SpanSink(lineIndex)
        var i = 0
        val n = line.length
        if (start.mode == LexState.Mode.CSS_COMMENT) {
            val at = line.indexOf("*/")
            if (at < 0) {
                sink.add(0, n, TokenKind.COMMENT)
                return LineResult(sink.build(), start)
            }
            sink.add(0, at + 2, TokenKind.COMMENT)
            i = at + 2
        }
        while (i < n) {
            val c = line[i]
            when {
                c.isWhitespace() -> i++
                line.startsWith("/*", i) -> {
                    val at = line.indexOf("*/", i + 2)
                    if (at < 0) {
                        sink.add(i, n, TokenKind.COMMENT)
                        return LineResult(sink.build(), LexState(LexState.Mode.CSS_COMMENT))
                    }
                    sink.add(i, at + 2, TokenKind.COMMENT)
                    i = at + 2
                }
                line.startsWith("//", i) -> {
                    sink.add(i, n, TokenKind.COMMENT)
                    i = n
                }
                c == '"' || c == '\'' -> {
                    var j = i + 1
                    while (j < n && line[j] != c) {
                        if (line[j] == '\\') j++
                        j++
                    }
                    j = minOf(j + 1, n)
                    sink.add(i, j, TokenKind.STRING)
                    i = j
                }
                c == '@' && i + 1 < n && (line[i + 1].isLetter() || line[i + 1] == '-') -> {
                    var j = i + 1
                    while (j < n && (line[j].isLetterOrDigit() || line[j] == '-')) j++
                    sink.add(i, j, TokenKind.PREPROCESSOR)
                    i = j
                }
                c == '#' && i + 1 < n && line[i + 1].isLetterOrDigit() -> {
                    var j = i + 1
                    while (j < n && line[j].isLetterOrDigit()) j++
                    val word = line.substring(i + 1, j)
                    val isColor = word.length in setOf(3, 4, 6, 8) &&
                        word.all { it.isDigit() || it in 'a'..'f' || it in 'A'..'F' }
                    sink.add(i, j, if (isColor) TokenKind.CONSTANT else TokenKind.TAG)
                    i = j
                }
                c == '.' && i + 1 < n && (line[i + 1].isLetter() || line[i + 1] in "-_") -> {
                    var j = i + 1
                    while (j < n && (line[j].isLetterOrDigit() || line[j] in "-_")) j++
                    sink.add(i, j, TokenKind.TAG)
                    i = j
                }
                c.isDigit() || (c == '.' && i + 1 < n && line[i + 1].isDigit()) ||
                    (c == '-' && i + 1 < n && line[i + 1].isDigit()) -> {
                    var j = i
                    if (line[j] == '-') j++
                    while (j < n && (line[j].isDigit() || line[j] == '.')) j++
                    while (j < n && (line[j].isLetter() || line[j] == '%')) j++
                    sink.add(i, j, TokenKind.NUMBER)
                    i = j
                }
                c.isLetter() || c == '-' || c == '_' -> {
                    var j = i
                    while (j < n && (line[j].isLetterOrDigit() || line[j] in "-_")) j++
                    var k = j
                    while (k < n && line[k].isWhitespace()) k++
                    val kind = when {
                        k < n && line[k] == '(' -> TokenKind.FUNCTION
                        k < n && line[k] == ':' -> TokenKind.PROPERTY
                        line.substring(i, j).startsWith("--") -> TokenKind.PROPERTY
                        else -> TokenKind.PLAIN
                    }
                    sink.add(i, j, kind)
                    i = j
                }
                c in "{}():;," -> {
                    sink.add(i, i + 1, TokenKind.PUNCTUATION)
                    i++
                }
                else -> i++
            }
        }
        return LineResult(sink.build(), LexState.Initial)
    }
}

/**
 * Markdown lexer: headings, emphasis/strong, inline code, links,
 * blockquotes, list markers, and fenced code blocks. A fence whose
 * info string names a known language (```kotlin, ~~~python, ...)
 * lexes its body as that embedded language with its own cross-line
 * state; an unknown or absent info string keeps the body
 * string-colored, never guessed. Fences may be longer than three
 * markers; the closing fence must be at least as long.
 */
internal object MarkdownLexer : LineLexer {
    override fun lex(line: String, lineIndex: Int, start: LexState): LineResult {
        val sink = SpanSink(lineIndex)
        val n = line.length
        val trimmed = line.trimStart()
        val indent = n - trimmed.length
        if (start.mode == LexState.Mode.FENCE) {
            val markerChar = start.marker.firstOrNull() ?: '`'
            val run = trimmed.takeWhile { it == markerChar }.length
            val rest = trimmed.drop(run)
            if (run >= start.depth && run >= 3 && rest.isBlank()) {
                sink.add(indent, n, TokenKind.PREPROCESSOR)
                return LineResult(sink.build(), LexState.Initial)
            }
            if (start.embedded == null) {
                sink.add(0, n, TokenKind.STRING)
                return LineResult(sink.build(), start)
            }
            val inner = lexEmbedded(line, 0, lineIndex, sink, start.embedded, start.inner)
            return LineResult(sink.build(), start.copy(inner = inner))
        }
        val fenceRun = fenceRunOf(trimmed)
        when {
            fenceRun != null -> {
                val (markerChar, run, info) = fenceRun
                sink.add(indent, indent + run, TokenKind.PREPROCESSOR)
                if (info.isNotEmpty()) {
                    val infoStart = line.indexOf(info, indent + run)
                    sink.add(infoStart, infoStart + info.length, TokenKind.TYPE)
                }
                val language = SyntaxLanguage.fromId(
                    info.trim().removeSurrounding("{", "}").substringBefore(' ')
                        .substringBefore(','),
                )
                return LineResult(
                    sink.build(),
                    LexState(
                        LexState.Mode.FENCE,
                        depth = run,
                        marker = markerChar.toString(),
                        embedded = language,
                        inner = LexState.Initial,
                    ),
                )
            }
            trimmed.startsWith("#") -> {
                sink.add(0, n, TokenKind.KEYWORD)
                return LineResult(sink.build(), LexState.Initial)
            }
            trimmed.startsWith(">") -> {
                sink.add(indent, indent + 1, TokenKind.PUNCTUATION)
                lexInline(line, indent + 1, sink, TokenKind.COMMENT)
                return LineResult(sink.build(), LexState.Initial)
            }
        }
        var i = indent
        // List marker: -, *, +, or 1. / 1)
        val listMatch = Regex("""^([-*+]|\d+[.)])\s""").find(trimmed)
        if (listMatch != null) {
            sink.add(indent, indent + listMatch.groupValues[1].length, TokenKind.OPERATOR)
            i = indent + listMatch.value.length
        }
        lexInline(line, i, sink, null)
        return LineResult(sink.build(), LexState.Initial)
    }

    /**
     * Opening fence at the start of [trimmed]: marker char, run
     * length (>= 3) and info string, or null. A backtick fence's
     * info string may not itself contain backticks (CommonMark).
     */
    private fun fenceRunOf(trimmed: String): Triple<Char, Int, String>? {
        val marker = trimmed.firstOrNull() ?: return null
        if (marker != '`' && marker != '~') return null
        val run = trimmed.takeWhile { it == marker }.length
        if (run < 3) return null
        val info = trimmed.drop(run).trim()
        if (marker == '`' && '`' in info) return null
        return Triple(marker, run, info)
    }

    private fun lexInline(line: String, from: Int, sink: SpanSink, base: TokenKind?) {
        var i = from
        val n = line.length
        var segment = from
        fun flush(until: Int) {
            if (base != null && until > segment) sink.add(segment, until, base)
        }
        while (i < n) {
            when {
                line[i] == '`' -> {
                    val at = line.indexOf('`', i + 1)
                    if (at < 0) { i++; continue }
                    flush(i)
                    sink.add(i, at + 1, TokenKind.STRING)
                    i = at + 1
                    segment = i
                }
                line.startsWith("**", i) || line.startsWith("__", i) -> {
                    val marker = line.substring(i, i + 2)
                    val at = line.indexOf(marker, i + 2)
                    if (at < 0) { i += 2; continue }
                    flush(i)
                    sink.add(i, at + 2, TokenKind.CONSTANT)
                    i = at + 2
                    segment = i
                }
                line[i] == '*' || line[i] == '_' -> {
                    val at = line.indexOf(line[i], i + 1)
                    if (at <= i + 1) { i++; continue }
                    flush(i)
                    sink.add(i, at + 1, TokenKind.PROPERTY)
                    i = at + 1
                    segment = i
                }
                line[i] == '[' -> {
                    val close = line.indexOf(']', i + 1)
                    if (close < 0) { i++; continue }
                    flush(i)
                    sink.add(i, close + 1, TokenKind.FUNCTION)
                    i = close + 1
                    if (i < n && line[i] == '(') {
                        val paren = line.indexOf(')', i + 1)
                        if (paren >= 0) {
                            sink.add(i, paren + 1, TokenKind.STRING)
                            i = paren + 1
                        }
                    }
                    segment = i
                }
                else -> i++
            }
        }
        flush(n)
    }
}

/**
 * TOML lexer: table headers, bare/quoted/dotted keys, basic and
 * literal strings (single- and multi-line, the latter cross-line
 * state), numbers/dates, booleans, arrays and inline tables.
 */
internal object TomlLexer : LineLexer {
    override fun lex(line: String, lineIndex: Int, start: LexState): LineResult {
        val sink = SpanSink(lineIndex)
        val n = line.length
        var i = 0
        if (start.mode == LexState.Mode.TEXT_BLOCK) {
            val terminator = start.marker
            val at = line.indexOf(terminator)
            if (at < 0) {
                sink.add(0, n, TokenKind.STRING)
                return LineResult(sink.build(), start)
            }
            sink.add(0, at + terminator.length, TokenKind.STRING)
            i = at + terminator.length
        }
        val trimmed = line.trimStart()
        // Table header: [a.b] or [[array]] at line start.
        if (i == 0 && trimmed.startsWith("[")) {
            val close = trimmed.indexOf(']')
            if (close > 0) {
                val indent = n - trimmed.length
                val end = indent + close + 1 + if (trimmed.getOrNull(close + 1) == ']') 1 else 0
                sink.add(indent, end, TokenKind.TYPE)
                i = end
            }
        }
        var expectKey = i == 0
        while (i < n) {
            val c = line[i]
            when {
                c.isWhitespace() -> i++
                c == '#' -> {
                    sink.add(i, n, TokenKind.COMMENT)
                    i = n
                }
                line.startsWith("\"\"\"", i) || line.startsWith("'''", i) -> {
                    val terminator = line.substring(i, i + 3)
                    val at = line.indexOf(terminator, i + 3)
                    if (at < 0) {
                        sink.add(i, n, TokenKind.STRING)
                        return LineResult(
                            sink.build(),
                            LexState(LexState.Mode.TEXT_BLOCK, marker = terminator),
                        )
                    }
                    sink.add(i, at + 3, TokenKind.STRING)
                    i = at + 3
                    expectKey = false
                }
                c == '"' || c == '\'' -> {
                    var j = i + 1
                    while (j < n && line[j] != c) {
                        if (c == '"' && line[j] == '\\') j++
                        j++
                    }
                    j = minOf(j + 1, n)
                    var k = j
                    while (k < n && line[k].isWhitespace()) k++
                    val kind = if (expectKey && k < n && (line[k] == '=' || line[k] == '.')) {
                        TokenKind.PROPERTY
                    } else {
                        TokenKind.STRING
                    }
                    sink.add(i, j, kind)
                    i = j
                }
                c == '=' -> {
                    sink.add(i, i + 1, TokenKind.OPERATOR)
                    expectKey = false
                    i++
                }
                c in "[]{},." -> {
                    sink.add(i, i + 1, TokenKind.PUNCTUATION)
                    if (c == '{' || c == ',') expectKey = true
                    i++
                }
                c.isDigit() || ((c == '+' || c == '-') && i + 1 < n && line[i + 1].isDigit()) -> {
                    var j = i + 1
                    while (j < n && (line[j].isLetterOrDigit() || line[j] in "_.:+-")) j++
                    // Trailing date/time separators are not part of the value.
                    while (j > i && line[j - 1] in ".:+-") j--
                    sink.add(i, j, TokenKind.NUMBER)
                    i = j
                    expectKey = false
                }
                c.isLetter() || c == '_' || c == '-' -> {
                    var j = i
                    while (j < n && (line[j].isLetterOrDigit() || line[j] == '_' || line[j] == '-')) j++
                    val word = line.substring(i, j)
                    var k = j
                    while (k < n && line[k].isWhitespace()) k++
                    val kind = when {
                        word == "true" || word == "false" -> TokenKind.CONSTANT
                        word == "inf" || word == "nan" -> TokenKind.NUMBER
                        expectKey && k < n && (line[k] == '=' || line[k] == '.') ->
                            TokenKind.PROPERTY
                        else -> TokenKind.PLAIN
                    }
                    sink.add(i, j, kind)
                    i = j
                }
                else -> i++
            }
        }
        return LineResult(sink.build(), LexState.Initial)
    }
}

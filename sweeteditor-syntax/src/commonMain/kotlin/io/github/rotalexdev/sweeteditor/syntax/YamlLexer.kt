package io.github.rotalexdev.sweeteditor.syntax

import io.github.rotalexdev.sweeteditor.core.TokenKind

/**
 * YAML lexer: mapping keys as properties, quoted/plain scalars,
 * numbers, booleans/null, comments, anchors/aliases/merge keys,
 * tags, document markers, flow collections, and block scalars
 * (`|`/`>`), whose indented body carries across lines as string
 * until a line dedents to the key's level. Plain scalars are
 * classified only when they are a known constant or number, so
 * free text stays plain instead of being guessed at.
 */
internal object YamlLexer : LineLexer {
    private val constants = setOf(
        "true", "false", "null", "~", "yes", "no", "on", "off",
        "True", "False", "Null", "TRUE", "FALSE", "NULL",
        ".inf", "-.inf", ".nan", ".Inf", ".NaN",
    )

    override fun lex(line: String, lineIndex: Int, start: LexState): LineResult {
        val sink = SpanSink(lineIndex)
        val n = line.length
        val indent = line.takeWhile { it == ' ' }.length
        if (start.mode == LexState.Mode.TEXT_BLOCK) {
            if (line.isBlank() || indent > start.depth) {
                sink.add(0, n, TokenKind.STRING)
                return LineResult(sink.build(), start)
            }
            // Dedented: block scalar ended, lex this line normally.
        }
        val trimmed = line.trim()
        if (trimmed == "---" || trimmed == "...") {
            sink.add(indent, indent + 3, TokenKind.PREPROCESSOR)
            return LineResult(sink.build(), LexState.Initial)
        }
        if (trimmed.startsWith("%")) {
            sink.add(indent, n, TokenKind.PREPROCESSOR)
            return LineResult(sink.build(), LexState.Initial)
        }

        var i = indent
        // Sequence entries, possibly nested (`- - item`).
        while (i + 1 < n && line[i] == '-' && line[i + 1] == ' ') {
            sink.add(i, i + 1, TokenKind.OPERATOR)
            i += 2
            while (i < n && line[i] == ' ') i++
        }

        // Mapping key: plain/quoted scalar followed by `: ` or EOL `:`.
        val keyEnd = findKeyEnd(line, i)
        var valueFrom = i
        if (keyEnd > i) {
            sink.add(i, keyEnd, TokenKind.PROPERTY)
            sink.add(keyEnd, keyEnd + 1, TokenKind.PUNCTUATION)
            valueFrom = keyEnd + 1
        }
        val blockScalar = lexValue(line, valueFrom, sink)
        return if (blockScalar) {
            LineResult(
                sink.build(),
                LexState(LexState.Mode.TEXT_BLOCK, depth = indent),
            )
        } else {
            LineResult(sink.build(), LexState.Initial)
        }
    }

    /** Index of the `:` ending a mapping key at [from], or -1. */
    private fun findKeyEnd(line: String, from: Int): Int {
        val n = line.length
        if (from >= n) return -1
        if (line[from] == '"' || line[from] == '\'') {
            val quote = line[from]
            var j = from + 1
            while (j < n && line[j] != quote) {
                if (quote == '"' && line[j] == '\\') j++
                j++
            }
            if (j >= n) return -1
            var k = j + 1
            while (k < n && line[k] == ' ') k++
            return if (k < n && line[k] == ':' && (k + 1 >= n || line[k + 1] == ' ')) k else -1
        }
        var j = from
        while (j < n) {
            val c = line[j]
            if (c == ':' && (j + 1 >= n || line[j + 1] == ' ')) {
                // `<<` merge key and plain keys only; a value like a
                // URL (`http://`) never reaches here (no space after :).
                return if (line.substring(from, j).isNotBlank()) j else -1
            }
            if (c == '#' && j > from && line[j - 1] == ' ') return -1
            if (c in "[{]},") return -1
            j++
        }
        return -1
    }

    /** Lexes a value region; returns true when it opens a block scalar. */
    private fun lexValue(line: String, from: Int, sink: SpanSink): Boolean {
        var i = from
        val n = line.length
        var blockScalar = false
        while (i < n) {
            val c = line[i]
            when {
                c.isWhitespace() -> i++
                c == '#' && (i == from || line[i - 1].isWhitespace()) -> {
                    sink.add(i, n, TokenKind.COMMENT)
                    i = n
                }
                c == '"' || c == '\'' -> {
                    var j = i + 1
                    while (j < n && line[j] != c) {
                        if (c == '"' && line[j] == '\\') j++
                        j++
                    }
                    j = minOf(j + 1, n)
                    sink.add(i, j, TokenKind.STRING)
                    i = j
                }
                (c == '|' || c == '>') &&
                    line.substring(i + 1).trim().all { it in "+-0123456789" } -> {
                    sink.add(i, n, TokenKind.OPERATOR)
                    blockScalar = true
                    i = n
                }
                c == '&' || c == '*' || c == '!' -> {
                    var j = i + 1
                    while (j < n && (line[j].isLetterOrDigit() || line[j] in "-_!/.")) j++
                    if (j > i + 1) {
                        sink.add(i, j, TokenKind.ANNOTATION)
                        i = j
                    } else {
                        i++
                    }
                }
                c in "[]{},:" -> {
                    sink.add(i, i + 1, TokenKind.PUNCTUATION)
                    i++
                }
                else -> {
                    var j = i
                    while (j < n && !line[j].isWhitespace() && line[j] !in ",]}") j++
                    if (j == i) j = i + 1
                    val word = line.substring(i, j)
                    val kind = when {
                        word in constants -> TokenKind.CONSTANT
                        word.isYamlNumber() -> TokenKind.NUMBER
                        else -> TokenKind.PLAIN
                    }
                    sink.add(i, j, kind)
                    i = j
                }
            }
        }
        return blockScalar
    }

    private fun String.isYamlNumber(): Boolean {
        val s = removePrefix("-").removePrefix("+")
        if (s.isEmpty()) return false
        if (s.startsWith("0x", ignoreCase = true)) {
            return s.length > 2 && s.drop(2).all {
                it.isDigit() || it in 'a'..'f' || it in 'A'..'F' || it == '_'
            }
        }
        if (s.startsWith("0o", ignoreCase = true)) {
            return s.length > 2 && s.drop(2).all { it in '0'..'7' || it == '_' }
        }
        return s.all { it.isDigit() || it in "._eE" } && s.any { it.isDigit() } &&
            s.count { it == '.' } <= 1
    }
}

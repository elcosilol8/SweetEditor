package io.github.rotalexdev.sweeteditor.syntax

import io.github.rotalexdev.sweeteditor.core.TokenKind

/**
 * Lexer for the script/system languages (JavaScript, TypeScript,
 * Python, Rust, Go, Shell, SQL, PHP, Ruby, Lua, Haskell): one state
 * machine, per-language
 * keyword/constant/type sets and feature flags, mirroring
 * [CFamilyLexer]'s shape so embedded `<script>` bodies and Markdown
 * fences reuse exactly the top-level lexing.
 *
 * Cross-line state: block comments (nested in Rust), JS/TS template
 * literals, Python triple-quoted strings, Rust raw strings and Go
 * raw strings. Classification is lexical, not semantic: keywords,
 * constants, types (capitalized or known primitives), function
 * calls/declarations, properties after `.`, decorators/annotations,
 * shell variables, Rust lifetimes/macros, JS regex literals (by
 * previous-significant-token context) and numbers with
 * hex/binary/octal/underscore/suffix forms.
 */
internal class ScriptLexer private constructor(
    private val keywords: Set<String>,
    private val constants: Set<String>,
    private val primitiveTypes: Set<String>,
    private val lineComments: List<String>,
    private val blockComments: Boolean = false,
    private val nestedBlockComments: Boolean = false,
    private val caseInsensitiveKeywords: Boolean = false,
    private val templateLiterals: Boolean = false,
    private val tripleStrings: Boolean = false,
    private val rustRawStrings: Boolean = false,
    private val goRawStrings: Boolean = false,
    private val shellVariables: Boolean = false,
    private val hashCommentNeedsBoundary: Boolean = false,
    private val regexLiterals: Boolean = false,
    private val lifetimes: Boolean = false,
    private val macros: Boolean = false,
    private val stringPrefixes: Boolean = false,
    private val heredocStyle: HeredocStyle? = null,
    private val rubySymbols: Boolean = false,
    private val hashInterpolation: Boolean = false,
    private val phpTags: Boolean = false,
    private val blockCommentStart: String = "/*",
    private val blockCommentEnd: String = "*/",
    private val luaLongBrackets: Boolean = false,
    private val dashCommentOperatorGuard: Boolean = false,
    private val primeIdentifiers: Boolean = false,
    private val backtickInfixOperators: Boolean = false,
    private val pragmaComments: Boolean = false,
    private val builtinFunctions: Set<String> = emptySet(),
) : LineLexer {

    /** Heredoc syntax family; bodies queue in [LexState.marker]. */
    internal enum class HeredocStyle { SHELL, RUBY, PHP }

    /** One queued heredoc body: delimiter, indent rule, expansion. */
    private data class Heredoc(val delimiter: String, val strip: Int, val expand: Boolean) {
        fun encode(): String = "$delimiter|$strip|${if (expand) 1 else 0}"
        companion object {
            fun decodeAll(marker: String): List<Heredoc> =
                marker.split('\u0001').filter { it.isNotEmpty() }.map { entry ->
                    val parts = entry.split('|')
                    Heredoc(parts[0], parts.getOrNull(1)?.toIntOrNull() ?: 0, parts.getOrNull(2) == "1")
                }
            fun encodeAll(queue: List<Heredoc>): String = queue.joinToString("\u0001") { it.encode() }
        }
    }


    override fun lex(line: String, lineIndex: Int, start: LexState): LineResult {
        val sink = SpanSink(lineIndex)
        var state = start
        var i = 0
        val n = line.length

        var pendingHeredocs: List<Heredoc> = emptyList()
        val params = ParamTracker(start.paramDepth)
        fun carried(
            mode: LexState.Mode = LexState.Mode.NORMAL,
            depth: Int = 0,
            marker: String = "",
        ): LexState = LexState(mode, depth, marker, paramDepth = params.depth)
        when (state.mode) {
            LexState.Mode.HEREDOC -> {
                val queue = Heredoc.decodeAll(state.marker)
                val current = queue.firstOrNull()
                if (current == null) {
                    state = carried()
                } else {
                    val end = heredocTerminatorEnd(line, current)
                    if (end < 0) {
                        lexHeredocBody(line, sink, current.expand)
                        return LineResult(sink.build(), state)
                    }
                    sink.add(0, end, TokenKind.STRING)
                    i = end
                    pendingHeredocs = queue.drop(1)
                    state = carried()
                    if (i >= n) {
                        return LineResult(
                            sink.build(),
                            if (pendingHeredocs.isEmpty()) {
                                carried()
                            } else {
                                carried(LexState.Mode.HEREDOC, marker = Heredoc.encodeAll(pendingHeredocs))
                            },
                        )
                    }
                }
            }
            LexState.Mode.BLOCK_COMMENT -> {
                if (state.marker == "=end") {
                    sink.add(0, n, TokenKind.COMMENT)
                    return LineResult(
                        sink.build(),
                        if (line.startsWith("=end")) carried() else state,
                    )
                }
                if (state.marker.isNotEmpty()) {
                    // Explicit terminator: Lua `--[[ ]]` long comment
                    // or Haskell `{-# #-}` pragma spanning lines.
                    val at = line.indexOf(state.marker)
                    if (at < 0) {
                        sink.add(0, n, TokenKind.COMMENT)
                        return LineResult(sink.build(), state)
                    }
                    sink.add(0, at + state.marker.length, TokenKind.COMMENT)
                    i = at + state.marker.length
                    state = carried()
                    if (i >= n) return LineResult(sink.build(), state)
                } else {
                    val close = scanBlockComment(line, 0, state.depth)
                    sink.add(0, close.end, TokenKind.COMMENT)
                    i = close.end
                    state = if (close.depth > 0) {
                        carried(LexState.Mode.BLOCK_COMMENT, close.depth)
                    } else {
                        carried()
                    }
                    if (i >= n) return LineResult(sink.build(), state)
                }
            }
            LexState.Mode.TEXT_BLOCK, LexState.Mode.RAW_STRING -> {
                // marker holds the exact terminator (```, ''', "#, ...).
                val terminator = state.marker
                val at = line.indexOf(terminator)
                if (at < 0) {
                    sink.add(0, n, TokenKind.STRING)
                    return LineResult(sink.build(), state)
                }
                sink.add(0, at + terminator.length, TokenKind.STRING)
                i = at + terminator.length
                state = carried()
            }
            else -> Unit
        }

        var prevSignificant = ""
        while (i < n) {
            val c = line[i]
            val comment = lineComments.firstOrNull { token ->
                line.startsWith(token, i) &&
                    (!hashCommentNeedsBoundary || token != "#" || i == 0 ||
                        line[i - 1].isWhitespace() || line[i - 1] in ";|&()") &&
                    // Haskell: `-->` is an operator, not a comment;
                    // `--` only comments before a non-symbol (or a
                    // run of dashes, the `---` comment form).
                    (!dashCommentOperatorGuard || token != "--" || i + 2 >= n ||
                        line[i + 2] == '-' || line[i + 2] !in "!#$%&*+./<=>?@\\^|-~:")
            }
            when {
                c.isWhitespace() -> i++
                rubySymbols && i == 0 && line.startsWith("=begin") &&
                    (n == 6 || line[6].isWhitespace()) -> {
                    sink.add(0, n, TokenKind.COMMENT)
                    return LineResult(
                        sink.build(),
                        carried(LexState.Mode.BLOCK_COMMENT, marker = "=end"),
                    )
                }
                phpTags && line.startsWith("<?php", i) -> {
                    sink.add(i, i + 5, TokenKind.PREPROCESSOR)
                    prevSignificant = "<?php"
                    i += 5
                }
                phpTags && (line.startsWith("<?=", i) || line.startsWith("?>", i)) -> {
                    val len = if (line.startsWith("<?=", i)) 3 else 2
                    sink.add(i, i + len, TokenKind.PREPROCESSOR)
                    prevSignificant = line.substring(i, i + len)
                    i += len
                }
                heredocStyle != null && c == '<' && line.startsWith("<<", i) &&
                    parseHeredocOpener(line, i, prevSignificant) != null -> {
                    val (end, heredoc) = parseHeredocOpener(line, i, prevSignificant)!!
                    sink.add(i, end, TokenKind.STRING)
                    pendingHeredocs = pendingHeredocs + heredoc
                    prevSignificant = "\""
                    i = end
                }
                pragmaComments && line.startsWith("{-#", i) -> {
                    val at = line.indexOf("#-}", i + 3)
                    if (at < 0) {
                        sink.add(i, n, TokenKind.PREPROCESSOR)
                        return LineResult(
                            sink.build(),
                            carried(LexState.Mode.BLOCK_COMMENT, marker = "#-}"),
                        )
                    }
                    sink.add(i, at + 3, TokenKind.PREPROCESSOR)
                    prevSignificant = "#-}"
                    i = at + 3
                }
                luaLongBrackets && line.startsWith("--", i) &&
                    luaLongBracketTerminator(line, i + 2) != null -> {
                    val terminator = luaLongBracketTerminator(line, i + 2)!!
                    val at = line.indexOf(terminator, i + 2 + terminator.length)
                    if (at < 0) {
                        sink.add(i, n, TokenKind.COMMENT)
                        return LineResult(
                            sink.build(),
                            carried(LexState.Mode.BLOCK_COMMENT, marker = terminator),
                        )
                    }
                    sink.add(i, at + terminator.length, TokenKind.COMMENT)
                    prevSignificant = terminator
                    i = at + terminator.length
                }
                luaLongBrackets && c == '[' &&
                    luaLongBracketTerminator(line, i) != null -> {
                    val terminator = luaLongBracketTerminator(line, i)!!
                    val at = line.indexOf(terminator, i + terminator.length)
                    if (at < 0) {
                        sink.add(i, n, TokenKind.STRING)
                        return LineResult(
                            sink.build(),
                            carried(LexState.Mode.TEXT_BLOCK, marker = terminator),
                        )
                    }
                    sink.add(i, at + terminator.length, TokenKind.STRING)
                    prevSignificant = "\""
                    i = at + terminator.length
                }
                backtickInfixOperators && c == '`' -> {
                    var j = i + 1
                    while (j < n && (line[j].isIdentPart() || line[j] == '.')) j++
                    if (j > i + 1 && j < n && line[j] == '`') {
                        sink.add(i, j + 1, TokenKind.OPERATOR)
                        prevSignificant = line.substring(i, j + 1)
                        i = j + 1
                    } else {
                        sink.add(i, i + 1, TokenKind.OPERATOR)
                        prevSignificant = "`"
                        i++
                    }
                }
                comment != null -> {
                    sink.add(i, n, TokenKind.COMMENT)
                    i = n
                }
                blockComments && line.startsWith(blockCommentStart, i) -> {
                    val close = scanBlockComment(line, i + blockCommentStart.length, 1)
                    sink.add(i, close.end, TokenKind.COMMENT)
                    i = close.end
                    if (close.depth > 0) {
                        return LineResult(
                            sink.build(),
                            carried(LexState.Mode.BLOCK_COMMENT, close.depth),
                        )
                    }
                    prevSignificant = blockCommentEnd
                }
                tripleStrings && (line.startsWith("\"\"\"", i) || line.startsWith("'''", i)) -> {
                    val terminator = line.substring(i, i + 3)
                    val at = line.indexOf(terminator, i + 3)
                    if (at < 0) {
                        sink.add(i, n, TokenKind.STRING)
                        return LineResult(
                            sink.build(),
                            carried(LexState.Mode.TEXT_BLOCK, marker = terminator),
                        )
                    }
                    sink.add(i, at + 3, TokenKind.STRING)
                    i = at + 3
                    prevSignificant = "\""
                }
                rustRawStrings && c == 'r' && i + 1 < n &&
                    (line[i + 1] == '"' || line[i + 1] == '#') -> {
                    var hashes = 0
                    var j = i + 1
                    while (j < n && line[j] == '#') { hashes++; j++ }
                    if (j < n && line[j] == '"') {
                        val terminator = "\"" + "#".repeat(hashes)
                        val at = line.indexOf(terminator, j + 1)
                        if (at < 0) {
                            sink.add(i, n, TokenKind.STRING)
                            return LineResult(
                                sink.build(),
                                carried(LexState.Mode.RAW_STRING, marker = terminator),
                            )
                        }
                        sink.add(i, at + terminator.length, TokenKind.STRING)
                        i = at + terminator.length
                        prevSignificant = "\""
                    } else {
                        val (next, word) = lexIdent(line, i, sink, prevSignificant, params.inParams)
                        params.word(word)
                        prevSignificant = word
                        i = next
                    }
                }
                goRawStrings && c == '`' -> {
                    val at = line.indexOf('`', i + 1)
                    if (at < 0) {
                        sink.add(i, n, TokenKind.STRING)
                        return LineResult(
                            sink.build(),
                            carried(LexState.Mode.RAW_STRING, marker = "`"),
                        )
                    }
                    sink.add(i, at + 1, TokenKind.STRING)
                    i = at + 1
                    prevSignificant = "\""
                }
                templateLiterals && c == '`' -> {
                    val end = lexTemplate(line, i, sink)
                    if (end < 0) {
                        return LineResult(
                            sink.build(),
                            carried(LexState.Mode.TEXT_BLOCK, marker = "`"),
                        )
                    }
                    i = end
                    prevSignificant = "\""
                }
                stringPrefixes && c in "rbfuRBFU" && i + 1 < n &&
                    (line[i + 1] == '"' || line[i + 1] == '\'') &&
                    (prevSignificant.isEmpty() || prevSignificant in OPERATOR_PREV) -> {
                    // Python r/b/f/u prefix glued to the quote.
                    val isFString = c == 'f' || c == 'F'
                    i = lexQuoted(line, i + 1, line[i + 1], sink, prefixStart = i, fString = isFString)
                    prevSignificant = "\""
                }
                c == '"' || c == '\'' -> {
                    if (lifetimes && c == '\'' && i + 1 < n && line[i + 1].isIdentStart() &&
                        (i + 2 >= n || line[i + 2] != '\'')
                    ) {
                        var j = i + 1
                        while (j < n && line[j].isIdentPart()) j++
                        sink.add(i, j, TokenKind.ANNOTATION)
                        prevSignificant = line.substring(i, j)
                        i = j
                    } else if (primeIdentifiers && c == '\'') {
                        val end = charLiteralEnd(line, i)
                        if (end > 0) {
                            sink.add(i, end, TokenKind.STRING)
                            prevSignificant = "\""
                            i = end
                        } else {
                            // Promoted constructor / kind tick: `'True`.
                            sink.add(i, i + 1, TokenKind.OPERATOR)
                            prevSignificant = "'"
                            i++
                        }
                    } else {
                        i = lexQuoted(line, i, c, sink, fString = hashInterpolation && c == '"')
                        prevSignificant = "\""
                    }
                }
                regexLiterals && c == '/' && i + 1 < n && line[i + 1] != '/' &&
                    line[i + 1] != '*' && prevSignificant in REGEX_PREV -> {
                    var j = i + 1
                    var inClass = false
                    while (j < n) {
                        when {
                            line[j] == '\\' -> j += 2
                            line[j] == '[' -> { inClass = true; j++ }
                            line[j] == ']' -> { inClass = false; j++ }
                            line[j] == '/' && !inClass -> break
                            else -> j++
                        }
                    }
                    if (j < n && line[j] == '/') {
                        j++
                        while (j < n && line[j].isLetter()) j++
                        sink.add(i, j, TokenKind.STRING)
                        prevSignificant = "\""
                        i = j
                    } else {
                        sink.add(i, i + 1, TokenKind.OPERATOR)
                        prevSignificant = "/"
                        i++
                    }
                }
                shellVariables && c == '$' && i + 1 < n &&
                    (line[i + 1].isIdentStart() || line[i + 1] in "{(@#?$!-*0123456789") -> {
                    var j = i + 1
                    if (line[j] == '{') {
                        while (j < n && line[j] != '}') j++
                        j = minOf(j + 1, n)
                    } else if (line[j] == '(') {
                        sink.add(i, i + 2, TokenKind.OPERATOR)
                        prevSignificant = "$("
                        i += 2
                        continue
                    } else {
                        while (j < n && line[j].isIdentPart()) j++
                        if (j == i + 1) j = i + 2
                    }
                    sink.add(i, j, TokenKind.PROPERTY)
                    prevSignificant = line.substring(i, j)
                    i = j
                }
                rubySymbols && c == '@' && i + 1 < n &&
                    (line[i + 1].isIdentStart() || line[i + 1] == '@') -> {
                    var j = i + 1
                    if (line[j] == '@') j++
                    while (j < n && line[j].isIdentPart()) j++
                    sink.add(i, j, TokenKind.PROPERTY)
                    prevSignificant = line.substring(i, j)
                    i = j
                }
                rubySymbols && c == ':' && i + 1 < n && line[i + 1].isIdentStart() &&
                    prevSignificant !in SYMBOL_BLOCK_PREV -> {
                    var j = i + 1
                    while (j < n && line[j].isIdentPart()) j++
                    if (j < n && line[j] in "?!") j++
                    sink.add(i, j, TokenKind.CONSTANT)
                    prevSignificant = line.substring(i, j)
                    i = j
                }
                c == '@' && i + 1 < n && line[i + 1].isIdentStart() -> {
                    var j = i + 1
                    while (j < n && (line[j].isIdentPart() || line[j] == '.')) j++
                    sink.add(i, j, TokenKind.ANNOTATION)
                    prevSignificant = line.substring(i, j)
                    i = j
                }
                c == '#' && macros && i + 1 < n && line[i + 1] == '[' -> {
                    sink.add(i, i + 1, TokenKind.ANNOTATION)
                    prevSignificant = "#"
                    i++
                }
                c.isDigit() || (c == '.' && i + 1 < n && line[i + 1].isDigit()) -> {
                    var j = i
                    when {
                        line.startsWith("0x", j, ignoreCase = true) -> {
                            j += 2
                            while (j < n && (line[j].isDigit() || line[j] in 'a'..'f' ||
                                    line[j] in 'A'..'F' || line[j] == '_')
                            ) j++
                        }
                        line.startsWith("0b", j, ignoreCase = true) -> {
                            j += 2
                            while (j < n && (line[j] == '0' || line[j] == '1' || line[j] == '_')) j++
                        }
                        line.startsWith("0o", j, ignoreCase = true) -> {
                            j += 2
                            while (j < n && (line[j] in '0'..'7' || line[j] == '_')) j++
                        }
                        else -> {
                            while (j < n && (line[j].isDigit() || line[j] == '_' ||
                                    (line[j] == '.' && j + 1 < n && line[j + 1].isDigit()) ||
                                    line[j] == 'e' || line[j] == 'E' ||
                                    ((line[j] == '+' || line[j] == '-') && j > i &&
                                        (line[j - 1] == 'e' || line[j - 1] == 'E')))
                            ) j++
                        }
                    }
                    while (j < n && (line[j].isLetter() || line[j] == '_')) j++
                    sink.add(i, j, TokenKind.NUMBER)
                    prevSignificant = "0"
                    i = j
                }
                c.isIdentStart() -> {
                    val (next, word) = lexIdent(line, i, sink, prevSignificant, params.inParams)
                    params.word(word)
                    prevSignificant = word
                    i = next
                }
                luaLongBrackets && c == '.' && i + 1 < n && line[i + 1] == '.' -> {
                    val len = if (i + 2 < n && line[i + 2] == '.') 3 else 2
                    sink.add(i, i + len, TokenKind.OPERATOR)
                    prevSignificant = line.substring(i, i + len)
                    i += len
                }
                c in "{}()[];,." -> {
                    sink.add(i, i + 1, TokenKind.PUNCTUATION)
                    params.punct(c)
                    prevSignificant = c.toString()
                    i++
                }
                else -> {
                    var j = i
                    while (j < n && line[j] in "+-*/%=<>!&|^~?:#$\\") j++
                    if (j == i) j = i + 1
                    sink.add(i, j, TokenKind.OPERATOR)
                    prevSignificant = line.substring(i, j)
                    i = j
                }
            }
        }
        return LineResult(
            sink.build(),
            if (pendingHeredocs.isEmpty()) {
                carried()
            } else {
                carried(LexState.Mode.HEREDOC, marker = Heredoc.encodeAll(pendingHeredocs))
            },
        )
    }

    /**
     * Heredoc opener at [start] (`<<EOF`, `<<-'EOF'`, `<<~SQL`,
     * `<<<EOT`, `<<<'EOT'`), or null when `<<` is a shift/append
     * operator here. Returns end index + queued body. Shell shift
     * inside `((...))`/`$((...))` and Ruby `arr << item` / `1 << 2`
     * (spaced or after a value) are not openers.
     */
    private fun parseHeredocOpener(
        line: String,
        start: Int,
        prevSignificant: String,
    ): Pair<Int, Heredoc>? {
        val style = heredocStyle ?: return null
        var i = start + 2
        if (style == HeredocStyle.PHP) {
            if (i >= line.length || line[i] != '<') return null
            i++
        } else if (i < line.length && line[i] == '<') {
            return null // <<< herestring (shell) / shift chain
        }
        var strip = 0
        if (style != HeredocStyle.PHP && i < line.length && (line[i] == '-' || line[i] == '~')) {
            if (line[i] == '~' && style != HeredocStyle.RUBY) return null
            strip = if (line[i] == '~') 2 else 1
            i++
        }
        if (style == HeredocStyle.SHELL || style == HeredocStyle.PHP) {
            while (i < line.length && (line[i] == ' ' || line[i] == '\t')) i++
        }
        var expand = true
        var quote: Char? = null
        if (i < line.length && (line[i] == '\'' || line[i] == '"' || line[i] == '`')) {
            quote = line[i]
            if (quote == '\'') expand = false
            i++
        } else if (style == HeredocStyle.SHELL && i < line.length && line[i] == '\\') {
            expand = false
            i++
        }
        if (i >= line.length || !(line[i].isLetter() || line[i] == '_')) return null
        var j = i
        while (j < line.length && (line[j].isLetterOrDigit() || line[j] == '_')) j++
        val delimiter = line.substring(i, j)
        if (quote != null) {
            if (j >= line.length || line[j] != quote) return null
            j++
        }
        when (style) {
            HeredocStyle.SHELL -> {
                // Arithmetic shift: (( a << b )) / $((1 << 2)).
                val prefix = line.substring(0, start)
                if (prefix.lastIndexOf("((") > prefix.lastIndexOf("))")) return null
                if (prevSignificant == "0") return null
            }
            HeredocStyle.RUBY -> {
                // Plain << after a value is append/shift; <<~/<<- is
                // always a heredoc. Opener must be glued to delimiter.
                if (strip == 0 && prevSignificant !in HEREDOC_PREV) return null
            }
            HeredocStyle.PHP -> Unit
        }
        if (style == HeredocStyle.PHP) strip = 2 // PHP 7.3+ indented closing marker
        return j to Heredoc(delimiter, strip, expand)
    }

    /** End index of the terminator on [line], or -1 for a body line. */
    private fun heredocTerminatorEnd(line: String, heredoc: Heredoc): Int {
        val trimmed = line.trimEnd('\r')
        val candidate = when (heredoc.strip) {
            1 -> trimmed.trimStart('\t')
            2 -> trimmed.trimStart()
            else -> trimmed
        }
        if (!candidate.startsWith(heredoc.delimiter)) return -1
        val rest = candidate.substring(heredoc.delimiter.length)
        val restOk = rest.isBlank() ||
            (heredocStyle == HeredocStyle.PHP && rest.first() in ";),].:")
        if (!restOk) return -1
        return trimmed.length - rest.length
    }

    /** Heredoc body line: string, with expansions split out when unquoted. */
    private fun lexHeredocBody(line: String, sink: SpanSink, expand: Boolean) {
        if (!expand) {
            sink.add(0, line.length, TokenKind.STRING)
            return
        }
        var i = 0
        var segment = 0
        while (i < line.length) {
            val c = line[i]
            val isExpansion = (c == '$' && i + 1 < line.length &&
                (line[i + 1].isIdentStart() || line[i + 1] in "{(")) ||
                (hashInterpolation && c == '#' && i + 1 < line.length && line[i + 1] == '{')
            if (c == '\\' && i + 1 < line.length) {
                i += 2
                continue
            }
            if (!isExpansion) {
                i++
                continue
            }
            sink.add(segment, i, TokenKind.STRING)
            var j = i + 2
            when {
                line[i + 1] == '{' || line[i + 1] == '(' -> {
                    val close = if (line[i + 1] == '{') '}' else ')'
                    var depth = 1
                    while (j < line.length && depth > 0) {
                        if (line[j] == line[i + 1]) depth++
                        if (line[j] == close) depth--
                        j++
                    }
                }
                else -> while (j < line.length && line[j].isIdentPart()) j++
            }
            sink.add(i, j, TokenKind.PROPERTY)
            i = j
            segment = i
        }
        sink.add(segment, line.length, TokenKind.STRING)
    }

    /**
     * Terminator of a Lua long bracket opening at [start] (`[[`,
     * `[==[`), or null when [start] is not a long-bracket opener.
     * The terminator has the same length as the opener.
     */
    private fun luaLongBracketTerminator(line: String, start: Int): String? {
        if (start >= line.length || line[start] != '[') return null
        var j = start + 1
        while (j < line.length && line[j] == '=') j++
        if (j >= line.length || line[j] != '[') return null
        return "]" + "=".repeat(j - start - 1) + "]"
    }

    /**
     * End index of a Haskell char literal at [start] (`'a'`,
     * `'\\n'`, `'\\x41'`), or -1 when the tick is not a literal.
     */
    private fun charLiteralEnd(line: String, start: Int): Int {
        val i = start + 1
        if (i >= line.length) return -1
        if (line[i] == '\\') {
            var j = i + 1
            while (j < line.length && j < i + 12) {
                when {
                    line[j] == '\\' -> j += 2
                    line[j] == '\'' -> return j + 1
                    else -> j++
                }
            }
            return -1
        }
        return if (line[i] != '\'' && i + 1 < line.length && line[i + 1] == '\'') i + 2 else -1
    }

    private data class CommentClose(val end: Int, val depth: Int)

    private fun scanBlockComment(line: String, from: Int, startDepth: Int): CommentClose {
        var depth = startDepth
        var i = from
        while (i < line.length) {
            when {
                line.startsWith(blockCommentStart, i) -> {
                    if (nestedBlockComments) depth++
                    i += blockCommentStart.length
                }
                line.startsWith(blockCommentEnd, i) -> {
                    depth--
                    i += blockCommentEnd.length
                    if (depth == 0) return CommentClose(i, 0)
                }
                else -> i++
            }
        }
        return CommentClose(line.length, depth)
    }

    /**
     * Quoted string/char on one line. Python f-strings split `{...}`
     * interpolations and lex them as code, like Kotlin templates.
     */
    private fun lexQuoted(
        line: String,
        start: Int,
        quote: Char,
        sink: SpanSink,
        prefixStart: Int = start,
        fString: Boolean = false,
    ): Int {
        var i = start + 1
        var segmentStart = prefixStart
        while (i < line.length) {
            val c = line[i]
            when {
                c == '\\' && !shellVariables -> i += 2
                c == '\\' && quote == '"' -> i += 2
                fString && ((c == '{' && !hashInterpolation) ||
                    (hashInterpolation && c == '#' && i + 1 < line.length && line[i + 1] == '{')) &&
                    i + 1 < line.length && line[i + 1] != '{' -> {
                    val brace = if (hashInterpolation) i + 1 else i
                    sink.add(segmentStart, i, TokenKind.STRING)
                    sink.add(i, brace + 1, TokenKind.OPERATOR)
                    var depth = 1
                    var j = brace + 1
                    while (j < line.length && depth > 0) {
                        if (line[j] == '{') depth++
                        if (line[j] == '}') depth--
                        j++
                    }
                    val inner = lex(line.substring(brace + 1, maxOf(brace + 1, j - 1)), 0, LexState.Initial)
                    for (span in inner.spans) {
                        sink.add(span.start + brace + 1, span.end + brace + 1, span.kind)
                    }
                    if (j - 1 > i) sink.add(j - 1, j, TokenKind.OPERATOR)
                    i = j
                    segmentStart = i
                }
                shellVariables && quote == '"' && c == '$' && i + 1 < line.length &&
                    (line[i + 1].isIdentStart() || line[i + 1] == '{') -> {
                    sink.add(segmentStart, i, TokenKind.STRING)
                    var j = i + 1
                    if (line[j] == '{') {
                        while (j < line.length && line[j] != '}') j++
                        j = minOf(j + 1, line.length)
                    } else {
                        while (j < line.length && line[j].isIdentPart()) j++
                    }
                    sink.add(i, j, TokenKind.PROPERTY)
                    i = j
                    segmentStart = i
                }
                c == quote -> {
                    sink.add(segmentStart, i + 1, TokenKind.STRING)
                    return i + 1
                }
                else -> i++
            }
        }
        sink.add(segmentStart, line.length, TokenKind.STRING)
        return line.length
    }

    /**
     * JS/TS template literal starting at [start] (a backtick).
     * `${...}` interpolations lex as code on the same line. Returns
     * the end index, or -1 when the template continues on the next
     * line (spans for this line are already emitted).
     */
    private fun lexTemplate(line: String, start: Int, sink: SpanSink): Int {
        var i = start + 1
        var segmentStart = start
        while (i < line.length) {
            when {
                line[i] == '\\' -> i += 2
                line.startsWith("\${", i) -> {
                    sink.add(segmentStart, i, TokenKind.STRING)
                    sink.add(i, i + 2, TokenKind.OPERATOR)
                    var depth = 1
                    var j = i + 2
                    while (j < line.length && depth > 0) {
                        if (line[j] == '{') depth++
                        if (line[j] == '}') depth--
                        j++
                    }
                    if (depth > 0) {
                        sink.add(i + 2, line.length, TokenKind.PLAIN)
                        return -1
                    }
                    val inner = lex(line.substring(i + 2, j - 1), 0, LexState.Initial)
                    for (span in inner.spans) {
                        sink.add(span.start + i + 2, span.end + i + 2, span.kind)
                    }
                    sink.add(j - 1, j, TokenKind.OPERATOR)
                    i = j
                    segmentStart = i
                }
                line[i] == '`' -> {
                    sink.add(segmentStart, i + 1, TokenKind.STRING)
                    return i + 1
                }
                else -> i++
            }
        }
        sink.add(segmentStart, line.length, TokenKind.STRING)
        return -1
    }

    /** Identifier classification by set membership and local context. */
    private fun lexIdent(
        line: String,
        start: Int,
        sink: SpanSink,
        prevSignificant: String,
        inParams: Boolean = false,
    ): Pair<Int, String> {
        var j = start
        while (j < line.length &&
            (line[j].isIdentPart() || (primeIdentifiers && line[j] == '\''))
        ) j++
        val word = line.substring(start, j)
        val lookup = if (caseInsensitiveKeywords) word.lowercase() else word
        var k = j
        while (k < line.length && line[k].isWhitespace()) k++
        val next = if (k < line.length) line[k] else ' '
        val kind = when {
            lookup in keywords -> TokenKind.KEYWORD
            word in constants || lookup in constants -> TokenKind.CONSTANT
            word in primitiveTypes || lookup in primitiveTypes -> TokenKind.TYPE
            word in builtinFunctions -> TokenKind.FUNCTION
            word.length > 1 && word.all { it.isUpperCase() || it.isDigit() || it == '_' } ->
                TokenKind.CONSTANT
            prevSignificant == "." && next == '(' -> TokenKind.FUNCTION
            prevSignificant == "." -> TokenKind.PROPERTY
            macros && next == '!' && k + 1 < line.length && line[k + 1] in "([{" ->
                TokenKind.FUNCTION
            next == '(' -> TokenKind.FUNCTION
            word.first().isUpperCase() -> TokenKind.TYPE
            prevSignificant in DECLARERS -> TokenKind.FUNCTION
            prevSignificant in VARIABLE_DECLARERS && inParams -> TokenKind.PARAMETER
            prevSignificant in VARIABLE_DECLARERS -> TokenKind.VARIABLE
            (prevSignificant == "(" || prevSignificant == ",") &&
                (inParams || isParameterContext(line, start)) -> TokenKind.PARAMETER
            // First token of a continuation line inside the list:
            // parameter shape only, never a bare expression.
            prevSignificant.isEmpty() && inParams && next in ":,=)" -> TokenKind.PARAMETER
            else -> TokenKind.VARIABLE
        }
        sink.add(start, j, kind)
        return j to word
    }

    companion object {
        private val VARIABLE_DECLARERS = setOf("val", "var", "let", "const")
        private val DECLARERS = setOf(
            "fun", "fn", "func", "def", "class", "interface", "function",
            "struct", "enum", "trait", "impl", "type", "table",
        )
        private val OPERATOR_PREV = setOf(
            "(", "[", "{", ",", ";", ":", "=", "==", "!=", "+", "-", "*", "/",
            "return", "yield", "case",
        )
        private val HEREDOC_PREV = setOf(
            "", "(", "[", "{", ",", ";", ":", "=", "==", "!=", "+", "-", "*", "/",
            "return", "yield", "case", "puts", "print", "p",
        )
        private val SYMBOL_BLOCK_PREV = setOf(")", "]", "}", "\"", "0")
        private val REGEX_PREV = setOf(
            "", "(", "[", "{", ",", ";", ":", "=", "==", "!=", "===", "!==",
            "+", "-", "*", "/", "%", "&&", "||", "!", "?", "=>", "return",
            "case", "typeof", "in", "of",
        )

        private val jsKeywords = setOf(
            "async", "await", "break", "case", "catch", "class", "const",
            "continue", "debugger", "default", "delete", "do", "else",
            "export", "extends", "finally", "for", "from", "function",
            "get", "if", "import", "in", "instanceof", "let", "new", "of",
            "return", "set", "static", "super", "switch", "this", "throw",
            "try", "typeof", "var", "void", "while", "yield",
        )
        private val jsConstants = setOf(
            "true", "false", "null", "undefined", "NaN", "Infinity", "globalThis",
        )
        private val jsTypes = setOf(
            "String", "Number", "Boolean", "Array", "Object", "Promise",
            "Map", "Set", "Symbol", "BigInt", "Error", "Date", "RegExp",
        )

        val javascript: ScriptLexer = ScriptLexer(
            keywords = jsKeywords,
            constants = jsConstants,
            primitiveTypes = jsTypes,
            lineComments = listOf("//"),
            blockComments = true,
            templateLiterals = true,
            regexLiterals = true,
        )

        val typescript: ScriptLexer = ScriptLexer(
            keywords = jsKeywords + setOf(
                "abstract", "as", "declare", "enum", "implements",
                "interface", "is", "keyof", "namespace", "private",
                "protected", "public", "readonly", "satisfies", "type",
            ),
            constants = jsConstants,
            primitiveTypes = jsTypes + setOf(
                "string", "number", "boolean", "any", "unknown", "never",
                "void", "object", "symbol", "bigint", "Record", "Partial",
                "Readonly", "Pick", "Omit", "ArrayLike",
            ),
            lineComments = listOf("//"),
            blockComments = true,
            templateLiterals = true,
            regexLiterals = true,
        )

        val python: ScriptLexer = ScriptLexer(
            keywords = setOf(
                "and", "as", "assert", "async", "await", "break", "class",
                "continue", "def", "del", "elif", "else", "except",
                "finally", "for", "from", "global", "if", "import", "in",
                "is", "lambda", "nonlocal", "not", "or", "pass", "raise",
                "return", "try", "while", "with", "yield", "match", "case",
            ),
            constants = setOf("True", "False", "None", "Ellipsis", "NotImplemented"),
            primitiveTypes = setOf(
                "int", "float", "str", "bool", "bytes", "bytearray", "list",
                "dict", "set", "frozenset", "tuple", "object", "type",
            ),
            lineComments = listOf("#"),
            tripleStrings = true,
            stringPrefixes = true,
        )

        val rust: ScriptLexer = ScriptLexer(
            keywords = setOf(
                "as", "async", "await", "break", "const", "continue",
                "crate", "dyn", "else", "enum", "extern", "fn", "for",
                "if", "impl", "in", "let", "loop", "match", "mod", "move",
                "mut", "pub", "ref", "return", "self", "Self", "static",
                "struct", "super", "trait", "type", "unsafe", "use",
                "where", "while",
            ),
            constants = setOf("true", "false", "None", "Some", "Ok", "Err"),
            primitiveTypes = setOf(
                "bool", "char", "str", "String", "i8", "i16", "i32", "i64",
                "i128", "isize", "u8", "u16", "u32", "u64", "u128", "usize",
                "f32", "f64", "Vec", "Option", "Result", "Box", "Self",
            ),
            lineComments = listOf("//"),
            blockComments = true,
            nestedBlockComments = true,
            rustRawStrings = true,
            lifetimes = true,
            macros = true,
        )

        val go: ScriptLexer = ScriptLexer(
            keywords = setOf(
                "break", "case", "chan", "const", "continue", "default",
                "defer", "else", "fallthrough", "for", "func", "go",
                "goto", "if", "import", "interface", "map", "package",
                "range", "return", "select", "struct", "switch", "type",
                "var",
            ),
            constants = setOf("true", "false", "nil", "iota"),
            primitiveTypes = setOf(
                "bool", "byte", "rune", "string", "int", "int8", "int16",
                "int32", "int64", "uint", "uint8", "uint16", "uint32",
                "uint64", "uintptr", "float32", "float64", "complex64",
                "complex128", "error", "any",
            ),
            lineComments = listOf("//"),
            blockComments = true,
            goRawStrings = true,
        )

        val shell: ScriptLexer = ScriptLexer(
            keywords = setOf(
                "if", "then", "else", "elif", "fi", "for", "while",
                "until", "do", "done", "case", "esac", "function", "in",
                "select", "time", "coproc", "echo", "printf", "read",
                "cd", "pwd", "export", "local", "readonly", "declare",
                "typeset", "return", "exit", "shift", "set", "unset",
                "source", "test", "eval", "exec", "trap", "wait", "jobs",
                "fg", "bg", "kill", "alias", "unalias", "let",
            ),
            constants = setOf("true", "false"),
            primitiveTypes = emptySet(),
            lineComments = listOf("#"),
            shellVariables = true,
            hashCommentNeedsBoundary = true,
            heredocStyle = HeredocStyle.SHELL,
        )

        val sql: ScriptLexer = ScriptLexer(
            keywords = setOf(
                "select", "from", "where", "insert", "into", "values",
                "update", "set", "delete", "create", "table", "index",
                "view", "drop", "alter", "add", "column", "primary",
                "key", "foreign", "references", "not", "null", "unique",
                "check", "default", "join", "inner", "left", "right",
                "full", "outer", "cross", "on", "group", "by", "order",
                "having", "limit", "offset", "union", "all", "distinct",
                "as", "and", "or", "in", "is", "like", "between",
                "exists", "case", "when", "then", "else", "end",
                "begin", "commit", "rollback", "transaction", "with",
                "returning", "conflict", "do", "nothing", "asc", "desc",
            ),
            constants = setOf("true", "false", "null"),
            primitiveTypes = setOf(
                "int", "integer", "bigint", "smallint", "serial", "text",
                "varchar", "char", "boolean", "bool", "date", "time",
                "timestamp", "timestamptz", "numeric", "decimal", "real",
                "double", "precision", "blob", "json", "jsonb", "uuid",
            ),
            lineComments = listOf("--"),
            blockComments = true,
            caseInsensitiveKeywords = true,
        )
        val php: ScriptLexer = ScriptLexer(
            keywords = setOf(
                "abstract", "and", "array", "as", "break", "callable", "case",
                "catch", "class", "clone", "const", "continue", "declare",
                "default", "do", "echo", "else", "elseif", "empty", "enddeclare",
                "endfor", "endforeach", "endif", "endswitch", "endwhile",
                "extends", "final", "finally", "fn", "for", "foreach", "function",
                "global", "goto", "if", "implements", "include", "include_once",
                "instanceof", "insteadof", "interface", "isset", "list", "match",
                "namespace", "new", "or", "print", "private", "protected",
                "public", "readonly", "require", "require_once", "return",
                "static", "switch", "throw", "try", "unset", "use", "var",
                "while", "xor", "yield", "enum", "extends", "implements",
            ),
            constants = setOf("true", "false", "null", "TRUE", "FALSE", "NULL"),
            primitiveTypes = setOf(
                "int", "float", "string", "bool", "array", "object", "mixed",
                "void", "iterable", "callable", "never", "self", "parent",
            ),
            lineComments = listOf("//", "#"),
            blockComments = true,
            shellVariables = true,
            heredocStyle = HeredocStyle.PHP,
            phpTags = true,
        )

        val ruby: ScriptLexer = ScriptLexer(
            keywords = setOf(
                "alias", "and", "begin", "break", "case", "class", "def",
                "defined?", "do", "else", "elsif", "end", "ensure", "for", "if",
                "in", "module", "next", "not", "or", "redo", "rescue", "retry",
                "return", "self", "super", "then", "undef", "unless", "until",
                "when", "while", "yield", "require", "require_relative",
                "include", "extend", "attr_accessor", "attr_reader",
                "attr_writer", "puts", "print", "p", "raise", "lambda", "proc",
                "private", "protected", "public",
            ),
            constants = setOf("true", "false", "nil", "__FILE__", "__LINE__", "__dir__"),
            primitiveTypes = setOf(
                "String", "Integer", "Float", "Array", "Hash", "Symbol",
                "Numeric", "Object", "Class", "Module", "Exception",
            ),
            lineComments = listOf("#"),
            shellVariables = true,
            hashCommentNeedsBoundary = true,
            heredocStyle = HeredocStyle.RUBY,
            rubySymbols = true,
            hashInterpolation = true,
        )

        val lua: ScriptLexer = ScriptLexer(
            keywords = setOf(
                "and", "break", "do", "else", "elseif", "end", "for",
                "function", "goto", "if", "in", "local", "not", "or",
                "repeat", "return", "then", "until", "while",
            ),
            constants = setOf("true", "false", "nil", "_G", "_VERSION"),
            primitiveTypes = setOf(
                "string", "table", "math", "io", "os", "coroutine",
                "utf8", "package", "debug",
            ),
            lineComments = listOf("--"),
            luaLongBrackets = true,
        )

        val haskell: ScriptLexer = ScriptLexer(
            keywords = setOf(
                "as", "case", "class", "data", "default", "deriving",
                "do", "else", "family", "foreign", "forall", "hiding",
                "if", "import", "in", "infix", "infixl", "infixr",
                "instance", "let", "mdo", "module", "newtype", "of",
                "pattern", "proc", "qualified", "rec", "role", "then",
                "type", "where",
            ),
            constants = setOf("True", "False", "Nothing", "Just", "Left", "Right"),
            primitiveTypes = setOf(
                "Int", "Integer", "Word", "Float", "Double", "Rational",
                "Bool", "Char", "String", "IO", "Maybe", "Either",
                "Ordering", "Show", "Read", "Eq", "Ord", "Enum",
                "Bounded", "Num", "Integral", "Fractional", "Floating",
                "Real", "Functor", "Applicative", "Monad", "Monoid",
                "Semigroup", "Foldable", "Traversable", "Alternative",
                "Text", "ByteString", "Vector", "Map", "Set", "Seq",
            ),
            lineComments = listOf("--"),
            blockComments = true,
            nestedBlockComments = true,
            blockCommentStart = "{-",
            blockCommentEnd = "-}",
            dashCommentOperatorGuard = true,
            primeIdentifiers = true,
            backtickInfixOperators = true,
            pragmaComments = true,
            builtinFunctions = setOf(
                "print", "putStr", "putStrLn", "putChar", "getLine",
                "readFile", "writeFile", "show", "read", "error",
                "undefined", "return", "pure", "map", "filter", "foldr",
                "foldl", "length", "head", "tail", "reverse", "concat",
            ),
        )
    }
}
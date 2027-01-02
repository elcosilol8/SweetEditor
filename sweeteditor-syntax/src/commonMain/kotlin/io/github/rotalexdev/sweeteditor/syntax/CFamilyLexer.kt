package io.github.rotalexdev.sweeteditor.syntax

import io.github.rotalexdev.sweeteditor.core.TokenKind

/**
 * Lexer for the C-family languages (Kotlin, Java, C, C++, Swift,
 * Dart, Scala, Groovy): one state
 * machine, per-language keyword/constant sets and feature flags.
 * Handles line/block comments (nested in Kotlin), strings with
 * escapes and `${}` templates (Kotlin), raw strings (`"""` Kotlin,
 * text blocks Java, `R"delim()"` C++), char literals, numbers with
 * suffixes/hex/binary, annotations/decorators, preprocessor lines
 * (C/C++), types (capitalized or known primitives), function calls
 * and declarations, properties after `.`, and constants
 * (ALL_CAPS / true/false/null family).
 */
internal class CFamilyLexer private constructor(
    private val keywords: Set<String>,
    private val constants: Set<String>,
    private val primitiveTypes: Set<String>,
    private val nestedBlockComments: Boolean,
    private val rawTripleQuote: Boolean,
    private val cppRawString: Boolean,
    private val preprocessor: Boolean,
    private val stringTemplates: Boolean,
    private val annotations: Boolean,
    private val rawTripleSingleQuote: Boolean = false,
    private val templatesAnyQuote: Boolean = false,
    private val swiftInterpolation: Boolean = false,
    private val tripleQuoteTemplates: Boolean = false,
    private val stringInterpolatorPrefixes: Set<String> = emptySet(),
    private val symbolLiterals: Boolean = false,
    private val backtickIdentifiers: Boolean = false,
    private val slashyStrings: Boolean = false,
    private val templatePropertyChains: Boolean = false,
    private val builtinFunctions: Set<String> = emptySet(),
) : LineLexer {

    override fun lex(line: String, lineIndex: Int, start: LexState): LineResult {
        val sink = SpanSink(lineIndex)
        var state = start
        var i = 0
        val n = line.length
        val params = ParamTracker(start.paramDepth)
        fun carried(
            mode: LexState.Mode = LexState.Mode.NORMAL,
            depth: Int = 0,
            marker: String = "",
        ): LexState = LexState(mode, depth, marker, paramDepth = params.depth)

        // Cross-line modes first: consume until the mode closes.
        when (state.mode) {
            LexState.Mode.BLOCK_COMMENT -> {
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
            LexState.Mode.RAW_STRING, LexState.Mode.TEXT_BLOCK -> {
                val terminator = if (state.mode == LexState.Mode.RAW_STRING) {
                    ")" + state.marker + "\""
                } else if (state.marker.isNotEmpty()) {
                    state.marker
                } else {
                    "\"\"\""
                }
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

        // Preprocessor: whole directive line, with the directive name
        // and angle-bracket include path emphasized.
        if (preprocessor) {
            val trimmed = line.trimStart()
            if (trimmed.startsWith("#")) {
                val hash = line.indexOf('#')
                sink.add(hash, n, TokenKind.PREPROCESSOR)
                return LineResult(sink.build(), carried())
            }
        }

        var prevSignificant = ""
        while (i < n) {
            val c = line[i]
            when {
                c.isWhitespace() -> i++
                line.startsWith("//", i) -> {
                    sink.add(i, n, TokenKind.COMMENT)
                    i = n
                }
                line.startsWith("/*", i) -> {
                    val close = scanBlockComment(line, i + 2, 1)
                    sink.add(i, close.end, TokenKind.COMMENT)
                    i = close.end
                    if (close.depth > 0) {
                        return LineResult(
                            sink.build(),
                            carried(LexState.Mode.BLOCK_COMMENT, close.depth),
                        )
                    }
                }
                slashyStrings && c == '$' && i + 1 < n && line[i + 1] == '/' -> {
                    val end = lexDelimitedTemplate(line, i, i + 2, "/$", sink, escapes = false)
                    if (end < 0) {
                        return LineResult(
                            sink.build(),
                            carried(LexState.Mode.TEXT_BLOCK, marker = "/$"),
                        )
                    }
                    i = end
                    prevSignificant = "\""
                }
                slashyStrings && c == '/' && prevSignificant in SLASHY_PREV -> {
                    val end = lexDelimitedTemplate(line, i, i + 1, "/", sink, escapes = true)
                    if (end < 0) {
                        return LineResult(
                            sink.build(),
                            carried(LexState.Mode.TEXT_BLOCK, marker = "/"),
                        )
                    }
                    i = end
                    prevSignificant = "\""
                }
                rawTripleSingleQuote && line.startsWith("'''", i) -> {
                    val at = line.indexOf("'''", i + 3)
                    if (at < 0) {
                        sink.add(i, n, TokenKind.STRING)
                        return LineResult(sink.build(), carried(LexState.Mode.TEXT_BLOCK, marker = "'''"))
                    }
                    sink.add(i, at + 3, TokenKind.STRING)
                    i = at + 3
                    prevSignificant = "\""
                }
                rawTripleQuote && line.startsWith("\"\"\"", i) -> {
                    if (tripleQuoteTemplates) {
                        // Groovy triple-double is a GString: split
                        // `${}`/`$name` like a double-quoted string.
                        val end = lexDelimitedTemplate(line, i, i + 3, "\"\"\"", sink, escapes = true)
                        if (end < 0) {
                            return LineResult(
                                sink.build(),
                                carried(LexState.Mode.TEXT_BLOCK, marker = "\"\"\""),
                            )
                        }
                        i = end
                    } else {
                        val at = line.indexOf("\"\"\"", i + 3)
                        if (at < 0) {
                            sink.add(i, n, TokenKind.STRING)
                            return LineResult(sink.build(), carried(LexState.Mode.TEXT_BLOCK))
                        }
                        sink.add(i, at + 3, TokenKind.STRING)
                        i = at + 3
                    }
                    prevSignificant = "\""
                }
                cppRawString && c == 'R' && i + 1 < n && line[i + 1] == '"' -> {
                    val paren = line.indexOf('(', i + 2)
                    val delim = if (paren > i + 1) line.substring(i + 2, paren) else null
                    if (delim != null && delim.length <= 16 && delim.none { it.isWhitespace() }) {
                        val terminator = ")" + delim + "\""
                        val at = line.indexOf(terminator, paren + 1)
                        if (at < 0) {
                            sink.add(i, n, TokenKind.STRING)
                            return LineResult(
                                sink.build(),
                                carried(LexState.Mode.RAW_STRING, marker = delim),
                            )
                        }
                        sink.add(i, at + terminator.length, TokenKind.STRING)
                        i = at + terminator.length
                    } else {
                        i = lexIdent(line, i, sink, prevSignificant, params.inParams)
                            .also { prevSignificant = it.second; params.word(it.second) }.first
                    }
                }
                stringInterpolatorPrefixes.isNotEmpty() && c.isLetter() &&
                    interpolatorEnd(line, i) != null -> {
                    val (quoteAt, prefix) = interpolatorEnd(line, i)!!
                    if (line.startsWith("\"\"\"", quoteAt)) {
                        val end = lexDelimitedTemplate(
                            line, i, quoteAt + 3, "\"\"\"", sink,
                            escapes = prefix != "raw",
                        )
                        if (end < 0) {
                            return LineResult(
                                sink.build(),
                                carried(LexState.Mode.TEXT_BLOCK, marker = "\"\"\""),
                            )
                        }
                        i = end
                    } else {
                        i = lexQuoted(
                            line, quoteAt, '"', sink,
                            prefixStart = i,
                            forceTemplates = true,
                            noEscapes = prefix == "raw",
                        )
                    }
                    prevSignificant = "\""
                }
                backtickIdentifiers && c == '`' -> {
                    val at = line.indexOf('`', i + 1)
                    if (at > i + 1) {
                        // Plain identifier (`type`): no span, and the
                        // word inside is never keyword-colored.
                        prevSignificant = line.substring(i + 1, at)
                        i = at + 1
                    } else {
                        sink.add(i, i + 1, TokenKind.OPERATOR)
                        prevSignificant = "`"
                        i++
                    }
                }
                c == '"' -> {
                    i = lexQuoted(line, i, '"', sink)
                    prevSignificant = "\""
                }
                c == '\'' -> {
                    val symbolEnd = if (symbolLiterals) symbolLiteralEnd(line, i) else -1
                    if (symbolEnd > 0) {
                        sink.add(i, symbolEnd, TokenKind.CONSTANT)
                        prevSignificant = "'"
                        i = symbolEnd
                    } else {
                        i = lexQuoted(line, i, '\'', sink)
                        prevSignificant = "'"
                    }
                }
                annotations && c == '@' && i + 1 < n && line[i + 1].isIdentStart() -> {
                    var j = i + 1
                    while (j < n && (line[j].isIdentPart() || line[j] == '.')) j++
                    sink.add(i, j, TokenKind.ANNOTATION)
                    prevSignificant = line.substring(i, j)
                    i = j
                }
                c.isDigit() || (c == '.' && i + 1 < n && line[i + 1].isDigit()) -> {
                    var j = i
                    if (line.startsWith("0x", j) || line.startsWith("0X", j)) {
                        j += 2
                        while (j < n && (line[j].isDigit() || line[j] in 'a'..'f' || line[j] in 'A'..'F' || line[j] == '_')) j++
                    } else if (line.startsWith("0b", j) || line.startsWith("0B", j)) {
                        j += 2
                        while (j < n && (line[j] == '0' || line[j] == '1' || line[j] == '_')) j++
                    } else {
                        while (j < n && (line[j].isDigit() || line[j] == '_' ||
                                (line[j] == '.' && j + 1 < n && line[j + 1].isDigit()) ||
                                line[j] == 'e' || line[j] == 'E' ||
                                ((line[j] == '+' || line[j] == '-') && j > i &&
                                    (line[j - 1] == 'e' || line[j - 1] == 'E')))
                        ) j++
                    }
                    while (j < n && line[j] in "fFlLuUdDgGiI") j++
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
                c in "{}()[];,." -> {
                    sink.add(i, i + 1, TokenKind.PUNCTUATION)
                    params.punct(c)
                    prevSignificant = c.toString()
                    i++
                }
                else -> {
                    var j = i
                    while (j < n && line[j] in "+-*/%=<>!&|^~?:#\\") j++
                    if (j == i) j = i + 1
                    sink.add(i, j, TokenKind.OPERATOR)
                    prevSignificant = line.substring(i, j)
                    i = j
                }
            }
        }
        return LineResult(sink.build(), carried())
    }

    private data class CommentClose(val end: Int, val depth: Int)

    private fun scanBlockComment(line: String, from: Int, startDepth: Int): CommentClose {
        var depth = startDepth
        var i = from
        while (i < line.length) {
            when {
                line.startsWith("/*", i) -> {
                    if (nestedBlockComments) depth++
                    i += 2
                }
                line.startsWith("*/", i) -> {
                    depth--
                    i += 2
                    if (depth == 0) return CommentClose(i, 0)
                }
                else -> i++
            }
        }
        return CommentClose(line.length, depth)
    }

    /**
     * Quoted string/char on one line; `${}` templates split spans.
     * [prefixStart] includes an interpolator prefix (`s"..."`) in the
     * string span; [forceTemplates] is for Scala interpolators, whose
     * plain strings do not interpolate; [noEscapes] is `raw"..."`.
     */
    private fun lexQuoted(
        line: String,
        start: Int,
        quote: Char,
        sink: SpanSink,
        prefixStart: Int = start,
        forceTemplates: Boolean = false,
        noEscapes: Boolean = false,
    ): Int {
        val templates = forceTemplates ||
            (stringTemplates && (quote == '"' || templatesAnyQuote))
        var i = start + 1
        var segmentStart = prefixStart
        while (i < line.length) {
            val c = line[i]
            when {
                c == '\\' && !noEscapes &&
                    !(swiftInterpolation && i + 1 < line.length && line[i + 1] == '(') -> i += 2
                templates && c == '$' &&
                    i + 1 < line.length && line[i + 1] == '{' -> {
                    sink.add(segmentStart, i, TokenKind.STRING)
                    sink.add(i, i + 2, TokenKind.OPERATOR)
                    var depth = 1
                    var j = i + 2
                    while (j < line.length && depth > 0) {
                        if (line[j] == '{') depth++
                        if (line[j] == '}') depth--
                        j++
                    }
                    // Template body lexed as code on the same line.
                    val innerText = line.substring(i + 2, maxOf(i + 2, j - 1))
                    val inner = lex(innerText, 0, LexState.Initial)
                    for (span in inner.spans) {
                        sink.add(span.start + i + 2, span.end + i + 2, span.kind)
                    }
                    // A bare interpolated name lexes PLAIN (no span);
                    // color it as a property so it reads as a value.
                    if (inner.spans.isEmpty() && innerText.isNotEmpty() &&
                        innerText.all { it.isIdentPart() }
                    ) {
                        sink.add(i + 2, j - 1, TokenKind.PROPERTY)
                    }
                    if (j - 1 > i + 1) sink.add(j - 1, j, TokenKind.OPERATOR)
                    i = j
                    segmentStart = i
                }
                templates && c == '$' &&
                    i + 1 < line.length && line[i + 1].isIdentStart() -> {
                    sink.add(segmentStart, i, TokenKind.STRING)
                    var j = i + 1
                    while (j < line.length && line[j].isIdentPart()) j++
                    if (templatePropertyChains) {
                        // Groovy GString: "$person.name" is one value.
                        while (j + 1 < line.length && line[j] == '.' &&
                            line[j + 1].isIdentStart()
                        ) {
                            j++
                            while (j < line.length && line[j].isIdentPart()) j++
                        }
                    }
                    sink.add(i, j, TokenKind.PROPERTY)
                    i = j
                    segmentStart = i
                }
                swiftInterpolation && c == '\\' && i + 1 < line.length && line[i + 1] == '(' -> {
                    sink.add(segmentStart, i, TokenKind.STRING)
                    sink.add(i, i + 2, TokenKind.OPERATOR)
                    var depth = 1
                    var j = i + 2
                    while (j < line.length && depth > 0) {
                        if (line[j] == '(') depth++
                        if (line[j] == ')') depth--
                        j++
                    }
                    val innerText = line.substring(i + 2, maxOf(i + 2, j - 1))
                    val inner = lex(innerText, 0, LexState.Initial)
                    for (span in inner.spans) {
                        sink.add(span.start + i + 2, span.end + i + 2, span.kind)
                    }
                    // A bare interpolated name lexes PLAIN (no span);
                    // color it as a property so it reads as a value.
                    if (inner.spans.isEmpty() && innerText.isNotEmpty() &&
                        innerText.all { it.isIdentPart() }
                    ) {
                        sink.add(i + 2, j - 1, TokenKind.PROPERTY)
                    }
                    if (j - 1 > i + 1) sink.add(j - 1, j, TokenKind.OPERATOR)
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
     * Quote index + prefix when an interpolator (`s"..."`, `f"..."`,
     * `raw"..."`) starts at [start], else null. The prefix must be
     * glued to the quote, as in Scala.
     */
    private fun interpolatorEnd(line: String, start: Int): Pair<Int, String>? {
        var j = start
        while (j < line.length && line[j].isIdentPart()) j++
        val word = line.substring(start, j)
        if (word !in stringInterpolatorPrefixes) return null
        if (j >= line.length || line[j] != '"') return null
        return j to word
    }

    /**
     * End index of a Scala symbol literal at [start] (`'name`), or
     * -1 when it is a char literal (`'a'`) instead.
     */
    private fun symbolLiteralEnd(line: String, start: Int): Int {
        var j = start + 1
        if (j >= line.length || !(line[j].isLetter() || line[j] == '_')) return -1
        while (j < line.length && line[j].isIdentPart()) j++
        return if (j < line.length && line[j] == '\'') -1 else j
    }

    /**
     * Delimited template string (Groovy triple-double/slashy/
     * dollar-slashy, Scala `s"""..."""`): `${}` and `$name` split
     * out as code, the rest is string. Returns the end index, or -1
     * when [terminator] is not on this line (spans to end of line
     * are already emitted; the caller carries TEXT_BLOCK state, and
     * continuation lines lex as plain string).
     */
    private fun lexDelimitedTemplate(
        line: String,
        start: Int,
        contentStart: Int,
        terminator: String,
        sink: SpanSink,
        escapes: Boolean,
    ): Int {
        var i = contentStart
        var segmentStart = start
        while (i < line.length) {
            when {
                escapes && line[i] == '\\' -> i += 2
                line.startsWith("\${", i) -> {
                    var depth = 1
                    var j = i + 2
                    while (j < line.length && depth > 0) {
                        if (line[j] == '{') depth++
                        if (line[j] == '}') depth--
                        j++
                    }
                    if (depth > 0) {
                        i++
                    } else {
                        sink.add(segmentStart, i, TokenKind.STRING)
                        sink.add(i, i + 2, TokenKind.OPERATOR)
                        val innerText = line.substring(i + 2, j - 1)
                        val inner = lex(innerText, 0, LexState.Initial)
                        for (span in inner.spans) {
                            sink.add(span.start + i + 2, span.end + i + 2, span.kind)
                        }
                        if (inner.spans.isEmpty() && innerText.isNotEmpty() &&
                            innerText.all { it.isIdentPart() }
                        ) {
                            sink.add(i + 2, j - 1, TokenKind.PROPERTY)
                        }
                        sink.add(j - 1, j, TokenKind.OPERATOR)
                        i = j
                        segmentStart = i
                    }
                }
                line[i] == '$' && i + 1 < line.length &&
                    (line[i + 1].isLetter() || line[i + 1] == '_') -> {
                    sink.add(segmentStart, i, TokenKind.STRING)
                    var j = i + 1
                    while (j < line.length && line[j].isIdentPart()) j++
                    if (templatePropertyChains) {
                        while (j + 1 < line.length && line[j] == '.' &&
                            line[j + 1].isIdentStart()
                        ) {
                            j++
                            while (j < line.length && line[j].isIdentPart()) j++
                        }
                    }
                    sink.add(i, j, TokenKind.PROPERTY)
                    i = j
                    segmentStart = i
                }
                line.startsWith(terminator, i) &&
                    // Dollar-slashy: `/$name` is a slash plus GString
                    // interpolation, not the `/$` terminator.
                    !(terminator == "/$" && i + 2 < line.length &&
                        (line[i + 2].isIdentStart() || line[i + 2] == '{')) -> {
                    sink.add(segmentStart, i + terminator.length, TokenKind.STRING)
                    return i + terminator.length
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
        while (j < line.length && line[j].isIdentPart()) j++
        val word = line.substring(start, j)
        var k = j
        while (k < line.length && line[k].isWhitespace()) k++
        val next = if (k < line.length) line[k] else ' '
        val kind = when {
            word in keywords -> TokenKind.KEYWORD
            word in constants -> TokenKind.CONSTANT
            word in primitiveTypes -> TokenKind.TYPE
            word in builtinFunctions -> TokenKind.FUNCTION
            word.length > 1 && word.all { it.isUpperCase() || it.isDigit() || it == '_' } ->
                TokenKind.CONSTANT
            prevSignificant == "." && next == '(' -> TokenKind.FUNCTION
            prevSignificant == "." -> TokenKind.PROPERTY
            next == '(' -> TokenKind.FUNCTION
            word.first().isUpperCase() -> TokenKind.TYPE
            prevSignificant in DECLARERS -> TokenKind.FUNCTION
            // `val name: String` in a constructor list is a parameter
            // that is also a property; parameter wins inside the list.
            prevSignificant in VARIABLE_DECLARERS && inParams -> TokenKind.PARAMETER
            prevSignificant in VARIABLE_DECLARERS -> TokenKind.VARIABLE
            (prevSignificant == "(" || prevSignificant == ",") &&
                (inParams || isParameterContext(line, start)) -> TokenKind.PARAMETER
            // First token of a continuation line inside the list:
            // parameter shape only (`name:`, `name,`, `name =`, `name)`),
            // never a bare expression continuation.
            prevSignificant.isEmpty() && inParams && next in ":,=)" -> TokenKind.PARAMETER
            else -> TokenKind.VARIABLE
        }
        sink.add(start, j, kind)
        return j to word
    }

    companion object {
        private val VARIABLE_DECLARERS = setOf("val", "var", "let", "const")
        private val DECLARERS = setOf(
            "fun", "func", "class", "interface", "object", "struct", "enum",
            "extension", "protocol", "actor", "mixin", "typedef", "def",
            "trait",
        )
        private val SLASHY_PREV = setOf(
            "", "(", "[", "{", ",", ";", ":", "=", "==", "!=", "=~", "==~",
            "+", "-", "*", "%", "&&", "||", "!", "?", "=>", "->", "return",
            "case", "assert",
        )

        val kotLin: CFamilyLexer = CFamilyLexer(
            keywords = setOf(
                "as", "break", "class", "continue", "do", "else", "false", "for", "fun", "if",
                "in", "interface", "is", "null", "object", "package", "return", "super", "this",
                "throw", "true", "try", "typealias", "typeof", "val", "var", "when", "while",
                "by", "catch", "constructor", "delegate", "dynamic", "field", "finally", "get",
                "import", "init", "param", "property", "receiver", "set", "setparam", "where",
                "actual", "abstract", "annotation", "companion", "const", "crossinline", "data",
                "enum", "expect", "external", "final", "infix", "inline", "inner", "internal",
                "lateinit", "noinline", "open", "operator", "out", "override", "private",
                "protected", "public", "reified", "sealed", "suspend", "tailrec", "value",
                "vararg", "it", "out",
            ),
            constants = setOf("true", "false", "null"),
            primitiveTypes = setOf(
                "Int", "Long", "Short", "Byte", "Double", "Float", "Boolean", "Char", "String",
                "Unit", "Any", "Nothing", "Array", "List", "Map", "Set",
            ),
            nestedBlockComments = true,
            rawTripleQuote = true,
            cppRawString = false,
            preprocessor = false,
            stringTemplates = true,
            annotations = true,
        )

        val java: CFamilyLexer = CFamilyLexer(
            keywords = setOf(
                "abstract", "assert", "boolean", "break", "byte", "case", "catch", "char",
                "class", "const", "continue", "default", "do", "double", "else", "enum",
                "exports", "extends", "final", "finally", "float", "for", "goto", "if",
                "implements", "import", "instanceof", "int", "interface", "long", "module",
                "native", "new", "package", "permits", "private", "protected", "public",
                "record", "requires", "return", "sealed", "short", "static", "strictfp",
                "super", "switch", "synchronized", "this", "throw", "throws", "transient",
                "transitive", "try", "uses", "var", "void", "volatile", "while", "yield",
            ),
            constants = setOf("true", "false", "null"),
            primitiveTypes = setOf(
                "boolean", "byte", "char", "double", "float", "int", "long", "short", "void",
                "String", "Object",
            ),
            nestedBlockComments = false,
            rawTripleQuote = true,
            cppRawString = false,
            preprocessor = false,
            stringTemplates = false,
            annotations = true,
        )

        val c: CFamilyLexer = CFamilyLexer(
            keywords = setOf(
                "auto", "break", "case", "const", "continue", "default", "do", "else", "enum",
                "extern", "for", "goto", "if", "inline", "register", "restrict", "return",
                "sizeof", "static", "struct", "switch", "typedef", "union", "volatile", "while",
                "_Bool", "_Complex", "_Generic", "_Atomic", "_Noreturn", "_Static_assert",
            ),
            constants = setOf("NULL", "true", "false"),
            primitiveTypes = setOf(
                "void", "char", "short", "int", "long", "float", "double", "signed", "unsigned",
                "size_t", "bool",
            ),
            nestedBlockComments = false,
            rawTripleQuote = false,
            cppRawString = false,
            preprocessor = true,
            stringTemplates = false,
            annotations = false,
        )

        val cpp: CFamilyLexer = CFamilyLexer(
            keywords = setOf(
                "alignas", "alignof", "auto", "break", "case", "catch", "class", "concept",
                "const", "consteval", "constexpr", "constinit", "continue", "co_await",
                "co_return", "co_yield", "decltype", "default", "delete", "do", "else", "enum",
                "explicit", "export", "extern", "for", "friend", "goto", "if", "inline",
                "mutable", "namespace", "new", "noexcept", "operator", "private", "protected",
                "public", "register", "requires", "return", "sizeof", "static", "static_assert",
                "static_cast", "dynamic_cast", "reinterpret_cast", "const_cast", "struct",
                "switch", "template", "this", "thread_local", "throw", "try", "typedef",
                "typeid", "typename", "union", "using", "virtual", "volatile", "while",
            ),
            constants = setOf("nullptr", "NULL", "true", "false"),
            primitiveTypes = setOf(
                "void", "bool", "char", "char8_t", "char16_t", "char32_t", "wchar_t", "short",
                "int", "long", "float", "double", "signed", "unsigned", "size_t", "auto",
            ),
            nestedBlockComments = false,
            rawTripleQuote = false,
            cppRawString = true,
            preprocessor = true,
            stringTemplates = false,
            annotations = false,
        )
        val swift: CFamilyLexer = CFamilyLexer(
            keywords = setOf(
                "associatedtype", "class", "deinit", "enum", "extension", "fileprivate",
                "func", "import", "init", "inout", "internal", "let", "open", "operator",
                "private", "precedencegroup", "protocol", "public", "rethrows", "static",
                "struct", "subscript", "typealias", "var", "break", "case", "catch",
                "continue", "default", "defer", "do", "else", "fallthrough", "for",
                "guard", "if", "in", "repeat", "return", "switch", "throw", "where",
                "while", "as", "await", "is", "self", "Self", "super", "throws", "try",
                "actor", "async", "some", "any", "nonisolated", "isolated", "macro",
                "borrowing", "consuming", "sending", "weak", "unowned", "lazy", "final",
                "override", "required", "convenience", "dynamic", "optional", "mutating",
                "nonmutating", "indirect", "package",
            ),
            constants = setOf("true", "false", "nil"),
            primitiveTypes = setOf(
                "Int", "Int8", "Int16", "Int32", "Int64", "UInt", "UInt8", "UInt16",
                "UInt32", "UInt64", "Double", "Float", "Bool", "String", "Character",
                "Array", "Dictionary", "Set", "Optional", "Result", "Void", "Never",
                "Any", "AnyObject", "Error", "Data", "Date", "URL", "UUID",
            ),
            nestedBlockComments = true,
            rawTripleQuote = true,
            cppRawString = false,
            preprocessor = false,
            stringTemplates = false,
            annotations = true,
            swiftInterpolation = true,
        )

        val dart: CFamilyLexer = CFamilyLexer(
            keywords = setOf(
                "abstract", "as", "assert", "async", "await", "base", "break", "case",
                "catch", "class", "const", "continue", "covariant", "default",
                "deferred", "do", "else", "enum", "export", "extends", "extension",
                "external", "factory", "final", "finally", "for", "get", "hide", "if",
                "implements", "import", "in", "interface", "is", "late", "library",
                "mixin", "new", "of", "on", "operator", "part", "required", "rethrow",
                "return", "sealed", "set", "show", "static", "super", "switch", "sync",
                "this", "throw", "try", "type", "typedef", "var", "when", "while",
                "with", "yield",
            ),
            constants = setOf("true", "false", "null"),
            primitiveTypes = setOf(
                "int", "double", "num", "bool", "String", "List", "Map", "Set",
                "Iterable", "Future", "Stream", "void", "dynamic", "Object", "Never",
                "Record", "Function", "Symbol", "Type", "Runes",
            ),
            nestedBlockComments = false,
            rawTripleQuote = true,
            cppRawString = false,
            preprocessor = false,
            stringTemplates = true,
            annotations = true,
            rawTripleSingleQuote = true,
            templatesAnyQuote = true,
        )

        val scala: CFamilyLexer = CFamilyLexer(
            keywords = setOf(
                "abstract", "as", "case", "catch", "class", "def",
                "derives", "do", "else", "end", "enum", "export",
                "extends", "extension", "final", "finally", "for",
                "given", "if", "implicit", "import", "infix", "inline",
                "lazy", "match", "new", "object", "opaque", "open",
                "override", "package", "private", "protected", "return",
                "sealed", "super", "then", "this", "throw", "trait",
                "transparent", "try", "type", "using", "val", "var",
                "while", "with", "yield",
            ),
            constants = setOf("true", "false", "null"),
            primitiveTypes = setOf(
                "Int", "Long", "Short", "Byte", "Double", "Float",
                "Boolean", "Char", "String", "Unit", "Any", "AnyRef",
                "AnyVal", "Nothing", "Null", "Option", "Some", "None",
                "List", "Map", "Set", "Seq", "Vector", "Array",
                "Iterable", "Iterator", "Future", "Try", "Either",
                "Left", "Right", "Ordering", "Numeric", "BigInt",
                "BigDecimal",
            ),
            nestedBlockComments = true,
            rawTripleQuote = true,
            cppRawString = false,
            preprocessor = false,
            stringTemplates = false,
            annotations = true,
            stringInterpolatorPrefixes = setOf("s", "f", "raw"),
            symbolLiterals = true,
            backtickIdentifiers = true,
        )

        val groovy: CFamilyLexer = CFamilyLexer(
            keywords = setOf(
                "abstract", "as", "assert", "boolean", "break", "byte",
                "case", "catch", "char", "class", "const", "continue",
                "def", "default", "do", "double", "else", "enum",
                "extends", "final", "finally", "float", "for", "goto",
                "if", "implements", "import", "in", "instanceof", "int",
                "interface", "long", "native", "new", "package",
                "permits", "private", "protected", "public", "record",
                "return", "sealed", "short", "static", "strictfp",
                "super", "switch", "synchronized", "this", "throw",
                "throws", "trait", "transient", "try", "var", "void",
                "volatile", "while", "yield",
            ),
            constants = setOf("true", "false", "null"),
            primitiveTypes = setOf(
                "boolean", "byte", "char", "double", "float", "int",
                "long", "short", "void", "String", "GString", "Object",
                "List", "Map", "Set", "BigDecimal", "BigInteger",
                "Integer", "Long", "Double", "Float", "Boolean",
                "Character", "Byte", "Short", "Class", "Closure",
                "Range",
            ),
            nestedBlockComments = false,
            rawTripleQuote = true,
            cppRawString = false,
            preprocessor = false,
            stringTemplates = true,
            annotations = true,
            rawTripleSingleQuote = true,
            tripleQuoteTemplates = true,
            slashyStrings = true,
            templatePropertyChains = true,
            builtinFunctions = setOf("println", "print", "printf"),
        )
    }
}

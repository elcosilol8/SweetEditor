package io.github.rotalexdev.sweeteditor.syntax

import io.github.rotalexdev.sweeteditor.core.TokenKind

/**
 * Lexer for the C-family languages (Kotlin, Java, C, C++): one state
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
) : LineLexer {

    override fun lex(line: String, lineIndex: Int, start: LexState): LineResult {
        val sink = SpanSink(lineIndex)
        var state = start
        var i = 0
        val n = line.length

        // Cross-line modes first: consume until the mode closes.
        when (state.mode) {
            LexState.Mode.BLOCK_COMMENT -> {
                val close = scanBlockComment(line, 0, state.depth)
                sink.add(0, close.end, TokenKind.COMMENT)
                i = close.end
                state = if (close.depth > 0) {
                    LexState(LexState.Mode.BLOCK_COMMENT, close.depth)
                } else {
                    LexState.Initial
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
                state = LexState.Initial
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
                return LineResult(sink.build(), LexState.Initial)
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
                            LexState(LexState.Mode.BLOCK_COMMENT, close.depth),
                        )
                    }
                }
                rawTripleSingleQuote && line.startsWith("'''", i) -> {
                    val at = line.indexOf("'''", i + 3)
                    if (at < 0) {
                        sink.add(i, n, TokenKind.STRING)
                        return LineResult(sink.build(), LexState(LexState.Mode.TEXT_BLOCK, marker = "'''"))
                    }
                    sink.add(i, at + 3, TokenKind.STRING)
                    i = at + 3
                }
                rawTripleQuote && line.startsWith("\"\"\"", i) -> {
                    val at = line.indexOf("\"\"\"", i + 3)
                    if (at < 0) {
                        sink.add(i, n, TokenKind.STRING)
                        return LineResult(sink.build(), LexState(LexState.Mode.TEXT_BLOCK))
                    }
                    sink.add(i, at + 3, TokenKind.STRING)
                    i = at + 3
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
                                LexState(LexState.Mode.RAW_STRING, marker = delim),
                            )
                        }
                        sink.add(i, at + terminator.length, TokenKind.STRING)
                        i = at + terminator.length
                    } else {
                        i = lexIdent(line, i, sink, prevSignificant).also { prevSignificant = it.second }.first
                    }
                }
                c == '"' -> {
                    i = lexQuoted(line, i, '"', sink)
                    prevSignificant = "\""
                }
                c == '\'' -> {
                    i = lexQuoted(line, i, '\'', sink)
                    prevSignificant = "'"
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
                    while (j < n && line[j] in "fFlLuU") j++
                    sink.add(i, j, TokenKind.NUMBER)
                    prevSignificant = "0"
                    i = j
                }
                c.isIdentStart() -> {
                    val (next, word) = lexIdent(line, i, sink, prevSignificant)
                    prevSignificant = word
                    i = next
                }
                c in "{}()[];,." -> {
                    sink.add(i, i + 1, TokenKind.PUNCTUATION)
                    prevSignificant = c.toString()
                    i++
                }
                else -> {
                    var j = i
                    while (j < n && line[j] in "+-*/%=<>!&|^~?:") j++
                    if (j == i) j = i + 1
                    sink.add(i, j, TokenKind.OPERATOR)
                    prevSignificant = line.substring(i, j)
                    i = j
                }
            }
        }
        return LineResult(sink.build(), LexState.Initial)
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

    /** Quoted string/char on one line; Kotlin `${}` templates split spans. */
    private fun lexQuoted(line: String, start: Int, quote: Char, sink: SpanSink): Int {
        var i = start + 1
        var segmentStart = start
        while (i < line.length) {
            val c = line[i]
            when {
                c == '\\' && !(swiftInterpolation && i + 1 < line.length && line[i + 1] == '(') -> i += 2
                stringTemplates && (quote == '"' || templatesAnyQuote) && c == '$' &&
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
                stringTemplates && (quote == '"' || templatesAnyQuote) && c == '$' &&
                    i + 1 < line.length && line[i + 1].isIdentStart() -> {
                    sink.add(segmentStart, i, TokenKind.STRING)
                    var j = i + 1
                    while (j < line.length && line[j].isIdentPart()) j++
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

    /** Identifier classification by set membership and local context. */
    private fun lexIdent(
        line: String,
        start: Int,
        sink: SpanSink,
        prevSignificant: String,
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
            word.length > 1 && word.all { it.isUpperCase() || it.isDigit() || it == '_' } ->
                TokenKind.CONSTANT
            prevSignificant == "." && next == '(' -> TokenKind.FUNCTION
            prevSignificant == "." -> TokenKind.PROPERTY
            next == '(' -> TokenKind.FUNCTION
            word.first().isUpperCase() -> TokenKind.TYPE
            prevSignificant in DECLARERS -> TokenKind.FUNCTION
            else -> TokenKind.PLAIN
        }
        sink.add(start, j, kind)
        return j to word
    }

    companion object {
        private val DECLARERS = setOf(
            "fun", "func", "class", "interface", "object", "struct", "enum",
            "extension", "protocol", "actor", "mixin", "typedef",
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

    }
}
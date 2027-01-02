package io.github.rotalexdev.sweeteditor.syntax

import io.github.rotalexdev.sweeteditor.core.TokenKind

/**
 * Lexer for the script/system languages (JavaScript, TypeScript,
 * Python, Rust, Go, Shell, SQL): one state machine, per-language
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
) : LineLexer {

    override fun lex(line: String, lineIndex: Int, start: LexState): LineResult {
        val sink = SpanSink(lineIndex)
        var state = start
        var i = 0
        val n = line.length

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
                state = LexState.Initial
            }
            else -> Unit
        }

        var prevSignificant = ""
        while (i < n) {
            val c = line[i]
            val comment = lineComments.firstOrNull { token ->
                line.startsWith(token, i) &&
                    (!hashCommentNeedsBoundary || token != "#" || i == 0 ||
                        line[i - 1].isWhitespace() || line[i - 1] in ";|&()")
            }
            when {
                c.isWhitespace() -> i++
                comment != null -> {
                    sink.add(i, n, TokenKind.COMMENT)
                    i = n
                }
                blockComments && line.startsWith("/*", i) -> {
                    val close = scanBlockComment(line, i + 2, 1)
                    sink.add(i, close.end, TokenKind.COMMENT)
                    i = close.end
                    if (close.depth > 0) {
                        return LineResult(
                            sink.build(),
                            LexState(LexState.Mode.BLOCK_COMMENT, close.depth),
                        )
                    }
                    prevSignificant = "*/"
                }
                tripleStrings && (line.startsWith("\"\"\"", i) || line.startsWith("'''", i)) -> {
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
                                LexState(LexState.Mode.RAW_STRING, marker = terminator),
                            )
                        }
                        sink.add(i, at + terminator.length, TokenKind.STRING)
                        i = at + terminator.length
                        prevSignificant = "\""
                    } else {
                        val (next, word) = lexIdent(line, i, sink, prevSignificant)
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
                            LexState(LexState.Mode.RAW_STRING, marker = "`"),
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
                            LexState(LexState.Mode.TEXT_BLOCK, marker = "`"),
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
                    } else {
                        i = lexQuoted(line, i, c, sink)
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
                fString && c == '{' && i + 1 < line.length && line[i + 1] != '{' -> {
                    sink.add(segmentStart, i, TokenKind.STRING)
                    sink.add(i, i + 1, TokenKind.OPERATOR)
                    var depth = 1
                    var j = i + 1
                    while (j < line.length && depth > 0) {
                        if (line[j] == '{') depth++
                        if (line[j] == '}') depth--
                        j++
                    }
                    val inner = lex(line.substring(i + 1, maxOf(i + 1, j - 1)), 0, LexState.Initial)
                    for (span in inner.spans) {
                        sink.add(span.start + i + 1, span.end + i + 1, span.kind)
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
    ): Pair<Int, String> {
        var j = start
        while (j < line.length && line[j].isIdentPart()) j++
        val word = line.substring(start, j)
        val lookup = if (caseInsensitiveKeywords) word.lowercase() else word
        var k = j
        while (k < line.length && line[k].isWhitespace()) k++
        val next = if (k < line.length) line[k] else ' '
        val kind = when {
            lookup in keywords -> TokenKind.KEYWORD
            word in constants || lookup in constants -> TokenKind.CONSTANT
            word in primitiveTypes || lookup in primitiveTypes -> TokenKind.TYPE
            word.length > 1 && word.all { it.isUpperCase() || it.isDigit() || it == '_' } ->
                TokenKind.CONSTANT
            prevSignificant == "." && next == '(' -> TokenKind.FUNCTION
            prevSignificant == "." -> TokenKind.PROPERTY
            macros && next == '!' && k + 1 < line.length && line[k + 1] in "([{" ->
                TokenKind.FUNCTION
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
            "fun", "fn", "func", "def", "class", "interface", "function",
            "struct", "enum", "trait", "impl", "type", "table",
        )
        private val OPERATOR_PREV = setOf(
            "(", "[", "{", ",", ";", ":", "=", "==", "!=", "+", "-", "*", "/",
            "return", "yield", "case",
        )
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
    }
}

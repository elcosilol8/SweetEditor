package io.github.rotalexdev.sweeteditor.syntax

import io.github.rotalexdev.sweeteditor.core.DocumentSymbol
import io.github.rotalexdev.sweeteditor.core.EditorDocument
import io.github.rotalexdev.sweeteditor.core.OutlineProvider
import io.github.rotalexdev.sweeteditor.core.SymbolKind
import io.github.rotalexdev.sweeteditor.core.TokenKind

/**
 * Document outline (symbols) derived from the real lexers, not raw
 * regex over the file: declaration patterns run on lines with
 * string/comment/preprocessor spans masked out, so a `class` inside
 * a comment or a heredoc body never becomes a symbol, and symbol
 * body ranges reuse [syntaxFolds] so outline, folding and sticky
 * scroll always agree on where a declaration ends. This is lexical
 * outline, not semantic analysis: names and nesting are exact for
 * ordinary declarations, types are not resolved.
 *
 * Language resolution matches [SyntaxHighlighter]: the document's
 * `languageId`, else [defaultLanguage], else no symbols (never a
 * guessed language). Get one from [SyntaxHighlighter.outlineProvider]
 * so highlighting, folding and outline agree on the language.
 */
public class SyntaxOutlineProvider(
    /** Language outlined when a document does not name one. */
    public val defaultLanguage: SyntaxLanguage? = null,
) : OutlineProvider {
    override fun symbols(doc: EditorDocument): List<DocumentSymbol> {
        val language = SyntaxLanguage.fromId(doc.languageId) ?: defaultLanguage
            ?: return emptyList()
        return syntaxOutline(doc.lines, language)
    }

    /** Symbol tree for [text] as [language]. */
    public fun symbols(text: String, language: SyntaxLanguage): List<DocumentSymbol> =
        syntaxOutline(text.split("\n"), language)
}

/** A [SyntaxOutlineProvider] sharing this highlighter's default language. */
public fun SyntaxHighlighter.outlineProvider(): SyntaxOutlineProvider =
    SyntaxOutlineProvider(defaultLanguage)

/** One declaration before tree assembly: flat, with nesting [depth]. */
private class FlatSymbol(
    val name: String,
    val kind: SymbolKind,
    val line: Int,
    val column: Int,
    val depth: Int,
    val detail: String?,
)

internal fun syntaxOutline(lines: List<String>, language: SyntaxLanguage): List<DocumentSymbol> {
    if (lines.isEmpty()) return emptyList()
    val lexer = lexerFor(language)
    val masked = ArrayList<String>(lines.size)
    val startModes = ArrayList<LexState.Mode>(lines.size)
    var state = LexState.Initial
    for (i in lines.indices) {
        startModes += state.mode
        val result = lexer.lex(lines[i], i, state)
        masked += maskLine(lines[i], result.spans)
        state = result.endState
    }
    val flat = when (language) {
        SyntaxLanguage.MARKDOWN -> markdownSymbols(lines, startModes)
        SyntaxLanguage.JSON -> jsonSymbols(lines, masked)
        SyntaxLanguage.YAML -> yamlSymbols(lines, masked)
        SyntaxLanguage.TOML -> tomlSymbols(lines, masked)
        SyntaxLanguage.XML, SyntaxLanguage.HTML -> markupSymbols(lines, masked)
        SyntaxLanguage.CSS -> cssSymbols(masked)
        SyntaxLanguage.SQL -> sqlSymbols(masked)
        SyntaxLanguage.PYTHON -> pythonSymbols(masked)
        SyntaxLanguage.RUBY -> rubySymbols(masked)
        SyntaxLanguage.LUA -> luaSymbols(masked)
        SyntaxLanguage.HASKELL -> haskellSymbols(masked)
        SyntaxLanguage.SHELL -> shellSymbols(masked)
        SyntaxLanguage.RUST -> rustSymbols(masked)
        SyntaxLanguage.GO -> goSymbols(masked)
        SyntaxLanguage.JAVASCRIPT, SyntaxLanguage.TYPESCRIPT -> scriptSymbols(masked)
        SyntaxLanguage.PHP -> phpSymbols(masked)
        else -> cFamilySymbols(masked, language)
    }
    if (flat.isEmpty()) return emptyList()
    val foldEndByStart = syntaxFolds(lines, language)
        .groupBy({ it.startLine }, { it.endLine })
        .mapValues { (_, ends) -> ends.max() }
    return buildTree(flat, lines, foldEndByStart)
}

/** Blank out string/comment/preprocessor spans, preserving columns. */
internal fun maskLine(
    line: String,
    spans: List<io.github.rotalexdev.sweeteditor.core.SyntaxSpan>,
): String {
    var chars: CharArray? = null
    for (span in spans) {
        if (span.kind != TokenKind.STRING && span.kind != TokenKind.COMMENT &&
            span.kind != TokenKind.PREPROCESSOR
        ) {
            continue
        }
        val target = chars ?: line.toCharArray().also { chars = it }
        for (i in span.start until minOf(span.end, target.size)) target[i] = ' '
    }
    return chars?.concatToString() ?: line
}

/** Brace depth before each line, over masked code only. */
private fun braceDepths(masked: List<String>): IntArray {
    val depths = IntArray(masked.size)
    var depth = 0
    for (i in masked.indices) {
        depths[i] = depth
        for (c in masked[i]) {
            when (c) {
                '{' -> depth++
                '}' -> if (depth > 0) depth--
            }
        }
    }
    return depths
}

private fun indentOf(line: String): Int {
    var count = 0
    for (c in line) {
        when (c) {
            ' ' -> count++
            '\t' -> count += 4
            else -> return count
        }
    }
    return count
}

/** Nesting depth from symbol indents: deeper indent, deeper symbol. */
private class IndentDepth {
    private val stack = mutableListOf<Int>()
    fun depth(indent: Int): Int {
        while (stack.isNotEmpty() && stack.last() >= indent) {
            stack.removeAt(stack.lastIndex)
        }
        val depth = stack.size
        stack += indent
        return depth
    }
}

private val IDENT = "[A-Za-z_][A-Za-z0-9_]*"
private val MODIFIERS =
    "(?:public|private|protected|internal|open|final|abstract|sealed|data|value|" +
        "inner|lateinit|const|static|async|suspend|inline|operator|infix|tailrec|" +
        "external|override|actual|expect|export|default|declare|pub|unsafe|mut|ref|" +
        "partial|virtual|override|readonly|transient|volatile|synchronized|native|" +
        "strictfp|func|fun|def)\\s+"

private fun matchAt(pattern: Regex, line: String): MatchResult? = pattern.find(line)

/**
 * Column where capture [group] starts. `MatchGroup.range` is not in
 * the common stdlib surface JS/Wasm compile against, so derive it
 * from the match text: the name is the last occurrence of its own
 * text inside the match (keywords/modifiers precede it).
 */
private fun columnOf(match: MatchResult, group: Int): Int =
    match.range.first + match.value.lastIndexOf(match.groupValues[group]).coerceAtLeast(0)

/**
 * Kotlin/Java/C/C++/Swift/Dart/Scala/Groovy declarations. Explicit
 * keyword declarations first; a bare `name(params) {` at member
 * depth is a method/constructor (control-flow keywords excluded),
 * and a top-level `type name(params) {` is a C-family function.
 */
private fun cFamilySymbols(masked: List<String>, language: SyntaxLanguage): List<FlatSymbol> {
    val depths = braceDepths(masked)
    val typePattern = Regex(
        """^\s*(?:$MODIFIERS)*(class|interface|object|enum(?:\s+class)?|struct|union|""" +
            """trait|protocol|extension|actor|record|annotation)\s+($IDENT)""",
    )
    val namespacePattern = Regex("""^\s*(?:export\s+)?namespace\s+($IDENT(?:\.$IDENT)*)""")
    val kotlinFun = Regex(
        """^\s*(?:$MODIFIERS)*fun\s+(?:<[^>]*>\s*)?(?:($IDENT(?:<[^>]*>)?)\.)?($IDENT)\s*\(""",
    )
    // Swift `func` / Scala+Groovy `def` declarations.
    val keywordFun = Regex(
        """^\s*(?:$MODIFIERS)*(?:func|def)\s+($IDENT)\s*\(""",
    )
    val propertyPattern = Regex(
        """^\s*(?:$MODIFIERS)*(val|var|let|const|lateinit\s+var)\s+($IDENT)""",
    )
    val typealiasPattern = Regex("""^\s*(?:$MODIFIERS)*(?:typealias|typedef)\s+($IDENT)""")
    val methodPattern = Regex(
        """^\s*(?:$MODIFIERS)*(?:[~]?($IDENT)(?:<[^>]*>)?\s+)?[~]?($IDENT)\s*\([^;{}]*\)\s*""" +
            """(?:throws\s+[\w.,\s]+)?(?:\{|:|=>|where\b|$)""",
    )
    val out = mutableListOf<FlatSymbol>()
    for (i in masked.indices) {
        val line = masked[i]
        val depth = depths[i]
        val type = matchAt(typePattern, line)
        if (type != null) {
            val kind = when (type.groupValues[1].substringBefore(' ')) {
                "interface", "protocol" -> SymbolKind.INTERFACE
                "enum" -> SymbolKind.ENUM
                "object" -> SymbolKind.OBJECT
                "struct", "union", "record" -> SymbolKind.STRUCT
                "trait" -> SymbolKind.TRAIT
                "extension" -> SymbolKind.CLASS
                else -> SymbolKind.CLASS
            }
            out += FlatSymbol(
                type.groupValues[2], kind, i,
                columnOf(type, 2), depth, type.groupValues[1],
            )
            continue
        }
        val namespace = matchAt(namespacePattern, line)
        if (namespace != null) {
            out += FlatSymbol(
                namespace.groupValues[1], SymbolKind.NAMESPACE, i,
                columnOf(namespace, 1), depth, null,
            )
            continue
        }
        val funMatch = matchAt(kotlinFun, line)
        if (funMatch != null) {
            val receiver = funMatch.groupValues[1]
            out += FlatSymbol(
                funMatch.groupValues[2],
                if (depth == 0) SymbolKind.FUNCTION else SymbolKind.METHOD,
                i, columnOf(funMatch, 2), depth,
                receiver.ifEmpty { null },
            )
            continue
        }
        val keywordFunction = matchAt(keywordFun, line)
        if (keywordFunction != null) {
            out += FlatSymbol(
                keywordFunction.groupValues[1],
                if (depth == 0) SymbolKind.FUNCTION else SymbolKind.METHOD,
                i, columnOf(keywordFunction, 1), depth, null,
            )
            continue
        }
        val alias = matchAt(typealiasPattern, line)
        if (alias != null && depth <= 1) {
            out += FlatSymbol(
                alias.groupValues[1], SymbolKind.TYPE, i,
                columnOf(alias, 1), depth, null,
            )
            continue
        }
        val property = matchAt(propertyPattern, line)
        if (property != null && depth <= 1) {
            out += FlatSymbol(
                property.groupValues[2],
                if (property.groupValues[1] == "const") {
                    SymbolKind.CONSTANT
                } else {
                    SymbolKind.PROPERTY
                },
                i, columnOf(property, 2), depth, null,
            )
            continue
        }
        // Bare method/function: needs a body opener or an expression
        // body on the same line, and must not be a call statement.
        if (language == SyntaxLanguage.KOTLIN) continue
        val method = matchAt(methodPattern, line) ?: continue
        val name = method.groupValues[2]
        if (name in CONTROL_WORDS || method.groupValues[1] in CONTROL_WORDS) continue
        val trimmed = line.trimEnd()
        val hasBody = trimmed.endsWith("{") || trimmed.endsWith("=>") ||
            (depth == 0 && line.contains('{'))
        if (!hasBody && depth > 0) continue
        if (depth == 0 && method.groupValues[1].isEmpty()) continue
        out += FlatSymbol(
            name,
            when {
                depth == 0 -> SymbolKind.FUNCTION
                method.groupValues[1].isEmpty() -> SymbolKind.CONSTRUCTOR
                else -> SymbolKind.METHOD
            },
            i, columnOf(method, 2), depth,
            method.groupValues[1].ifEmpty { null },
        )
    }
    return out
}

private val CONTROL_WORDS = setOf(
    "if", "for", "while", "when", "switch", "catch", "return", "else",
    "do", "synchronized", "with", "sizeof", "assert", "throw", "new",
)

/** JavaScript/TypeScript: classes, interfaces, functions, arrows, methods. */
private fun scriptSymbols(masked: List<String>): List<FlatSymbol> {
    val depths = braceDepths(masked)
    val typePattern = Regex(
        """^\s*(?:export\s+)?(?:default\s+)?(?:abstract\s+)?""" +
            """(class|interface|enum|namespace|module)\s+($IDENT)""",
    )
    val typeAlias = Regex("""^\s*(?:export\s+)?type\s+($IDENT)\s*(?:<[^>]*>)?\s*=""")
    val functionPattern = Regex(
        """^\s*(?:export\s+)?(?:default\s+)?(?:async\s+)?function\s*\*?\s*($IDENT)\s*\(""",
    )
    val arrowPattern = Regex(
        """^\s*(?:export\s+)?(const|let|var)\s+($IDENT)\s*(?::[^=]+)?=\s*""" +
            """(?:async\s*)?(?:\([^)]*\)|$IDENT)\s*=>""",
    )
    val constPattern = Regex("""^\s*(?:export\s+)?const\s+($IDENT)\s*(?::[^=]+)?=""")
    val methodPattern = Regex(
        """^\s*(?:public|private|protected|static|async|abstract|override|readonly|\*)*\s*""" +
            """($IDENT)\s*\([^;{}]*\)\s*(?::[^{]+)?\{""",
    )
    val out = mutableListOf<FlatSymbol>()
    for (i in masked.indices) {
        val line = masked[i]
        val depth = depths[i]
        val type = matchAt(typePattern, line)
        if (type != null) {
            val kind = when (type.groupValues[1]) {
                "interface" -> SymbolKind.INTERFACE
                "enum" -> SymbolKind.ENUM
                "namespace", "module" -> SymbolKind.NAMESPACE
                else -> SymbolKind.CLASS
            }
            out += FlatSymbol(
                type.groupValues[2], kind, i,
                columnOf(type, 2), depth, type.groupValues[1],
            )
            continue
        }
        val alias = matchAt(typeAlias, line)
        if (alias != null && depth == 0) {
            out += FlatSymbol(
                alias.groupValues[1], SymbolKind.TYPE, i,
                columnOf(alias, 1), depth, null,
            )
            continue
        }
        val function = matchAt(functionPattern, line)
        if (function != null) {
            out += FlatSymbol(
                function.groupValues[1],
                if (depth == 0) SymbolKind.FUNCTION else SymbolKind.METHOD,
                i, columnOf(function, 1), depth, null,
            )
            continue
        }
        val arrow = matchAt(arrowPattern, line)
        if (arrow != null && depth <= 1) {
            out += FlatSymbol(
                arrow.groupValues[2],
                if (depth == 0) SymbolKind.FUNCTION else SymbolKind.PROPERTY,
                i, columnOf(arrow, 2), depth, null,
            )
            continue
        }
        if (depth == 1) {
            val method = matchAt(methodPattern, line)
            if (method != null && method.groupValues[1] !in CONTROL_WORDS) {
                out += FlatSymbol(
                    method.groupValues[1],
                    if (method.groupValues[1] == "constructor") {
                        SymbolKind.CONSTRUCTOR
                    } else {
                        SymbolKind.METHOD
                    },
                    i, columnOf(method, 1), depth, null,
                )
                continue
            }
        }
        val constant = matchAt(constPattern, line)
        if (constant != null && depth == 0) {
            out += FlatSymbol(
                constant.groupValues[1], SymbolKind.CONSTANT, i,
                columnOf(constant, 1), depth, null,
            )
        }
    }
    return out
}

private fun pythonSymbols(masked: List<String>): List<FlatSymbol> {
    val pattern = Regex("""^(\s*)(?:async\s+)?(class|def)\s+($IDENT)""")
    val assignPattern = Regex("""^(\s*)($IDENT)\s*(?::[^=]+)?=""")
    val indents = IndentDepth()
    val out = mutableListOf<FlatSymbol>()
    for (i in masked.indices) {
        val line = masked[i]
        val match = matchAt(pattern, line)
        if (match != null) {
            val indent = indentOf(line)
            out += FlatSymbol(
                match.groupValues[3],
                if (match.groupValues[2] == "class") {
                    SymbolKind.CLASS
                } else if (indent == 0) {
                    SymbolKind.FUNCTION
                } else {
                    SymbolKind.METHOD
                },
                i, columnOf(match, 3), indents.depth(indent), null,
            )
            continue
        }
        val assign = matchAt(assignPattern, line)
        if (assign != null && indentOf(line) == 0 &&
            assign.groupValues[2].any { it.isUpperCase() }
        ) {
            out += FlatSymbol(
                assign.groupValues[2], SymbolKind.CONSTANT, i,
                columnOf(assign, 2), indents.depth(0), null,
            )
        }
    }
    return out
}

private fun rustSymbols(masked: List<String>): List<FlatSymbol> {
    val depths = braceDepths(masked)
    val declPattern = Regex(
        """^\s*(?:pub(?:\([^)]*\))?\s+)?(?:async\s+)?(?:unsafe\s+)?(?:const\s+)?""" +
            """(fn|struct|enum|trait|mod|type|const|static)\s+($IDENT)""",
    )
    val implPattern = Regex(
        """^\s*(?:unsafe\s+)?impl(?:<[^>]*>)?\s+(?:($IDENT(?:<[^>]*>)?)\s+for\s+)?""" +
            """($IDENT(?:<[^>]*>)?)""",
    )
    val out = mutableListOf<FlatSymbol>()
    for (i in masked.indices) {
        val line = masked[i]
        val depth = depths[i]
        val impl = matchAt(implPattern, line)
        if (impl != null && depth == 0) {
            out += FlatSymbol(
                impl.groupValues[2].substringBefore('<'), SymbolKind.OBJECT, i,
                columnOf(impl, 2), depth,
                impl.groupValues[1].ifEmpty { null }?.let { "impl $it for" } ?: "impl",
            )
            continue
        }
        val decl = matchAt(declPattern, line) ?: continue
        val kind = when (decl.groupValues[1]) {
            "fn" -> if (depth == 0) SymbolKind.FUNCTION else SymbolKind.METHOD
            "struct" -> SymbolKind.STRUCT
            "enum" -> SymbolKind.ENUM
            "trait" -> SymbolKind.TRAIT
            "mod" -> SymbolKind.MODULE
            "type" -> SymbolKind.TYPE
            "const" -> SymbolKind.CONSTANT
            else -> SymbolKind.VARIABLE
        }
        if ((kind == SymbolKind.CONSTANT || kind == SymbolKind.VARIABLE) && depth > 0) {
            continue
        }
        out += FlatSymbol(
            decl.groupValues[2], kind, i,
            columnOf(decl, 2), depth, decl.groupValues[1],
        )
    }
    return out
}

private fun goSymbols(masked: List<String>): List<FlatSymbol> {
    val funcPattern = Regex(
        """^func\s+(?:\(\s*\w+\s+\*?($IDENT)\s*\)\s*)?($IDENT)\s*\(""",
    )
    val typePattern = Regex("""^type\s+($IDENT)\s+(struct|interface)\b""")
    val typeAlias = Regex("""^type\s+($IDENT)\b""")
    val constPattern = Regex("""^(?:const|var)\s+($IDENT)\b""")
    val out = mutableListOf<FlatSymbol>()
    for (i in masked.indices) {
        val line = masked[i]
        val function = matchAt(funcPattern, line)
        if (function != null) {
            val receiver = function.groupValues[1]
            out += FlatSymbol(
                function.groupValues[2],
                if (receiver.isEmpty()) SymbolKind.FUNCTION else SymbolKind.METHOD,
                i, columnOf(function, 2),
                // Go methods live at file level; nesting them under
                // whatever declaration precedes would lie, so the
                // receiver rides in detail at depth 0.
                0,
                receiver.ifEmpty { null },
            )
            continue
        }
        val type = matchAt(typePattern, line)
        if (type != null) {
            out += FlatSymbol(
                type.groupValues[1],
                if (type.groupValues[2] == "interface") {
                    SymbolKind.INTERFACE
                } else {
                    SymbolKind.STRUCT
                },
                i, columnOf(type, 1), 0, type.groupValues[2],
            )
            continue
        }
        val alias = matchAt(typeAlias, line)
        if (alias != null) {
            out += FlatSymbol(
                alias.groupValues[1], SymbolKind.TYPE, i,
                columnOf(alias, 1), 0, null,
            )
            continue
        }
        val constant = matchAt(constPattern, line)
        if (constant != null) {
            out += FlatSymbol(
                constant.groupValues[1], SymbolKind.CONSTANT, i,
                columnOf(constant, 1), 0, null,
            )
        }
    }
    return out
}

private fun rubySymbols(masked: List<String>): List<FlatSymbol> {
    val pattern = Regex("""^(\s*)(class|module|def)\s+(?:self\.)?($IDENT[?!=]?)""")
    val constPattern = Regex("""^([A-Z][A-Za-z0-9_]*)\s*=""")
    val indents = IndentDepth()
    val out = mutableListOf<FlatSymbol>()
    for (i in masked.indices) {
        val line = masked[i]
        val match = matchAt(pattern, line)
        if (match != null) {
            val indent = indentOf(line)
            out += FlatSymbol(
                match.groupValues[3],
                when (match.groupValues[2]) {
                    "class" -> SymbolKind.CLASS
                    "module" -> SymbolKind.MODULE
                    else -> if (indent == 0) SymbolKind.FUNCTION else SymbolKind.METHOD
                },
                i, columnOf(match, 3), indents.depth(indent), null,
            )
            continue
        }
        val constant = matchAt(constPattern, line)
        if (constant != null) {
            out += FlatSymbol(
                constant.groupValues[1], SymbolKind.CONSTANT, i,
                columnOf(constant, 1), indents.depth(0), null,
            )
        }
    }
    return out
}

private fun luaSymbols(masked: List<String>): List<FlatSymbol> {
    val pattern = Regex(
        """^(\s*)(?:local\s+)?function\s+($IDENT(?:[.:]$IDENT)*)\s*\(""",
    )
    val assignPattern = Regex(
        """^(\s*)(?:local\s+)?($IDENT(?:\.$IDENT)*)\s*=\s*function\s*\(""",
    )
    val indents = IndentDepth()
    val out = mutableListOf<FlatSymbol>()
    for (i in masked.indices) {
        val line = masked[i]
        val match = matchAt(pattern, line) ?: matchAt(assignPattern, line) ?: continue
        val indent = indentOf(line)
        out += FlatSymbol(
            match.groupValues[2].substringAfterLast('.').substringAfterLast(':'),
            if (indent == 0) SymbolKind.FUNCTION else SymbolKind.METHOD,
            i, columnOf(match, 2), indents.depth(indent),
            match.groupValues[2].substringBeforeLast('.', "").ifEmpty { null },
        )
    }
    return out
}

private fun shellSymbols(masked: List<String>): List<FlatSymbol> {
    val pattern = Regex(
        """^\s*(?:function\s+)?($IDENT)\s*\(\s*\)\s*\{|^\s*function\s+($IDENT)\b""",
    )
    val out = mutableListOf<FlatSymbol>()
    for (i in masked.indices) {
        val match = matchAt(pattern, masked[i]) ?: continue
        val group = if (match.groupValues[1].isNotEmpty()) 1 else 2
        if (match.groupValues[group] in CONTROL_WORDS) continue
        out += FlatSymbol(
            match.groupValues[group], SymbolKind.FUNCTION, i,
            columnOf(match, group), 0, null,
        )
    }
    return out
}

private fun phpSymbols(masked: List<String>): List<FlatSymbol> {
    val depths = braceDepths(masked)
    val typePattern = Regex(
        """^\s*(?:abstract\s+|final\s+|readonly\s+)*(class|interface|trait|enum)\s+($IDENT)""",
    )
    val namespacePattern = Regex("""^\s*namespace\s+($IDENT(?:\\$IDENT)*)""")
    val functionPattern = Regex(
        """^\s*(?:public|private|protected|static|abstract|final|\s)*function\s+&?\s*($IDENT)\s*\(""",
    )
    val out = mutableListOf<FlatSymbol>()
    for (i in masked.indices) {
        val line = masked[i]
        val depth = depths[i]
        val namespace = matchAt(namespacePattern, line)
        if (namespace != null) {
            out += FlatSymbol(
                namespace.groupValues[1], SymbolKind.NAMESPACE, i,
                columnOf(namespace, 1), depth, null,
            )
            continue
        }
        val type = matchAt(typePattern, line)
        if (type != null) {
            out += FlatSymbol(
                type.groupValues[2],
                when (type.groupValues[1]) {
                    "interface" -> SymbolKind.INTERFACE
                    "trait" -> SymbolKind.TRAIT
                    "enum" -> SymbolKind.ENUM
                    else -> SymbolKind.CLASS
                },
                i, columnOf(type, 2), depth, type.groupValues[1],
            )
            continue
        }
        val function = matchAt(functionPattern, line)
        if (function != null) {
            out += FlatSymbol(
                function.groupValues[1],
                if (depth == 0) SymbolKind.FUNCTION else SymbolKind.METHOD,
                i, columnOf(function, 1), depth, null,
            )
        }
    }
    return out
}

private fun haskellSymbols(masked: List<String>): List<FlatSymbol> {
    val declPattern = Regex(
        """^(data|newtype|type|class|instance)\s+(?:$IDENT\s+=>\s*)?([A-Z][A-Za-z0-9_']*)""",
    )
    val modulePattern = Regex("""^module\s+($IDENT(?:\.$IDENT)*)""")
    val signaturePattern = Regex("""^($IDENT)\s*::""")
    val out = mutableListOf<FlatSymbol>()
    for (i in masked.indices) {
        val line = masked[i]
        val module = matchAt(modulePattern, line)
        if (module != null) {
            out += FlatSymbol(
                module.groupValues[1], SymbolKind.MODULE, i,
                columnOf(module, 1), 0, null,
            )
            continue
        }
        val decl = matchAt(declPattern, line)
        if (decl != null) {
            out += FlatSymbol(
                decl.groupValues[2],
                when (decl.groupValues[1]) {
                    "class" -> SymbolKind.TRAIT
                    "type" -> SymbolKind.TYPE
                    else -> SymbolKind.STRUCT
                },
                i, columnOf(decl, 2), 0, decl.groupValues[1],
            )
            continue
        }
        val signature = matchAt(signaturePattern, line)
        if (signature != null) {
            out += FlatSymbol(
                signature.groupValues[1], SymbolKind.FUNCTION, i,
                columnOf(signature, 1), 0, null,
            )
        }
    }
    return out
}

private fun markdownSymbols(
    lines: List<String>,
    startModes: List<LexState.Mode>,
): List<FlatSymbol> {
    val headingPattern = Regex("""^\s{0,3}(#{1,6})\s+(.+?)\s*#*\s*$""")
    val out = mutableListOf<FlatSymbol>()
    for (i in lines.indices) {
        if (startModes[i] == LexState.Mode.FENCE) continue
        val match = matchAt(headingPattern, lines[i]) ?: continue
        out += FlatSymbol(
            match.groupValues[2], SymbolKind.HEADING, i,
            columnOf(match, 2), match.groupValues[1].length - 1,
            "h${match.groupValues[1].length}",
        )
    }
    return out
}

private fun jsonSymbols(lines: List<String>, masked: List<String>): List<FlatSymbol> {
    val depths = braceDepths(masked)
    val keyPattern = Regex("""^\s*"((?:[^"\\]|\\.)*)"\s*:""")
    val out = mutableListOf<FlatSymbol>()
    for (i in lines.indices) {
        val match = matchAt(keyPattern, lines[i]) ?: continue
        // Only structural keys: depth from masked braces, so a key
        // inside a string value never appears (its line is masked).
        out += FlatSymbol(
            match.groupValues[1], SymbolKind.KEY, i,
            columnOf(match, 1), (depths[i] - 1).coerceAtLeast(0), null,
        )
    }
    return out
}

private fun yamlSymbols(lines: List<String>, masked: List<String>): List<FlatSymbol> {
    val keyPattern = Regex("""^(\s*)(?:-\s+)?($IDENT(?:[ .-]$IDENT)*)\s*:(?:\s|$)""")
    val indents = IndentDepth()
    val out = mutableListOf<FlatSymbol>()
    for (i in lines.indices) {
        val match = matchAt(keyPattern, masked[i]) ?: continue
        out += FlatSymbol(
            match.groupValues[2], SymbolKind.KEY, i,
            columnOf(match, 2), indents.depth(indentOf(lines[i])), null,
        )
    }
    return out
}

private fun tomlSymbols(lines: List<String>, masked: List<String>): List<FlatSymbol> {
    val sectionPattern = Regex("""^\s*\[{1,2}\s*([^\]]+?)\s*\]{1,2}\s*$""")
    val keyPattern = Regex("""^\s*($IDENT(?:\.$IDENT)*)\s*=""")
    val out = mutableListOf<FlatSymbol>()
    var inSection = false
    for (i in lines.indices) {
        val section = matchAt(sectionPattern, masked[i])
        if (section != null) {
            inSection = true
            out += FlatSymbol(
                section.groupValues[1], SymbolKind.SECTION, i,
                columnOf(section, 1), 0, null,
            )
            continue
        }
        val key = matchAt(keyPattern, masked[i])
        if (key != null) {
            out += FlatSymbol(
                key.groupValues[1], SymbolKind.KEY, i,
                columnOf(key, 1), if (inSection) 1 else 0, null,
            )
        }
    }
    return out
}

private fun markupSymbols(lines: List<String>, masked: List<String>): List<FlatSymbol> {
    val tagPattern = Regex("""<(/?)([A-Za-z][A-Za-z0-9._:-]*)((?:[^>"']|"[^"]*"|'[^']*')*?)(/?)>""")
    val idPattern = Regex("""\bid\s*=\s*"([^"]*)"""")
    val classPattern = Regex("""\bclass\s*=\s*"([^"]*)"""")
    val voidTags = setOf(
        "area", "base", "br", "col", "embed", "hr", "img", "input",
        "link", "meta", "param", "source", "track", "wbr",
    )
    val stack = mutableListOf<String>()
    val out = mutableListOf<FlatSymbol>()
    for (i in lines.indices) {
        for (match in tagPattern.findAll(lines[i])) {
            // Masked line: a tag inside a comment/string is blanked.
            if (masked[i].getOrNull(match.range.first) != '<') continue
            val closing = match.groupValues[1] == "/"
            val name = match.groupValues[2]
            val selfClosing = match.groupValues[4] == "/" ||
                name.lowercase() in voidTags
            if (closing) {
                val at = stack.indexOfLast { it == name.lowercase() }
                if (at >= 0) {
                    while (stack.size > at) stack.removeAt(stack.lastIndex)
                }
                continue
            }
            val attrs = match.groupValues[3]
            val detail = idPattern.find(attrs)?.let { "#${it.groupValues[1]}" }
                ?: classPattern.find(attrs)?.let {
                    "." + it.groupValues[1].trim().split(Regex("\\s+")).first()
                }
            out += FlatSymbol(
                name, SymbolKind.TAG, i,
                columnOf(match, 2), stack.size, detail,
            )
            if (!selfClosing) stack += name.lowercase()
        }
    }
    return out
}

private fun cssSymbols(masked: List<String>): List<FlatSymbol> {
    val depths = braceDepths(masked)
    val out = mutableListOf<FlatSymbol>()
    for (i in masked.indices) {
        val line = masked[i]
        val brace = line.indexOf('{')
        if (brace < 0) continue
        val selector = line.substring(0, brace).trim()
        if (selector.isEmpty() || selector.contains(';')) continue
        // Declarations never reach here (no brace); at-rules keep
        // their prelude as the name so @media blocks outline too.
        val name = selector.substringBefore(',').trim()
        if (name.isEmpty()) continue
        out += FlatSymbol(
            name, SymbolKind.SELECTOR, i,
            line.indexOf(name), depths[i], null,
        )
    }
    return out
}

private fun sqlSymbols(masked: List<String>): List<FlatSymbol> {
    val pattern = Regex(
        """^\s*CREATE\s+(?:OR\s+REPLACE\s+)?(?:TEMP(?:ORARY)?\s+)?""" +
            """(TABLE|VIEW|INDEX|FUNCTION|PROCEDURE|TRIGGER|SCHEMA|DATABASE|TYPE)\s+""" +
            """(?:IF\s+NOT\s+EXISTS\s+)?"?($IDENT(?:\.$IDENT)?)"?""",
        RegexOption.IGNORE_CASE,
    )
    val out = mutableListOf<FlatSymbol>()
    for (i in masked.indices) {
        val match = matchAt(pattern, masked[i]) ?: continue
        out += FlatSymbol(
            match.groupValues[2],
            when (match.groupValues[1].uppercase()) {
                "TABLE", "VIEW" -> SymbolKind.TABLE
                "FUNCTION", "PROCEDURE", "TRIGGER" -> SymbolKind.FUNCTION
                "SCHEMA", "DATABASE" -> SymbolKind.MODULE
                "TYPE" -> SymbolKind.TYPE
                else -> SymbolKind.KEY
            },
            i, columnOf(match, 2), 0, match.groupValues[1].lowercase(),
        )
    }
    return out
}

private val CONTAINER_KINDS = setOf(
    SymbolKind.MODULE, SymbolKind.NAMESPACE, SymbolKind.CLASS,
    SymbolKind.INTERFACE, SymbolKind.STRUCT, SymbolKind.ENUM,
    SymbolKind.OBJECT, SymbolKind.TRAIT, SymbolKind.FUNCTION,
    SymbolKind.METHOD, SymbolKind.CONSTRUCTOR, SymbolKind.HEADING,
    SymbolKind.SECTION, SymbolKind.TAG, SymbolKind.SELECTOR,
    SymbolKind.TABLE, SymbolKind.KEY,
)

/**
 * Assemble the tree from flat depth-tagged declarations. Body end
 * comes from the fold range starting on the declaration line when
 * one exists (the exact body the core folds); otherwise a container
 * with deeper symbols inside ends before the next symbol at its
 * depth or shallower, and a leaf ends on its own line so sticky
 * scroll never pins a property.
 */
private fun buildTree(
    flat: List<FlatSymbol>,
    lines: List<String>,
    foldEndByStart: Map<Int, Int>,
): List<DocumentSymbol> {
    fun endLine(index: Int): Int {
        val symbol = flat[index]
        foldEndByStart[symbol.line]?.let { return it }
        val hasChildren = index + 1 < flat.size && flat[index + 1].depth > symbol.depth
        if (!hasChildren || symbol.kind !in CONTAINER_KINDS) return symbol.line
        var end = lines.lastIndex
        for (next in index + 1 until flat.size) {
            if (flat[next].depth <= symbol.depth) {
                end = flat[next].line - 1
                break
            }
        }
        while (end > symbol.line && lines[end].isBlank()) end--
        return end
    }
    // Recursive descent over the flat list by depth.
    var cursor = 0
    fun level(depth: Int): List<DocumentSymbol> {
        val out = mutableListOf<DocumentSymbol>()
        while (cursor < flat.size && flat[cursor].depth >= depth) {
            val index = cursor
            val symbol = flat[cursor]
            cursor++
            val children = if (cursor < flat.size && flat[cursor].depth > symbol.depth) {
                level(symbol.depth + 1)
            } else {
                emptyList()
            }
            out += DocumentSymbol(
                name = symbol.name,
                kind = symbol.kind,
                line = symbol.line,
                column = symbol.column,
                endLine = maxOf(endLine(index), children.maxOfOrNull { it.endLine } ?: symbol.line),
                detail = symbol.detail,
                children = children,
            )
        }
        return out
    }
    return level(flat.minOf { it.depth })
}

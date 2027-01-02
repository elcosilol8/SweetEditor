package io.github.rotalexdev.sweeteditor.syntax

import io.github.rotalexdev.sweeteditor.core.Cursor
import io.github.rotalexdev.sweeteditor.core.DocumentHighlight
import io.github.rotalexdev.sweeteditor.core.DocumentHighlightKind
import io.github.rotalexdev.sweeteditor.core.DocumentHighlightProvider
import io.github.rotalexdev.sweeteditor.core.EditorDocument
import io.github.rotalexdev.sweeteditor.core.DocumentSymbol

/**
 * Document highlights (symbol occurrences) derived from the real
 * lexers: occurrences are searched on lines with
 * string/comment/preprocessor spans masked out, so the word inside
 * a comment or string literal never highlights, and the caret word
 * itself must be code, not a string/comment. The occurrence on a
 * declaration line for that name (per [syntaxOutline]) is
 * [DocumentHighlightKind.WRITE], the rest
 * [DocumentHighlightKind.READ] — lexical semantics, not type
 * resolution, but scope-aware: occurrences are restricted to the
 * outline scope that declares the name (a same-name declaration in
 * a sibling function does not highlight), nested scopes that
 * redeclare the name shadow it, and member accesses (`obj.name`)
 * never mix with bare references. Overloads and locals the outline
 * does not model remain the honest limit without a compiler.
 *
 * Language resolution matches [SyntaxHighlighter]: the document's
 * `languageId`, else [defaultLanguage], else no highlights.
 */
public class SyntaxDocumentHighlightProvider(
    /** Language used when a document does not name one. */
    public val defaultLanguage: SyntaxLanguage? = null,
) : DocumentHighlightProvider {
    override fun highlights(
        document: EditorDocument,
        cursor: Cursor,
    ): List<DocumentHighlight> {
        val language = SyntaxLanguage.fromId(document.languageId) ?: defaultLanguage
            ?: return emptyList()
        return syntaxDocumentHighlights(document.lines, language, cursor)
    }
}

/** A [SyntaxDocumentHighlightProvider] sharing this highlighter's language. */
public fun SyntaxHighlighter.documentHighlightProvider(): SyntaxDocumentHighlightProvider =
    SyntaxDocumentHighlightProvider(defaultLanguage)

internal fun syntaxDocumentHighlights(
    lines: List<String>,
    language: SyntaxLanguage,
    cursor: Cursor,
): List<DocumentHighlight> {
    if (cursor.line !in lines.indices) return emptyList()
    val lexer = lexerFor(language)
    val masked = ArrayList<String>(lines.size)
    var state = LexState.Initial
    for (i in lines.indices) {
        val result = lexer.lex(lines[i], i, state)
        masked += maskLine(lines[i], result.spans)
        state = result.endState
    }
    val caretLine = masked[cursor.line]
    val col = cursor.col.coerceIn(0, caretLine.length)
    fun isWordChar(c: Char): Boolean = c.isLetterOrDigit() || c == '_'
    var start = col
    while (start > 0 && isWordChar(caretLine[start - 1])) start--
    var end = col
    while (end < caretLine.length && isWordChar(caretLine[end])) end++
    if (start == end) return emptyList()
    val word = caretLine.substring(start, end)
    if (word.all { it.isDigit() }) return emptyList()
    // Scope-aware occurrence search. The outline tree gives every
    // declaration its parent scope range; the target scope is the
    // parent of the declaration the caret refers to (innermost
    // containing scope wins), so same-name symbols in sibling
    // scopes stay dark and nested redeclarations shadow.
    data class Scoped(val symbol: DocumentSymbol, val parentStart: Int, val parentEnd: Int)
    val scoped = mutableListOf<Scoped>()
    fun walk(symbols: List<DocumentSymbol>, parentStart: Int, parentEnd: Int) {
        for (symbol in symbols) {
            scoped += Scoped(symbol, parentStart, parentEnd)
            walk(symbol.children, symbol.line, symbol.endLine)
        }
    }
    walk(syntaxOutline(lines, language), 0, lines.lastIndex)
    val declarations = scoped.filter { it.symbol.name == word }
    val caretOnDeclaration = declarations.firstOrNull {
        it.symbol.line == cursor.line && start == it.symbol.column
    }
    val targetDeclarations = when {
        caretOnDeclaration != null -> listOf(caretOnDeclaration)
        else -> declarations
            .filter { cursor.line in it.parentStart..it.parentEnd }
            .groupBy { it.parentStart to it.parentEnd }
            .minByOrNull { (range, _) -> range.second - range.first }
            ?.value
            .orEmpty()
    }
    val scopeStart = targetDeclarations.firstOrNull()?.parentStart ?: 0
    val scopeEnd = targetDeclarations.firstOrNull()?.parentEnd ?: lines.lastIndex
    // Nested symbols inside the scope that redeclare the name shadow
    // it for their whole range, unless the caret is inside them.
    val shadowRanges = declarations
        .filter { it !in targetDeclarations }
        .filter { it.parentStart >= scopeStart && it.parentEnd <= scopeEnd }
        .filter { cursor.line !in it.parentStart..it.parentEnd }
        .map { it.parentStart to it.parentEnd }
    val writePositions = targetDeclarations
        .map { it.symbol.line to it.symbol.column }
        .toSet()
    // Member accesses and bare references are different symbols.
    fun isMember(line: String, at: Int): Boolean {
        var i = at - 1
        while (i >= 0 && line[i].isWhitespace()) i--
        return i >= 0 && (line[i] == '.' ||
            (line[i] == ':' && i > 0 && line[i - 1] == ':'))
    }
    val caretIsMember = isMember(caretLine, start) && caretOnDeclaration == null
    val highlights = mutableListOf<DocumentHighlight>()
    for (lineIndex in scopeStart..scopeEnd) {
        if (shadowRanges.any { lineIndex in it.first..it.second }) continue
        val line = masked[lineIndex]
        var from = 0
        while (true) {
            val at = line.indexOf(word, from)
            if (at < 0) break
            val beforeOk = at == 0 || !isWordChar(line[at - 1])
            val after = at + word.length
            val afterOk = after >= line.length || !isWordChar(line[after])
            if (beforeOk && afterOk && isMember(line, at) == caretIsMember) {
                highlights += DocumentHighlight(
                    line = lineIndex,
                    start = at,
                    end = after,
                    kind = if ((lineIndex to at) in writePositions) {
                        DocumentHighlightKind.WRITE
                    } else {
                        DocumentHighlightKind.READ
                    },
                )
            }
            from = at + 1
        }
    }
    // A single occurrence is just the caret word; highlighting it
    // alone is noise, matching editor behavior.
    return if (highlights.size < 2) emptyList() else highlights
}


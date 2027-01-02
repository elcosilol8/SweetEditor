package io.github.rotalexdev.sweeteditor.syntax

import io.github.rotalexdev.sweeteditor.core.Cursor
import io.github.rotalexdev.sweeteditor.core.DocumentHighlight
import io.github.rotalexdev.sweeteditor.core.DocumentHighlightKind
import io.github.rotalexdev.sweeteditor.core.DocumentHighlightProvider
import io.github.rotalexdev.sweeteditor.core.EditorDocument
import io.github.rotalexdev.sweeteditor.core.flattenOutline

/**
 * Document highlights (symbol occurrences) derived from the real
 * lexers: occurrences are searched on lines with
 * string/comment/preprocessor spans masked out, so the word inside
 * a comment or string literal never highlights, and the caret word
 * itself must be code, not a string/comment. The occurrence on a
 * declaration line for that name (per [syntaxOutline]) is
 * [DocumentHighlightKind.WRITE], the rest
 * [DocumentHighlightKind.READ] — lexical semantics, not type
 * resolution: same-name symbols in different scopes highlight
 * together, which is the honest limit without a compiler.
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
    // Declaration lines for this name classify WRITE vs READ.
    val declarationLines = syntaxOutline(lines, language)
        .flattenOutline()
        .filter { it.name == word }
        .map { it.line }
        .toSet()
    val highlights = mutableListOf<DocumentHighlight>()
    for (lineIndex in masked.indices) {
        val line = masked[lineIndex]
        var from = 0
        while (true) {
            val at = line.indexOf(word, from)
            if (at < 0) break
            val beforeOk = at == 0 || !isWordChar(line[at - 1])
            val after = at + word.length
            val afterOk = after >= line.length || !isWordChar(line[after])
            if (beforeOk && afterOk) {
                highlights += DocumentHighlight(
                    line = lineIndex,
                    start = at,
                    end = after,
                    kind = if (lineIndex in declarationLines) {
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


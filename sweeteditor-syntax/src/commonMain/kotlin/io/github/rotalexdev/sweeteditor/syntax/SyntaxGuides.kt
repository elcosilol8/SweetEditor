package io.github.rotalexdev.sweeteditor.syntax

import io.github.rotalexdev.sweeteditor.core.BracketPair
import io.github.rotalexdev.sweeteditor.core.CoreBracketGuide
import io.github.rotalexdev.sweeteditor.core.CoreIndentGuide
import io.github.rotalexdev.sweeteditor.core.CoreTextPosition
import io.github.rotalexdev.sweeteditor.core.Cursor
import io.github.rotalexdev.sweeteditor.core.EditorDocument
import io.github.rotalexdev.sweeteditor.core.StructureProvider
import io.github.rotalexdev.sweeteditor.core.TokenKind

/**
 * Indent guides, bracket-branch guides and caret bracket matching
 * derived from the real lexers, so structure cannot disagree with
 * highlighting: brackets inside strings/comments never match, and
 * heredoc/raw-string bodies contribute no brackets. The compiled
 * core still owns layout and painting; this only supplies the
 * decoration inputs, like [SyntaxFoldProvider] does for folds.
 *
 * Language resolution matches [SyntaxHighlighter]: the document's
 * `languageId`, else [defaultLanguage]. With no known language,
 * indent guides still compute (they only read leading whitespace)
 * but bracket matching returns null rather than guessing which
 * brackets are code. Get one from
 * [SyntaxHighlighter.structureProvider] so highlighting, folding
 * and structure always agree on the language.
 */
public class SyntaxStructureProvider(
    /** Language used when a document does not name one. */
    public val defaultLanguage: SyntaxLanguage? = null,
) : StructureProvider {

    override fun indentGuides(doc: EditorDocument, tabSize: Int): List<CoreIndentGuide> =
        indentGuides(doc.lines, tabSize)

    /** Indent guides for [text] at [tabSize] columns per level. */
    public fun indentGuides(text: String, tabSize: Int): List<CoreIndentGuide> =
        indentGuides(text.split("\n"), tabSize)

    override fun bracketGuides(doc: EditorDocument): List<CoreBracketGuide> {
        val language = languageOf(doc) ?: return emptyList()
        return bracketGuides(doc.lines, language)
    }

    override fun bracketMatch(doc: EditorDocument, cursor: Cursor): BracketPair? {
        val language = languageOf(doc) ?: return null
        return bracketMatch(doc.lines, language, cursor)
    }

    /** Bracket pair touching [cursor] in [text] as [language], or null. */
    public fun bracketMatch(
        text: String,
        language: SyntaxLanguage,
        cursor: Cursor,
    ): BracketPair? = bracketMatch(text.split("\n"), language, cursor)

    /** Every matched bracket pair in [doc], outermost first per position. */
    public fun bracketPairs(doc: EditorDocument): List<BracketPair> {
        val language = languageOf(doc) ?: return emptyList()
        return bracketPairs(doc.lines, language)
    }

    private fun languageOf(doc: EditorDocument): SyntaxLanguage? =
        SyntaxLanguage.fromId(doc.languageId) ?: defaultLanguage
}

/** A [SyntaxStructureProvider] sharing this highlighter's default language. */
public fun SyntaxHighlighter.structureProvider(): SyntaxStructureProvider =
    SyntaxStructureProvider(defaultLanguage)

/**
 * One guide per indent level: a vertical segment at column
 * `level * tabSize` spanning each maximal run of lines indented at
 * least that deep. Blank lines bridge a run (they carry no indent
 * of their own) but never start or end one, and a run needs at
 * least two non-blank lines — a guide beside a single line is
 * noise. Tabs count as [tabSize] visual columns; the guide column
 * is reported in visual columns, matching how the core lays out
 * tab stops.
 */
internal fun indentGuides(lines: List<String>, tabSize: Int): List<CoreIndentGuide> {
    val tab = tabSize.coerceAtLeast(1)
    val indents = lines.map { line ->
        if (line.isBlank()) {
            -1
        } else {
            var visual = 0
            for (c in line) {
                when (c) {
                    ' ' -> visual++
                    '\t' -> visual += tab - (visual % tab)
                    else -> break
                }
            }
            visual
        }
    }
    val maxLevel = (indents.maxOrNull() ?: 0) / tab
    val out = mutableListOf<CoreIndentGuide>()
    for (level in 1..maxLevel) {
        val column = level * tab
        var runStart = -1
        var runEnd = -1
        var nonBlank = 0
        fun flush() {
            if (runStart >= 0 && nonBlank >= 2) {
                out += CoreIndentGuide(
                    CoreTextPosition(runStart, column),
                    CoreTextPosition(runEnd, column),
                )
            }
            runStart = -1
            runEnd = -1
            nonBlank = 0
        }
        for (i in lines.indices) {
            when {
                indents[i] >= column -> {
                    if (runStart < 0) runStart = i
                    runEnd = i
                    nonBlank++
                }
                indents[i] < 0 -> Unit // blank: bridge, do not extend
                else -> flush()
            }
        }
        flush()
    }
    return out.sortedWith(compareBy({ it.start.line }, { it.start.column }))
}

/** Bracket characters that pair up per language family. */
private fun bracketsFor(language: SyntaxLanguage): String = when (language) {
    // Markup pairs by tag, not angle brackets (generics/comparisons
    // in embedded code would false-match); JSON/CSS/TOML have no
    // parenthesized code worth matching.
    SyntaxLanguage.XML, SyntaxLanguage.HTML -> ""
    SyntaxLanguage.JSON, SyntaxLanguage.CSS, SyntaxLanguage.TOML -> "{}[]"
    SyntaxLanguage.MARKDOWN -> "[]()"
    SyntaxLanguage.SQL -> "()"
    else -> "{}[]()"
}

/** One lexed line's masked (string/comment) column ranges. */
private class MaskedLine(val spans: List<io.github.rotalexdev.sweeteditor.core.SyntaxSpan>) {
    fun masked(column: Int): Boolean = spans.any { span ->
        column in span.start until span.end &&
            (span.kind == TokenKind.STRING || span.kind == TokenKind.COMMENT ||
                span.kind == TokenKind.PREPROCESSOR)
    }
}

private fun lexMasked(lines: List<String>, language: SyntaxLanguage): List<MaskedLine> {
    val lexer = lexerFor(language)
    var state = LexState.Initial
    return lines.mapIndexed { i, line ->
        val result = lexer.lex(line, i, state)
        state = result.endState
        MaskedLine(result.spans)
    }
}

/**
 * All matched pairs over unmasked code. A closer matches the
 * nearest unmatched opener of its kind; openers left unmatched
 * inside a matched pair are dropped with it (the same recovery
 * folding uses), so one typo never unbalances the whole file.
 */
internal fun bracketPairs(lines: List<String>, language: SyntaxLanguage): List<BracketPair> {
    val brackets = bracketsFor(language)
    if (brackets.isEmpty()) return emptyList()
    val openers = brackets.filterIndexed { index, _ -> index % 2 == 0 }.toSet()
    val closerOf = brackets.chunked(2).associate { it[1] to it[0] }
    val lexed = lexMasked(lines, language)
    val stack = mutableListOf<Pair<Char, Cursor>>()
    val out = mutableListOf<BracketPair>()
    for (i in lines.indices) {
        val line = lines[i]
        for (col in line.indices) {
            val c = line[col]
            if (c !in brackets || lexed[i].masked(col)) continue
            if (c in openers) {
                stack += c to Cursor(i, col)
            } else {
                val want = closerOf[c]
                val at = stack.indexOfLast { it.first == want }
                if (at >= 0) {
                    out += BracketPair(stack[at].second, Cursor(i, col))
                    while (stack.size > at) stack.removeAt(stack.lastIndex)
                }
            }
        }
    }
    return out.sortedWith(compareBy({ it.open.line }, { it.open.col }))
}

/**
 * The pair touching [cursor]: the bracket at the caret wins, else
 * the bracket immediately before it (the usual editor rule, so
 * typing a closer highlights its opener). A bracket inside a
 * string/comment never matches, on either side.
 */
internal fun bracketMatch(
    lines: List<String>,
    language: SyntaxLanguage,
    cursor: Cursor,
): BracketPair? {
    if (cursor.line !in lines.indices) return null
    val pairs = bracketPairs(lines, language)
    if (pairs.isEmpty()) return null
    val at = Cursor(cursor.line, cursor.col)
    val before = Cursor(cursor.line, cursor.col - 1)
    return pairs.firstOrNull { it.open == at || it.close == at }
        ?: pairs.firstOrNull { it.open == before || it.close == before }
}

/**
 * Bracket-branch guides for switch-like blocks: a multi-line brace
 * pair whose direct children include at least two `case`/`default`
 * labels gets a trunk from the opening brace to the closing brace
 * with a branch to each label. Labels nested in inner blocks are
 * not children of this pair. Languages without switch labels
 * simply produce none.
 */
internal fun bracketGuides(
    lines: List<String>,
    language: SyntaxLanguage,
): List<CoreBracketGuide> {
    if (language in setOf(
            SyntaxLanguage.XML, SyntaxLanguage.HTML, SyntaxLanguage.MARKDOWN,
            SyntaxLanguage.JSON, SyntaxLanguage.TOML, SyntaxLanguage.YAML,
            SyntaxLanguage.PYTHON, SyntaxLanguage.SQL,
        )
    ) {
        return emptyList()
    }
    val pairs = bracketPairs(lines, language)
        .filter { lines[it.open.line].getOrNull(it.open.col) == '{' && it.close.line > it.open.line }
    if (pairs.isEmpty()) return emptyList()
    val lexed = lexMasked(lines, language)
    val label = Regex("""^\s*(case\b|default\s*:)""")
    val out = mutableListOf<CoreBracketGuide>()
    for (pair in pairs) {
        // Direct children only: a label line whose innermost
        // enclosing brace pair is this one.
        val children = mutableListOf<CoreTextPosition>()
        for (i in pair.open.line + 1 until pair.close.line) {
            if (!label.containsMatchIn(lines[i])) continue
            val col = lines[i].indexOfFirst { !it.isWhitespace() }
            if (col < 0 || lexed[i].masked(col)) continue
            // A label inside a nested brace pair belongs to that
            // pair's guide (emitted when that pair is visited).
            val nested = pairs.any { other ->
                other != pair &&
                    other.open.line > pair.open.line &&
                    other.close.line < pair.close.line &&
                    other.open.line < i && other.close.line > i
            }
            if (!nested) children += CoreTextPosition(i, col)
        }
        if (children.size >= 2) {
            out += CoreBracketGuide(
                parent = CoreTextPosition(pair.open.line, pair.open.col),
                end = CoreTextPosition(pair.close.line, pair.close.col),
                children = children,
            )
        }
    }
    return out
}

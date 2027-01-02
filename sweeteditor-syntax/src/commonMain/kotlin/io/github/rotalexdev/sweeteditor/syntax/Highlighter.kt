package io.github.rotalexdev.sweeteditor.syntax

import io.github.rotalexdev.sweeteditor.core.EditorDocument
import io.github.rotalexdev.sweeteditor.core.SyntaxProvider
import io.github.rotalexdev.sweeteditor.core.SyntaxSpan

/**
 * Real syntax highlighting for SweetEditor: incremental line lexers
 * for [SyntaxLanguage] producing [SyntaxSpan]s the view feeds to the
 * compiled core. Why an own lexer instead of a library: the editor
 * needs spans (line/column/kind) on every KMP target including
 * JS/Wasm/iOS, incremental re-lexing after edits, and no Compose
 * coupling in this module; the known KMP highlighters are
 * Compose-`AnnotatedString`-oriented and tree-sitter would add a
 * native grammar per language per target. See docs/SYNTAX.md.
 *
 * ```
 * val highlighter = syntaxHighlighter {
 *     language(SyntaxLanguage.KOTLIN)
 *     theme(SyntaxTheme.Dark)
 * }
 * val provider = highlighter.provider() // SyntaxProvider for the view
 * ```
 */
public class SyntaxHighlighter internal constructor(
    /** Language lexed when a document does not name one. */
    public val defaultLanguage: SyntaxLanguage?,
    /** Theme hosts register style colors from. */
    public val theme: SyntaxTheme,
) {
    /**
     * Full highlight of [doc]. Language resolution: the document's
     * `languageId`, else [defaultLanguage], else no spans (unknown
     * language is plain text, never a guess).
     */
    public fun highlight(doc: EditorDocument): List<SyntaxSpan> {
        val language = SyntaxLanguage.fromId(doc.languageId) ?: defaultLanguage ?: return emptyList()
        return IncrementalHighlighter(language).update(doc.lines)
    }

    /** Full highlight of [text] as [language]. */
    public fun highlight(text: String, language: SyntaxLanguage): List<SyntaxSpan> =
        IncrementalHighlighter(language).update(text.split("\n"))

    /**
     * A stateful [SyntaxProvider] for the view: keeps an
     * [IncrementalHighlighter] per language and re-lexes only from
     * the first changed line until lexer state resynchronizes, so
     * typing in a 100k-line file does not re-lex the file.
     */
    public fun provider(): SyntaxProvider = HighlightingProvider(this)

    public companion object {
        /** Highlighter for [language] with [theme]; DSL-free shortcut. */
        public fun of(
            language: SyntaxLanguage,
            theme: SyntaxTheme = SyntaxTheme.Dark,
        ): SyntaxHighlighter = SyntaxHighlighter(language, theme)
    }
}

/** Builder for [syntaxHighlighter]. */
public class SyntaxHighlighterBuilder internal constructor() {
    private var language: SyntaxLanguage? = null
    private var theme: SyntaxTheme = SyntaxTheme.Dark

    /** Default language for documents without a `languageId`. */
    public fun language(language: SyntaxLanguage): Unit { this.language = language }

    /** Theme hosts register style colors from. */
    public fun theme(theme: SyntaxTheme): Unit { this.theme = theme }

    internal fun build(): SyntaxHighlighter = SyntaxHighlighter(language, theme)
}

/** Builds a [SyntaxHighlighter]; see [SyntaxHighlighter] for an example. */
public fun syntaxHighlighter(
    block: SyntaxHighlighterBuilder.() -> Unit,
): SyntaxHighlighter = SyntaxHighlighterBuilder().apply(block).build()

private class HighlightingProvider(
    private val highlighter: SyntaxHighlighter,
) : SyntaxProvider {
    private var language: SyntaxLanguage? = null
    private var incremental: IncrementalHighlighter? = null

    override fun spans(doc: EditorDocument): List<SyntaxSpan> {
        val resolved = SyntaxLanguage.fromId(doc.languageId)
            ?: highlighter.defaultLanguage
            ?: return emptyList()
        if (resolved != language || incremental == null) {
            language = resolved
            incremental = IncrementalHighlighter(resolved)
        }
        return incremental!!.update(doc.lines)
    }
}

/**
 * Incremental highlighting over a line list. Caches each line's start
 * state and spans; [update] diffs old vs new lines, re-lexes from
 * the first changed line, and stops when a line's start state matches
 * the cached state for the corresponding old line (the rest is
 * reused, shifted by the line-count delta). [lastUpdateLinesLexed]
 * exposes the work done so hosts/tests can prove incrementality.
 */
public class IncrementalHighlighter(
    /** Language this instance lexes; create a new one to switch. */
    public val language: SyntaxLanguage,
) {
    private val lexer: LineLexer = lexerFor(language)
    private var lines: List<String> = emptyList()
    private var startStates: List<LexState> = emptyList()
    private var spansByLine: List<List<SyntaxSpan>> = emptyList()
    private var endStates: List<LexState> = emptyList()

    /** Lines actually lexed by the last [update] call. */
    public var lastUpdateLinesLexed: Int = 0
        private set

    /** Highlights [newLines], reusing cached lines outside the edit. */
    public fun update(newLines: List<String>): List<SyntaxSpan> {
        val oldLines = lines
        var first = 0
        val common = minOf(oldLines.size, newLines.size)
        while (first < common && oldLines[first] == newLines[first]) first++
        var oldLast = oldLines.size - 1
        var newLast = newLines.size - 1
        while (oldLast >= first && newLast >= first &&
            oldLines[oldLast] == newLines[newLast]
        ) {
            oldLast--
            newLast--
        }
        val delta = newLines.size - oldLines.size
        val newStartStates = ArrayList<LexState>(newLines.size)
        val newEndStates = ArrayList<LexState>(newLines.size)
        val newSpans = ArrayList<List<SyntaxSpan>>(newLines.size)
        for (i in 0 until first) {
            newStartStates += startStates[i]
            newEndStates += endStates[i]
            newSpans += spansByLine[i]
        }
        var state = if (first == 0) LexState.Initial else endStates[first - 1]
        var lexed = 0
        var i = first
        while (i < newLines.size) {
            // Resync: beyond the edited region, if this line's start
            // state equals the cached start state of the corresponding
            // old line, every following line highlights identically.
            val oldIndex = i - delta
            if (i > newLast && oldIndex in oldLines.indices &&
                startStates.getOrNull(oldIndex) == state &&
                oldLines[oldIndex] == newLines[i]
            ) {
                for (j in i until newLines.size) {
                    newStartStates += startStates[j - delta]
                    newEndStates += endStates[j - delta]
                    newSpans += spansByLine[j - delta].map { it.copy(line = j) }
                }
                break
            }
            newStartStates += state
            val result = lexer.lex(newLines[i], i, state)
            lexed++
            newEndStates += result.endState
            newSpans += result.spans
            state = result.endState
            i++
        }
        // Defensive copy: hosts may mutate the list they passed.
        lines = newLines.toList()
        startStates = newStartStates
        endStates = newEndStates
        spansByLine = newSpans
        lastUpdateLinesLexed = lexed
        return newSpans.flatten()
    }

}

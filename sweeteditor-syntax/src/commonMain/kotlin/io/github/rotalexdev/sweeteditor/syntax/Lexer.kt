package io.github.rotalexdev.sweeteditor.syntax

import io.github.rotalexdev.sweeteditor.core.SyntaxSpan
import io.github.rotalexdev.sweeteditor.core.TokenKind

/**
 * Line-start lexer state: everything a line's highlighting depends on
 * from previous lines. Incremental re-lexing stops as soon as a line's
 * start state matches the cached one, so this must capture *all*
 * cross-line context (block comments, raw strings, markup tags,
 * markdown fences) and nothing else.
 */
internal data class LexState(
    val mode: Mode = Mode.NORMAL,
    /** Block-comment nesting depth (Kotlin) or fence length (Markdown). */
    val depth: Int = 0,
    /** Raw-string delimiter (C++ `R"delim(`) or fence marker char. */
    val marker: String = "",
) {
    enum class Mode {
        NORMAL, BLOCK_COMMENT, RAW_STRING, TEXT_BLOCK,
        MARKUP_COMMENT, CDATA, MARKUP_TAG, FENCE, CSS_COMMENT,
    }

    companion object {
        val Initial: LexState = LexState()
    }
}

/** Spans of one line (line index filled by caller) plus its end state. */
internal class LineResult(
    val spans: List<SyntaxSpan>,
    val endState: LexState,
)

/** One language lexer: pure line-at-a-time, state in, state out. */
internal fun interface LineLexer {
    fun lex(line: String, lineIndex: Int, start: LexState): LineResult
}

internal fun lexerFor(language: SyntaxLanguage): LineLexer = when (language) {
    SyntaxLanguage.KOTLIN -> CFamilyLexer.kotLin
    SyntaxLanguage.JAVA -> CFamilyLexer.java
    SyntaxLanguage.C -> CFamilyLexer.c
    SyntaxLanguage.CPP -> CFamilyLexer.cpp
    SyntaxLanguage.XML -> MarkupLexer.xml
    SyntaxLanguage.HTML -> MarkupLexer.html
    SyntaxLanguage.JSON -> JsonLexer
    SyntaxLanguage.CSS -> CssLexer
    SyntaxLanguage.MARKDOWN -> MarkdownLexer
}

/** Accumulates non-plain spans for one line, merging adjacent same-kind runs. */
internal class SpanSink(private val lineIndex: Int) {
    private val out = mutableListOf<SyntaxSpan>()

    fun add(start: Int, end: Int, kind: TokenKind) {
        if (end <= start || kind == TokenKind.PLAIN) return
        val last = out.lastOrNull()
        if (last != null && last.kind == kind && last.end == start) {
            out[out.lastIndex] = last.copy(end = end)
        } else {
            out += SyntaxSpan(lineIndex, start, end, kind)
        }
    }

    fun build(): List<SyntaxSpan> = out
}

internal fun Char.isIdentStart(): Boolean = isLetter() || this == '_' || this == '$'

internal fun Char.isIdentPart(): Boolean = isLetterOrDigit() || this == '_' || this == '$'

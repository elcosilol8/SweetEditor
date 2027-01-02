package io.github.rotalexdev.sweeteditor.syntax

import io.github.rotalexdev.sweeteditor.core.SyntaxSpan
import io.github.rotalexdev.sweeteditor.core.TokenKind

/**
 * Line-start lexer state: everything a line's highlighting depends on
 * from previous lines. Incremental re-lexing stops as soon as a line's
 * start state matches the cached one, so this must capture *all*
 * cross-line context (block comments, raw strings, markup tags,
 * markdown fences, embedded-language bodies) and nothing else.
 *
 * Embedded bodies (HTML `<script>`/`<style>`, Markdown fences) carry
 * the [embedded] language plus its own [inner] start state, so an
 * edit inside a script block resynchronizes exactly like a top-level
 * edit and a state change inside the body never leaks into the host
 * language after the closing tag/fence.
 */
internal data class LexState(
    val mode: Mode = Mode.NORMAL,
    /** Block-comment nesting depth, fence length, or YAML block indent. */
    val depth: Int = 0,
    /**
     * Raw-string delimiter (C++ `R"delim(`), fence marker char, markup
     * tag name (with optional `|type` hint), or embedded closing tag.
     */
    val marker: String = "",
    /** Language lexed inside an embedded body, or null for plain text. */
    val embedded: SyntaxLanguage? = null,
    /** Start state of the embedded lexer at this line. */
    val inner: LexState? = null,
) {
    enum class Mode {
        NORMAL, BLOCK_COMMENT, RAW_STRING, TEXT_BLOCK,
        MARKUP_COMMENT, CDATA, MARKUP_TAG, FENCE, CSS_COMMENT, EMBEDDED, HEREDOC,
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
    SyntaxLanguage.JAVASCRIPT -> ScriptLexer.javascript
    SyntaxLanguage.TYPESCRIPT -> ScriptLexer.typescript
    SyntaxLanguage.PYTHON -> ScriptLexer.python
    SyntaxLanguage.RUST -> ScriptLexer.rust
    SyntaxLanguage.GO -> ScriptLexer.go
    SyntaxLanguage.SHELL -> ScriptLexer.shell
    SyntaxLanguage.YAML -> YamlLexer
    SyntaxLanguage.SQL -> ScriptLexer.sql
    SyntaxLanguage.SWIFT -> CFamilyLexer.swift
    SyntaxLanguage.DART -> CFamilyLexer.dart
    SyntaxLanguage.PHP -> ScriptLexer.php
    SyntaxLanguage.RUBY -> ScriptLexer.ruby
    SyntaxLanguage.TOML -> TomlLexer
    SyntaxLanguage.LUA -> ScriptLexer.lua
    SyntaxLanguage.SCALA -> CFamilyLexer.scala
    SyntaxLanguage.GROOVY -> CFamilyLexer.groovy
    SyntaxLanguage.HASKELL -> ScriptLexer.haskell
}

/**
 * Lexes [segment] (a slice of the current line starting at [offset])
 * as [language] and appends its spans shifted by [offset]. Returns
 * the embedded lexer's end state. A null language is plain text: no
 * spans, initial state (unknown embedded types are never guessed).
 */
internal fun lexEmbedded(
    segment: String,
    offset: Int,
    lineIndex: Int,
    sink: SpanSink,
    language: SyntaxLanguage?,
    inner: LexState?,
): LexState {
    if (language == null || segment.isEmpty()) return inner ?: LexState.Initial
    val result = lexerFor(language).lex(segment, lineIndex, inner ?: LexState.Initial)
    for (span in result.spans) {
        sink.add(span.start + offset, span.end + offset, span.kind)
    }
    return result.endState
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

private val PARAMETER_DECLARERS = listOf(
    "fun ", "func ", "function ", "def ", "fn ", "constructor(",
)

/**
 * True when the identifier at [start] sits in a declaration parameter
 * list on this line: a declarer keyword precedes it, its parameter
 * parenthesis is still open, and no body brace intervenes. This is
 * what keeps call arguments (`f(name)`) variables while declaration
 * parameters (`fun f(name: String)`, `def f(name)`) are parameters,
 * without a parser. Multi-line parameter lists after the first line
 * are not claimed.
 */
internal fun isParameterContext(line: String, start: Int): Boolean {
    val prefix = line.substring(0, start)
    val declarer = PARAMETER_DECLARERS
        .map { prefix.lastIndexOf(it) }
        .maxOrNull() ?: -1
    if (declarer < 0) return false
    val open = prefix.indexOf('(', declarer)
    if (open < 0) return false
    val between = prefix.substring(open)
    return ')' !in between && '{' !in between
}

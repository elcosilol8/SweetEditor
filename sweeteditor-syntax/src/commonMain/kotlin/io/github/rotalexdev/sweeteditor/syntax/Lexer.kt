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
    /**
     * Parenthesis depth inside a declaration parameter list carried
     * across lines (1 = directly in the list, >1 = nested default
     * value / call). Zero outside one. This is what lets a parameter
     * on a continuation line classify as PARAMETER exactly like one
     * on the declarer's line.
     */
    val paramDepth: Int = 0,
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
    // Primary constructors / records: `class User(val id: Int)`,
    // `record Point(int x, int y)`. A supertype call after `:` is
    // the known lexical false positive of this rule.
    "class ", "record ",
)

private val PARAMETER_DECLARER_WORDS = setOf(
    "fun", "func", "function", "def", "fn", "constructor",
    "class", "record",
)

/**
 * Tracks declaration parameter lists token by token so the depth
 * survives line breaks through [LexState.paramDepth]. A declarer
 * keyword arms the tracker; the next `(` opens the list (depth 1),
 * nested parentheses (default values, calls, function types) push
 * deeper, and only depth 1 classifies identifiers as parameters —
 * an argument of a call inside a default value stays a variable.
 * A body brace or statement end before any `(` disarms it, so
 * `fun` in a comment-free expression never leaks into a later call.
 */
internal class ParamTracker(startDepth: Int) {
    var depth: Int = startDepth
        private set
    private var pending: Boolean = false

    /** True directly inside the parameter list (not nested in it). */
    val inParams: Boolean get() = depth == 1

    fun word(word: String) {
        if (depth == 0 && word in PARAMETER_DECLARER_WORDS) pending = true
    }

    fun punct(c: Char) {
        when (c) {
            '(' -> if (pending) {
                depth = 1
                pending = false
            } else if (depth > 0) {
                depth++
            }
            ')' -> if (depth > 0) depth--
            '{', ';' -> if (depth == 0) pending = false
        }
    }
}

/**
 * True when the identifier at [start] sits in a declaration parameter
 * list on this line: a declarer keyword precedes it, its parameter
 * parenthesis is still open, and no body brace intervenes. This is
 * what keeps call arguments (`f(name)`) variables while declaration
 * parameters (`fun f(name: String)`, `def f(name)`) are parameters,
 * without a parser. Continuation lines of a multi-line list are
 * covered by [ParamTracker] depth carried in [LexState.paramDepth];
 * this same-line check remains for the declarer's own line.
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

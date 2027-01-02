package io.github.rotalexdev.sweeteditor.textmate

import io.github.rotalexdev.sweeteditor.core.EditorDocument
import io.github.rotalexdev.sweeteditor.core.SyntaxSpan
import io.github.rotalexdev.sweeteditor.core.TokenKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Own invented mini-language grammar ("SweetScript"), written for
 * these tests: no third-party grammar is bundled or copied.
 */
internal val SWEET_SCRIPT_GRAMMAR: String = """
{
  "name": "SweetScript",
  "scopeName": "source.sweetscript",
  "fileTypes": ["sweet"],
  "patterns": [
    { "include": "#comments" },
    { "include": "#string" },
    { "include": "#heredoc" },
    { "include": "#quote" },
    {
      "match": "\\b(fun)\\s+([A-Za-z_]\\w*)",
      "captures": {
        "1": { "name": "keyword.control.sweetscript" },
        "2": { "name": "entity.name.function.sweetscript" }
      }
    },
    {
      "match": "([A-Za-z_]\\w*)(\\s*=\\s*)",
      "captures": {
        "1": { "name": "variable.other.sweetscript" },
        "2": { "name": "keyword.operator.assignment.sweetscript" }
      }
    },
    { "match": "(?i)\\b(val|return|if|else)\\b", "name": "keyword.control.sweetscript" },
    { "match": "\\b(0x\\h+|\\d+(\\.\\d+)?)\\b", "name": "constant.numeric.sweetscript" },
    {
      "match": "[[:alpha:]_][[:alnum:]_]*(?=\\s*\\()",
      "name": "support.function.sweetscript"
    },
    { "match": "\\b[A-Z][A-Za-z]*\\b", "name": "entity.name.type.sweetscript" },
    { "match": "[{}()\\[\\];,]", "name": "punctuation.sweetscript" }
  ],
  "repository": {
    "comments": {
      "patterns": [
        { "include": "#block-comment" },
        { "match": "//.*${'$'}", "name": "comment.line.double-slash.sweetscript" }
      ]
    },
    "block-comment": {
      "name": "comment.block.sweetscript",
      "begin": "/\\*",
      "end": "\\*/",
      "patterns": [ { "include": "#block-comment" } ]
    },
    "string": {
      "name": "string.quoted.double.sweetscript",
      "begin": "\"",
      "end": "\"",
      "patterns": [
        { "match": "\\\\.", "name": "constant.character.escape.sweetscript" }
      ]
    },
    "heredoc": {
      "name": "string.heredoc.sweetscript",
      "begin": "<<([A-Z]+)${'$'}",
      "end": "^\\1${'$'}",
      "beginCaptures": {
        "1": { "name": "entity.name.tag.sweetscript" }
      },
      "endCaptures": {
        "0": { "name": "punctuation.definition.heredoc.sweetscript" }
      }
    },
    "quote": {
      "name": "markup.quote.sweetscript",
      "contentName": "string.unquoted.quote.sweetscript",
      "begin": "^> ",
      "while": "^> ",
      "whileCaptures": {
        "0": { "name": "punctuation.definition.quote.sweetscript" }
      },
      "patterns": [ { "include": "${'$'}self" } ]
    }
  }
}
""".trimIndent()

private fun kindAt(spans: List<SyntaxSpan>, line: Int, col: Int): TokenKind? =
    spans.firstOrNull { it.line == line && col >= it.start && col < it.end }?.kind

private fun highlight(text: String): List<SyntaxSpan> =
    TextMateHighlighter(TextMateGrammar.parse(SWEET_SCRIPT_GRAMMAR)).highlight(text)

class TextMateGrammarTest {

    @Test
    fun parsesMetadata() {
        val grammar = TextMateGrammar.parse(SWEET_SCRIPT_GRAMMAR)
        assertEquals("SweetScript", grammar.name)
        assertEquals("source.sweetscript", grammar.scopeName)
        assertEquals(listOf("sweet"), grammar.fileTypes)
    }

    @Test
    fun matchCapturesAndKinds() {
        val spans = highlight("fun greet(name) {\n  val total = 42 + 0xFF\n  RETURN greet()\n}")
        // fun -> keyword capture, greet -> function capture.
        assertEquals(TokenKind.KEYWORD, kindAt(spans, 0, 0))
        assertEquals(TokenKind.FUNCTION, kindAt(spans, 0, 5))
        assertEquals(TokenKind.PUNCTUATION, kindAt(spans, 0, 16))
        // val keyword (case-insensitive scoped (?i:...)-style directive
        // is exercised on RETURN below), total variable, = operator.
        assertEquals(TokenKind.KEYWORD, kindAt(spans, 1, 2))
        assertEquals(TokenKind.VARIABLE, kindAt(spans, 1, 7))
        assertEquals(TokenKind.OPERATOR, kindAt(spans, 1, 13))
        assertEquals(TokenKind.NUMBER, kindAt(spans, 1, 15))
        assertEquals(TokenKind.NUMBER, kindAt(spans, 1, 21)) // 0xFF via \h
        // RETURN matches (?i) keyword; greet( is a call via POSIX + lookahead.
        assertEquals(TokenKind.KEYWORD, kindAt(spans, 2, 2))
        assertEquals(TokenKind.FUNCTION, kindAt(spans, 2, 10))
    }

    @Test
    fun blockCommentMultilineAndNested() {
        val text = "val a = 1 /* open\nstill /* nested */ comment\nclose */ val b = 2"
        val spans = highlight(text)
        assertEquals(TokenKind.COMMENT, kindAt(spans, 0, 12))
        assertEquals(TokenKind.COMMENT, kindAt(spans, 1, 0))
        assertEquals(TokenKind.COMMENT, kindAt(spans, 1, 20))
        assertEquals(TokenKind.COMMENT, kindAt(spans, 2, 0))
        // After the outer close, code highlights again.
        assertEquals(TokenKind.KEYWORD, kindAt(spans, 2, 9))
        assertEquals(TokenKind.NUMBER, kindAt(spans, 2, 17))
    }

    @Test
    fun stringWithEscapes() {
        val spans = highlight("val s = \"hi \\\"there\\\" \\n\" + \"x\"")
        assertEquals(TokenKind.STRING, kindAt(spans, 0, 9))
        assertEquals(TokenKind.CONSTANT, kindAt(spans, 0, 13)) // \"
        assertEquals(TokenKind.STRING, kindAt(spans, 0, 16))
        assertEquals(TokenKind.CONSTANT, kindAt(spans, 0, 23)) // \n
        assertEquals(TokenKind.STRING, kindAt(spans, 0, 30))
    }

    @Test
    fun heredocEndBackreference() {
        val text = "val body = <<EOF\nhello fun world\nEOF\nval after = 1"
        val spans = highlight(text)
        assertEquals(TokenKind.TAG, kindAt(spans, 0, 13)) // EOF capture
        assertEquals(TokenKind.STRING, kindAt(spans, 1, 0))
        assertEquals(TokenKind.STRING, kindAt(spans, 1, 7)) // fun stays string
        assertEquals(TokenKind.PUNCTUATION, kindAt(spans, 2, 0)) // end capture 0
        assertEquals(TokenKind.KEYWORD, kindAt(spans, 3, 0))
    }

    @Test
    fun whileQuoteContinuesAndEnds() {
        val text = "> quoted val\n> more text\nplain val"
        val spans = highlight(text)
        assertEquals(TokenKind.PUNCTUATION, kindAt(spans, 0, 0))
        assertEquals(TokenKind.STRING, kindAt(spans, 0, 2))
        // Inner patterns ($self) still apply inside the quote.
        assertEquals(TokenKind.KEYWORD, kindAt(spans, 0, 9))
        assertEquals(TokenKind.PUNCTUATION, kindAt(spans, 1, 0))
        assertEquals(TokenKind.STRING, kindAt(spans, 1, 2))
        // Quote ended: no string scope on the plain line.
        assertNull(kindAt(spans, 2, 0))
        assertEquals(TokenKind.KEYWORD, kindAt(spans, 2, 6))
    }

    @Test
    fun capturePositionsWithRepeatedText() {
        // Same text in both captures: ranges must not collapse onto
        // the first occurrence.
        val grammar = TextMateGrammar.parse(
            """
            { "scopeName": "source.test", "patterns": [
              { "match": "(\\w+)(\\s*=\\s*)(\\w+)",
                "captures": {
                  "1": { "name": "variable.other" },
                  "3": { "name": "constant.other" }
                } }
            ] }
            """.trimIndent(),
        )
        val spans = TextMateHighlighter(grammar).highlight("aa = aa")
        assertEquals(TokenKind.VARIABLE, kindAt(spans, 0, 0))
        assertEquals(TokenKind.CONSTANT, kindAt(spans, 0, 5))
    }

    @Test
    fun scopeMappingDefaultsAndOverrides() {
        val mapping = TextMateScopeMapping.Default
        assertEquals(TokenKind.COMMENT, mapping.kindFor("comment.line.double-slash"))
        assertEquals(TokenKind.NUMBER, mapping.kindFor("constant.numeric.hex"))
        assertEquals(TokenKind.CONSTANT, mapping.kindFor("constant.language.boolean"))
        assertEquals(TokenKind.KEYWORD, mapping.kindFor("storage.type.function"))
        assertEquals(TokenKind.TYPE, mapping.kindFor("support.type.builtin"))
        assertEquals(TokenKind.TAG, mapping.kindFor("entity.name.tag.html"))
        assertEquals(TokenKind.ATTRIBUTE, mapping.kindFor("entity.other.attribute-name.html"))
        assertEquals(TokenKind.PARAMETER, mapping.kindFor("variable.parameter.kotlin"))
        assertEquals(TokenKind.VARIABLE, mapping.kindFor("variable.other.readwrite"))
        assertEquals(TokenKind.PROPERTY, mapping.kindFor("variable.other.property"))
        assertEquals(TokenKind.FUNCTION, mapping.kindFor("variable.function"))
        assertEquals(TokenKind.STRING, mapping.kindFor("punctuation.definition.string.begin"))
        assertEquals(TokenKind.COMMENT, mapping.kindFor("punctuation.definition.comment"))
        assertEquals(TokenKind.INVALID, mapping.kindFor("invalid.illegal"))
        assertNull(mapping.kindFor("meta.function.body"))
        assertNull(mapping.kindFor("source.kotlin"))

        val custom = TextMateScopeMapping(
            mapOf("comment" to TokenKind.PLAIN, "meta.function" to TokenKind.FUNCTION),
        )
        assertEquals(TokenKind.PLAIN, custom.kindFor("comment.line"))
        assertEquals(TokenKind.FUNCTION, custom.kindFor("meta.function.body"))
        // Override suppresses comment spans in real highlighting.
        val highlighter = TextMateHighlighter(
            TextMateGrammar.parse(SWEET_SCRIPT_GRAMMAR),
            custom,
        )
        assertNull(kindAt(highlighter.highlight("// note"), 0, 2))
    }

    @Test
    fun incrementalEditRelexesFewLines() {
        val lines = MutableList(1_000) { i -> "val value$i = compute($i) // line $i" }
        val incremental = TextMateHighlighter(
            TextMateGrammar.parse(SWEET_SCRIPT_GRAMMAR),
        ).provider()
        val full = incremental.update(lines)
        assertEquals(1_000, incremental.lastUpdateLinesLexed)
        assertTrue(full.isNotEmpty())

        lines[500] = "val changed = \"new string\""
        val edited = incremental.update(lines)
        assertTrue(
            incremental.lastUpdateLinesLexed <= 3,
            "re-lexed ${incremental.lastUpdateLinesLexed} lines for a one-line edit",
        )
        assertEquals(
            TextMateHighlighter(TextMateGrammar.parse(SWEET_SCRIPT_GRAMMAR))
                .highlight(lines.joinToString("\n")),
            edited,
        )
        // Provider interface over a document snapshot agrees.
        assertEquals(edited, incremental.spans(EditorDocument(lines.joinToString("\n"))))
    }

    @Test
    fun incrementalBlockCommentResync() {
        val lines = MutableList(200) { i -> "val value$i = $i" }
        val incremental = TextMateHighlighter(
            TextMateGrammar.parse(SWEET_SCRIPT_GRAMMAR),
        ).provider()
        incremental.update(lines)
        lines[100] = "/* open"
        lines[103] = "close */ val after = 1"
        val edited = incremental.update(lines)
        assertEquals(
            TextMateHighlighter(TextMateGrammar.parse(SWEET_SCRIPT_GRAMMAR))
                .highlight(lines.joinToString("\n")),
            edited,
        )
        assertTrue(
            incremental.lastUpdateLinesLexed <= 10,
            "re-lexed ${incremental.lastUpdateLinesLexed} lines",
        )
    }

    @Test
    fun emptyMatchPatternTerminates() {
        val grammar = TextMateGrammar.parse(
            """
            { "scopeName": "source.test", "patterns": [
              { "match": "z*", "name": "keyword.other" },
              { "match": "\\w+", "name": "variable.other" }
            ] }
            """.trimIndent(),
        )
        val spans = TextMateHighlighter(grammar).highlight("abc zzz")
        assertTrue(spans.isNotEmpty())
    }

    @Test
    fun invalidJsonIsTypedWithPosition() {
        val error = assertFailsWith<TextMateException> {
            TextMateGrammar.parse("{ \"patterns\": [ }")
        }
        assertTrue(error.position != null)
        assertFailsWith<TextMateException> { TextMateGrammar.parse("not json") }
        assertFailsWith<TextMateException> { TextMateGrammar.parse("{} trailing") }
    }

    @Test
    fun invalidRuleShapesFailLoud() {
        assertFailsWith<TextMateException> {
            TextMateGrammar.parse("""{ "patterns": [ { "begin": "x" } ] }""")
        }
        assertFailsWith<TextMateException> {
            TextMateGrammar.parse(
                """{ "patterns": [ { "match": "x", "begin": "y", "end": "z" } ] }""",
            )
        }
        assertFailsWith<TextMateException> {
            TextMateGrammar.parse("""{ "patterns": [ { "include": "#missing" } ] }""")
        }
        val external = assertFailsWith<TextMateException> {
            TextMateGrammar.parse("""{ "patterns": [ { "include": "source.other" } ] }""")
        }
        assertTrue(external.message!!.contains("source.other"))
    }
}

class TextMateRegexTest {

    private fun grammarWithPattern(patternJson: String): TextMateGrammar =
        TextMateGrammar.parse(
            """{ "scopeName": "source.test", "patterns": [
                 { "match": $patternJson, "name": "keyword.other" } ] }""",
        )

    @Test
    fun unsupportedConstructsFailLoud() {
        val cases = listOf(
            "\"(?>a+)b\"" to "atomic",
            "\"a++\"" to "possessive",
            "\"a*+\"" to "possessive",
            "\"\\\\p{L}+\"" to "Unicode properties",
            "\"a\\\\Kb\"" to "\\K",
            "\"(?(1)a|b)\"" to "conditional",
            "\"(?&name)\"" to "subroutine",
            "\"[a&&b]\"" to "intersection",
            "\"\\\\b{word}\"" to "boundaries",
            "\"[[:^alpha:]]\"" to "negated POSIX",
        )
        for ((pattern, expected) in cases) {
            val error = assertFailsWith<TextMateException>(
                "pattern $pattern should fail",
            ) { grammarWithPattern(pattern) }
            assertTrue(
                error.message!!.contains(expected),
                "message '${error.message}' should mention '$expected'",
            )
        }
    }

    @Test
    fun supportedConstructsMatch() {
        // Leading (?i) directive, named group + \k backreference,
        // lookahead/behind, \A/\z anchors, POSIX classes, \h.
        val grammar = TextMateGrammar.parse(
            """
            { "scopeName": "source.test", "patterns": [
              { "match": "(?i)hello", "name": "keyword.other" },
              { "match": "(?<word>[[:alpha:]]+) \\k<word>", "name": "string.other" },
              { "match": "(?<=\\.)[[:alnum:]]+", "name": "variable.other.property" },
              { "match": "^\\h+${'$'}", "name": "constant.numeric" }
            ] }
            """.trimIndent(),
        )
        val highlighter = TextMateHighlighter(grammar)
        assertEquals(TokenKind.KEYWORD, kindAt(highlighter.highlight("HELLO"), 0, 0))
        assertEquals(TokenKind.STRING, kindAt(highlighter.highlight("echo echo"), 0, 0))
        assertEquals(TokenKind.PROPERTY, kindAt(highlighter.highlight("obj.field"), 0, 4))
        assertEquals(TokenKind.NUMBER, kindAt(highlighter.highlight("deadBEEF"), 0, 0))
    }

    @Test
    fun scopedIgnoreCaseExpands() {
        val grammar = grammarWithPattern("\"(?i:ab)c\"")
        val highlighter = TextMateHighlighter(grammar)
        assertTrue(highlighter.highlight("ABc").isNotEmpty())
        assertTrue(highlighter.highlight("aBc").isNotEmpty())
        assertTrue(highlighter.highlight("ABC").isEmpty())
    }

    @Test
    fun extendedModeIgnoresWhitespace() {
        val grammar = grammarWithPattern("\"(?x) a b # comment\\n c\"")
        val highlighter = TextMateHighlighter(grammar)
        assertTrue(highlighter.highlight("abc").isNotEmpty())
    }
}

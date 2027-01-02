package io.github.rotalexdev.sweeteditor.syntax

import io.github.rotalexdev.sweeteditor.core.TokenKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Embedded-language lexing: HTML script/style bodies and Markdown
 * fences lex as their inner language, with inner cross-line state,
 * and unknown embedded types stay plain/string instead of guessed.
 */
class EmbeddedSyntaxTest {

    private fun golden(language: SyntaxLanguage, text: String): List<Pair<TokenKind, String>> {
        val lines = text.split("\n")
        return SyntaxHighlighter.of(language).highlight(text, language)
            .map { it.kind to lines[it.line].substring(it.start, it.end) }
    }

    @Test
    fun htmlScriptBodyLexesAsJavascript() {
        val spans = golden(
            SyntaxLanguage.HTML,
            "<div>hi</div>\n<script>\nconst total = items.map(x => x * 2); // sum\n" +
                "const label = `total: ${'$'}{total}`;\n</script>\n<p>after</p>",
        )
        assertTrue(TokenKind.TAG to "script" in spans, spans.toString())
        assertTrue(TokenKind.KEYWORD to "const" in spans, spans.toString())
        assertTrue(TokenKind.FUNCTION to "map" in spans, spans.toString())
        assertTrue(TokenKind.NUMBER to "2" in spans, spans.toString())
        assertTrue(TokenKind.COMMENT to "// sum" in spans, spans.toString())
        assertTrue(
            spans.any { it.first == TokenKind.STRING && it.second.contains("total:") },
            spans.toString(),
        )
        // Markup resumes after the closing tag.
        assertTrue(TokenKind.TAG to "p" in spans, spans.toString())
    }

    @Test
    fun htmlScriptSameLineAndTypeHints() {
        val ts = golden(
            SyntaxLanguage.HTML,
            "<script type=\"text/typescript\">interface User { name: string }</script>",
        )
        assertTrue(TokenKind.KEYWORD to "interface" in ts, ts.toString())
        assertTrue(TokenKind.TYPE to "string" in ts, ts.toString())

        val json = golden(
            SyntaxLanguage.HTML,
            "<script type=\"application/json\">{\"count\": 3}</script>",
        )
        assertTrue(TokenKind.PROPERTY to "\"count\"" in json, json.toString())
        assertTrue(TokenKind.NUMBER to "3" in json, json.toString())

        val module = golden(
            SyntaxLanguage.HTML,
            "<script type=\"module\">import { x } from \"./x.js\";</script>",
        )
        assertTrue(TokenKind.KEYWORD to "import" in module, module.toString())
    }

    @Test
    fun htmlStyleBodyLexesAsCss() {
        val spans = golden(
            SyntaxLanguage.HTML,
            "<style>\n.card { color: #fff; margin: 1.5rem; }\n</style>",
        )
        assertTrue(TokenKind.TAG to ".card" in spans, spans.toString())
        assertTrue(TokenKind.PROPERTY to "color" in spans, spans.toString())
        assertTrue(TokenKind.CONSTANT to "#fff" in spans, spans.toString())
        assertTrue(TokenKind.NUMBER to "1.5rem" in spans, spans.toString())
    }

    @Test
    fun htmlUnknownScriptTypeStaysPlain() {
        val spans = golden(
            SyntaxLanguage.HTML,
            "<script type=\"text/plain\">const notCode = 1;</script>",
        )
        assertTrue(spans.none { it.first == TokenKind.KEYWORD }, spans.toString())
        assertTrue(TokenKind.TAG to "script" in spans, spans.toString())
    }

    @Test
    fun htmlScriptInnerBlockCommentDoesNotLeak() {
        val spans = golden(
            SyntaxLanguage.HTML,
            "<script>\n/* open\nstill comment */ const x = 1;\n</script>\n<b>bold</b>",
        )
        assertTrue(TokenKind.COMMENT to "still comment */" in spans, spans.toString())
        assertTrue(TokenKind.KEYWORD to "const" in spans, spans.toString())
        assertTrue(TokenKind.TAG to "b" in spans, spans.toString())
    }

    @Test
    fun markdownFenceLexesEmbeddedLanguage() {
        val spans = golden(
            SyntaxLanguage.MARKDOWN,
            "# Doc\n\n```kotlin\nval count = 42 // answer\n```\n\n" +
                "~~~python\ndef greet(name):\n    return f\"hi {name}\"\n~~~",
        )
        assertTrue(TokenKind.TYPE to "kotlin" in spans, spans.toString())
        assertTrue(TokenKind.KEYWORD to "val" in spans, spans.toString())
        assertTrue(TokenKind.NUMBER to "42" in spans, spans.toString())
        assertTrue(TokenKind.COMMENT to "// answer" in spans, spans.toString())
        assertTrue(TokenKind.KEYWORD to "def" in spans, spans.toString())
        assertTrue(TokenKind.FUNCTION to "greet" in spans, spans.toString())
        assertTrue(TokenKind.KEYWORD to "return" in spans, spans.toString())
    }

    @Test
    fun markdownUnknownFenceStaysStringAndLongFenceNests() {
        val unknown = golden(
            SyntaxLanguage.MARKDOWN,
            "```brainfuck\nval notCode = 1\n```",
        )
        assertTrue(
            unknown.any { it.first == TokenKind.STRING && it.second == "val notCode = 1" },
            unknown.toString(),
        )
        // A four-backtick fence can contain a three-backtick fence.
        val nested = golden(
            SyntaxLanguage.MARKDOWN,
            "````markdown\n```kotlin\nval x = 1\n```\n````\nafter",
        )
        assertTrue(TokenKind.KEYWORD to "val" in nested, nested.toString())
    }

    @Test
    fun embeddedEditResyncsIncrementally() {
        val lines = mutableListOf("<html>", "<script>")
        repeat(200) { lines += "const value$it = compute($it);" }
        lines += "</script>"
        lines += "</html>"
        val incremental = IncrementalHighlighter(SyntaxLanguage.HTML)
        incremental.update(lines)
        lines[100] = "const changed = \"new\";"
        val edited = incremental.update(lines)
        assertTrue(
            incremental.lastUpdateLinesLexed <= 3,
            "re-lexed ${incremental.lastUpdateLinesLexed} lines inside script body",
        )
        assertEquals(
            IncrementalHighlighter(SyntaxLanguage.HTML).update(lines),
            edited,
        )
    }
}

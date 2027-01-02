package io.github.rotalexdev.sweeteditor.textmate

import io.github.rotalexdev.sweeteditor.core.FoldRange
import io.github.rotalexdev.sweeteditor.core.TokenKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * External includes through the registry, firstLineMatch detection
 * and folding markers. Grammars are invented for these tests; no
 * third-party grammar is bundled or copied.
 */
class TextMateRegistryTest {

    private val innerGrammar = """
        {
          "name": "Inner",
          "scopeName": "source.inner",
          "fileTypes": ["inner"],
          "firstLineMatch": "^#!.*\\binner\\b",
          "patterns": [
            { "match": "\\b(innerword)\\b", "name": "keyword.control.inner" }
          ],
          "repository": {
            "numbers": {
              "match": "\\b\\d+\\b",
              "name": "constant.numeric.inner"
            }
          }
        }
    """.trimIndent()

    private val outerGrammar = """
        {
          "name": "Outer",
          "scopeName": "source.outer",
          "fileTypes": ["outer"],
          "foldingStartMarker": "#region",
          "foldingStopMarker": "#endregion",
          "patterns": [
            {
              "name": "meta.embedded.inner",
              "begin": "<inner>",
              "end": "</inner>",
              "patterns": [ { "include": "source.inner" } ]
            },
            { "include": "source.inner#numbers" },
            { "match": "\\b(outerword)\\b", "name": "keyword.control.outer" }
          ]
        }
    """.trimIndent()

    @Test
    fun externalIncludeWholeAndRepository() {
        val registry = TextMateGrammarRegistry()
        registry.register(innerGrammar)
        val grammar = registry.parse(outerGrammar)
        val spans = TextMateHighlighter(grammar)
            .highlight("outerword 42 <inner> innerword </inner>")
        val kinds = spans.map { it.kind }
        assertTrue(TokenKind.KEYWORD in kinds, "spans=$spans")
        assertTrue(TokenKind.NUMBER in kinds, "repository include: spans=$spans")
        // innerword inside the embedded region is keyword via source.inner.
        val innerSpan = spans.firstOrNull { it.start == 21 }
        assertEquals(TokenKind.KEYWORD, innerSpan?.kind, "spans=$spans")
    }

    @Test
    fun externalIncludeWithoutRegistryFails() {
        val error = assertFailsWith<TextMateException> {
            TextMateGrammar.parse(outerGrammar)
        }
        assertTrue("Registry" in (error.message ?: ""), "message=${error.message}")
    }

    @Test
    fun externalIncludeUnknownScopeFails() {
        val registry = TextMateGrammarRegistry()
        val error = assertFailsWith<TextMateException> {
            registry.parse(outerGrammar)
        }
        assertTrue("source.inner" in (error.message ?: ""), "message=${error.message}")
    }

    @Test
    fun mutualIncludesResolve() {
        val a = """
            {
              "scopeName": "source.aaa",
              "patterns": [
                { "match": "\\baaa\\b", "name": "keyword.control.aaa" },
                {
                  "begin": "<b>", "end": "</b>",
                  "patterns": [ { "include": "source.bbb" } ]
                }
              ]
            }
        """.trimIndent()
        val b = """
            {
              "scopeName": "source.bbb",
              "patterns": [
                { "match": "\\bbbb\\b", "name": "constant.numeric.bbb" },
                {
                  "begin": "<a>", "end": "</a>",
                  "patterns": [ { "include": "source.aaa" } ]
                }
              ]
            }
        """.trimIndent()
        val registry = TextMateGrammarRegistry()
        registry.register(a)
        registry.register(b)
        val grammar = registry.grammar("source.aaa")!!
        val spans = TextMateHighlighter(grammar)
            .highlight("aaa <b> bbb <a> aaa </a> </b>")
        assertTrue(spans.count { it.kind == TokenKind.KEYWORD } >= 2, "spans=$spans")
        assertTrue(spans.any { it.kind == TokenKind.NUMBER }, "spans=$spans")
    }

    @Test
    fun detectByExtensionAndFirstLine() {
        val registry = TextMateGrammarRegistry()
        registry.register(innerGrammar)
        registry.register(outerGrammar)
        assertEquals(
            "source.outer",
            registry.detect("main.outer", null)?.scopeName,
        )
        assertEquals(
            "source.inner",
            registry.detect("script", "#!/usr/bin/env inner")?.scopeName,
        )
        assertNull(registry.detect("main.unknown", "plain text"))
    }

    @Test
    fun foldingMarkersPairAsStack() {
        val registry = TextMateGrammarRegistry()
        registry.register(innerGrammar)
        val grammar = registry.parse(outerGrammar)
        assertTrue(grammar.hasFoldingMarkers)
        val lines = listOf(
            "// #region one",
            "outerword",
            "// #region two",
            "outerword",
            "// #endregion",
            "outerword",
            "// #endregion",
            "// #endregion unpaired",
        )
        assertEquals(
            listOf(FoldRange(0, 6), FoldRange(2, 4)),
            grammar.foldRanges(lines),
        )
    }

    @Test
    fun registerRequiresScopeName() {
        val registry = TextMateGrammarRegistry()
        assertFailsWith<TextMateException> {
            registry.register("""{ "patterns": [] }""")
        }
    }
}

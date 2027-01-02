package io.github.rotalexdev.sweeteditor.syntax

import io.github.rotalexdev.sweeteditor.core.Cursor
import io.github.rotalexdev.sweeteditor.core.DocumentHighlightKind
import io.github.rotalexdev.sweeteditor.core.EditorDocument
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SyntaxHighlightsTest {
    private val code = """
        val count = 1
        fun show() {
            println(count) // count in comment
            val label = "count in string"
            count + count
        }
    """.trimIndent()

    @Test
    fun occurrencesSkipStringsAndComments() {
        val provider = SyntaxHighlighter.of(SyntaxLanguage.KOTLIN)
            .documentHighlightProvider()
        val highlights = provider.highlights(EditorDocument(code), Cursor(2, 13))
        // Declaration (WRITE) + println use + two on the last line.
        assertEquals(4, highlights.size)
        assertEquals(DocumentHighlightKind.WRITE, highlights[0].kind)
        assertEquals(0, highlights[0].line)
        assertTrue(highlights.drop(1).all { it.kind == DocumentHighlightKind.READ })
        assertEquals(listOf(0, 2, 4, 4), highlights.map { it.line })
    }

    @Test
    fun caretInStringOrOnKeywordHighlightsNothing() {
        val provider = SyntaxHighlighter.of(SyntaxLanguage.KOTLIN)
            .documentHighlightProvider()
        // Inside the string literal: masked, no word.
        assertEquals(
            emptyList(),
            provider.highlights(EditorDocument(code), Cursor(3, 18)),
        )
        // Single occurrence is noise.
        assertEquals(
            emptyList(),
            provider.highlights(EditorDocument("val unique = 1"), Cursor(0, 5)),
        )
        // Unknown language: never guessed.
        val noLanguage = SyntaxDocumentHighlightProvider()
        assertEquals(
            emptyList(),
            noLanguage.highlights(EditorDocument(code), Cursor(2, 13)),
        )
    }
}

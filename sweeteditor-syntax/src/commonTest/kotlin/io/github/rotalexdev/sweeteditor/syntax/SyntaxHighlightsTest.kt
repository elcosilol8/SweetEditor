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

    @Test
    fun sameNameInSiblingScopeDoesNotHighlight() {
        val scoped = """
            fun first() {
                val total = 1
                println(total)
            }
            fun second() {
                val total = 2
                println(total)
            }
        """.trimIndent()
        val provider = SyntaxHighlighter.of(SyntaxLanguage.KOTLIN)
            .documentHighlightProvider()
        val highlights = provider.highlights(EditorDocument(scoped), Cursor(2, 17))
        assertEquals(listOf(1, 2), highlights.map { it.line })
        assertEquals(DocumentHighlightKind.WRITE, highlights[0].kind)
    }

    @Test
    fun memberAccessDoesNotMixWithBareReference() {
        val members = """
            val count = 1
            fun show(box: Box) {
                println(count)
                println(box.count)
                println(box.count)
            }
        """.trimIndent()
        val provider = SyntaxHighlighter.of(SyntaxLanguage.KOTLIN)
            .documentHighlightProvider()
        val bare = provider.highlights(EditorDocument(members), Cursor(2, 17))
        assertEquals(listOf(0, 2), bare.map { it.line })
        val member = provider.highlights(EditorDocument(members), Cursor(3, 21))
        assertEquals(listOf(3, 4), member.map { it.line })
        assertTrue(member.all { it.kind == DocumentHighlightKind.READ })
    }
}

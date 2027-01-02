package io.github.rotalexdev.sweeteditor.syntax

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class IncrementalTest {

    private fun doc(lines: Int): MutableList<String> =
        MutableList(lines) { i -> "val value$i = compute($i) // line $i" }

    @Test
    fun editInMiddleRelexesOnlyAroundEdit() {
        val lines = doc(10_000)
        val incremental = IncrementalHighlighter(SyntaxLanguage.KOTLIN)
        val full = incremental.update(lines)
        assertEquals(10_000, incremental.lastUpdateLinesLexed)
        assertTrue(full.isNotEmpty())

        lines[5_000] = "val changed = \"new string\""
        val edited = incremental.update(lines)
        assertTrue(
            incremental.lastUpdateLinesLexed <= 3,
            "re-lexed ${incremental.lastUpdateLinesLexed} lines for a one-line edit",
        )
        // Incremental result must equal a from-scratch highlight.
        val scratch = IncrementalHighlighter(SyntaxLanguage.KOTLIN).update(lines)
        assertEquals(scratch, edited)
    }

    @Test
    fun insertAndDeleteLinesShiftSpans() {
        val lines = doc(100)
        val incremental = IncrementalHighlighter(SyntaxLanguage.KOTLIN)
        incremental.update(lines)
        lines.add(10, "fun inserted() {}")
        val afterInsert = incremental.update(lines)
        assertEquals(
            IncrementalHighlighter(SyntaxLanguage.KOTLIN).update(lines),
            afterInsert,
        )
        lines.removeAt(10)
        lines.removeAt(50)
        val afterDelete = incremental.update(lines)
        assertEquals(
            IncrementalHighlighter(SyntaxLanguage.KOTLIN).update(lines),
            afterDelete,
        )
    }

    @Test
    fun openingBlockCommentRelexesUntilResync() {
        val lines = doc(1_000)
        val incremental = IncrementalHighlighter(SyntaxLanguage.KOTLIN)
        incremental.update(lines)
        lines[100] = "/* open"
        lines[103] = "close */ val after = 1"
        val edited = incremental.update(lines)
        assertEquals(
            IncrementalHighlighter(SyntaxLanguage.KOTLIN).update(lines),
            edited,
        )
        assertTrue(
            incremental.lastUpdateLinesLexed < 20,
            "re-lexed ${incremental.lastUpdateLinesLexed} lines",
        )
    }

    @Test
    fun providerIsIncrementalAcrossSnapshots() {
        val provider = SyntaxHighlighter.of(SyntaxLanguage.KOTLIN).provider()
        val lines = doc(5_000)
        val doc1 = io.github.rotalexdev.sweeteditor.core.EditorDocument(
            lines.joinToString("\n"), languageId = "kotlin",
        )
        assertTrue(provider.spans(doc1).isNotEmpty())
        lines[2_500] = "val edited = true"
        val doc2 = io.github.rotalexdev.sweeteditor.core.EditorDocument(
            lines.joinToString("\n"), languageId = "kotlin",
        )
        assertEquals(
            SyntaxHighlighter.of(SyntaxLanguage.KOTLIN).highlight(doc2),
            provider.spans(doc2),
        )
    }
}

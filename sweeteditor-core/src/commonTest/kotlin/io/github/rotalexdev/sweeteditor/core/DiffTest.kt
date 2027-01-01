package io.github.rotalexdev.sweeteditor.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class DiffTest {

    @Test
    fun identicalTextsProduceEmptyDiff() {
        assertTrue(EditorDiff.compute("a\nb\nc", "a\nb\nc").isEmpty)
        assertTrue(EditorDiff.compute("", "").isEmpty)
        // Core line splitting: a trailing terminator leaves a final
        // empty line, so gaining one inserts that empty line; the
        // previously-final line itself is unchanged either way.
        assertEquals(
            listOf(DiffChange(2, listOf(""), 2, emptyList())),
            EditorDiff.compute("a\nb", "a\nb\n").changes,
        )
    }

    @Test
    fun pureAdditionAndRemoval() {
        val added = EditorDiff.compute("a\nc", "a\nb\nc")
        assertEquals(
            listOf(DiffChange(currentStartLine = 1, addedLines = listOf("b"), originalStartLine = 1, removedLines = emptyList())),
            added.changes,
        )
        assertEquals(DiffKind.ADDED, added.changes.single().kind)

        val removed = EditorDiff.compute("a\nb\nc", "a\nc")
        assertEquals(
            listOf(DiffChange(currentStartLine = 1, addedLines = emptyList(), originalStartLine = 1, removedLines = listOf("b"))),
            removed.changes,
        )
        assertEquals(DiffKind.REMOVED, removed.changes.single().kind)
        assertEquals(1, removed.removedLineCount)
        assertEquals(0, removed.addedLineCount)
    }

    @Test
    fun replacementGroupsIntoOneHunk() {
        val diff = EditorDiff.compute("a\nb\nc\nd", "a\nx\ny\nd")
        assertEquals(
            listOf(
                DiffChange(
                    currentStartLine = 1,
                    addedLines = listOf("x", "y"),
                    originalStartLine = 1,
                    removedLines = listOf("b", "c"),
                ),
            ),
            diff.changes,
        )
        assertEquals(DiffKind.MODIFIED, diff.changes.single().kind)
    }

    @Test
    fun separateHunksKeepAlignedGaps() {
        val diff = EditorDiff.compute(
            "1\n2\n3\n4\n5\n6\n7",
            "1\nX\n3\n4\n5\nY\nZ\n7",
        )
        assertEquals(2, diff.changes.size)
        val (first, second) = diff.changes
        assertEquals(1, first.currentStartLine)
        assertEquals(1, first.originalStartLine)
        assertEquals(listOf("X"), first.addedLines)
        assertEquals(listOf("2"), first.removedLines)
        // Second hunk: current lines shifted by the first hunk's net +0,
        // gap of 3 unchanged lines (3,4,5) in both documents.
        assertEquals(5, second.currentStartLine)
        assertEquals(5, second.originalStartLine)
        assertEquals(listOf("Y", "Z"), second.addedLines)
        assertEquals(listOf("6"), second.removedLines)
    }

    @Test
    fun insertionAtStartAndRemovalAtEnd() {
        val diff = EditorDiff.compute("a\nb", "x\na")
        assertEquals(
            listOf(
                DiffChange(0, listOf("x"), 0, emptyList()),
                DiffChange(2, emptyList(), 1, listOf("b")),
            ),
            diff.changes,
        )
    }

    @Test
    fun emptyToTextAndTextToEmpty() {
        // "" is one empty line in core line splitting, so going to "a"
        // replaces that empty line instead of adding before it.
        assertEquals(
            listOf(DiffChange(0, listOf("a"), 0, listOf(""))),
            EditorDiff.compute("", "a").changes,
        )
        assertEquals(
            listOf(DiffChange(0, listOf(""), 0, listOf("a"))),
            EditorDiff.compute("a", "").changes,
        )
    }

    @Test
    fun lineEndingStyleChangeIsAReplacement() {
        val diff = EditorDiff.compute("a\nb\nc", "a\r\nb\nc")
        assertEquals(
            listOf(DiffChange(0, listOf("a"), 0, listOf("a"))),
            diff.changes,
        )
        // CRLF bodies carry no terminator into the model.
        assertEquals(
            listOf(DiffChange(1, listOf("x"), 1, listOf("b"))),
            EditorDiff.compute("a\r\nb\r\nc", "a\r\nx\r\nc").changes,
        )
    }

    @Test
    fun repeatedLinesDiffDeterministically() {
        // Ambiguous alignment must still be a valid, stable diff:
        // applying it to the original yields the current text.
        val original = "x\nx\nx\ny\nx"
        val current = "x\ny\nx\nx\nx"
        val first = EditorDiff.compute(original, current)
        val second = EditorDiff.compute(original, current)
        assertEquals(first, second)
        assertEquals(current, applyToOriginal(original, first))
    }

    @Test
    fun applyingComputedDiffReconstructsCurrent() {
        val cases = listOf(
            "" to "a\nb\nc",
            "a\nb\nc" to "",
            "fun a() {\n  return 1\n}\n" to "fun a() {\n  return 2\n}\n\nfun b() {}\n",
            (1..50).joinToString("\n") { "line $it" } to
                (1..50).joinToString("\n") { if (it % 7 == 0) "changed $it" else "line $it" },
            "a\nb\nc\nd\ne" to "e\nd\nc\nb\na",
        )
        for ((original, current) in cases) {
            val diff = EditorDiff.compute(original, current)
            assertEquals(current, applyToOriginal(original, diff), "original=<$original> current=<$current>")
            // Encoder validation doubles as the invariant check.
            encodeDiffChanges(diff)
        }
    }

    @Test
    fun oversizedMiddleDegradesToSingleReplaceHunk() {
        // 1500 + 1500 changed lines exceed the Myers trace cap; the
        // result must stay valid (one replace hunk), not blow up.
        val original = (1..1500).joinToString("\n") { "old $it" }
        val current = (1..1500).joinToString("\n") { "new $it" }
        val diff = EditorDiff.compute(original, current)
        assertEquals(1, diff.changes.size)
        assertEquals(1500, diff.addedLineCount)
        assertEquals(1500, diff.removedLineCount)
        assertEquals(current, applyToOriginal(original, diff))
    }

    @Test
    fun intraLineSpansMarkDifferingRuns() {
        val diff = EditorDiff.compute(
            "val x = 1\nsame",
            "val x = 2\nsame",
            DiffIntraLineStyles(removedStyleId = 90, addedStyleId = 91),
        )
        val change = diff.changes.single()
        assertEquals(listOf(DiffSpan(0, 8, 9, 90)), change.removedSpans)
        assertEquals(listOf(DiffSpan(0, 8, 9, 91)), change.addedSpans)
        assertEquals(
            listOf(LayerSpan(SpanLayer.OVERLAY, 0, 8, 9, 91)),
            diff.addedLayerSpans(),
        )
    }

    @Test
    fun intraLineSpansPairByIndexAndSkipUnpaired() {
        val diff = EditorDiff.compute(
            "aaa bbb",
            "aaa ccc\nextra line",
            DiffIntraLineStyles(removedStyleId = 1, addedStyleId = 2, layer = SpanLayer.SEMANTIC),
        )
        val change = diff.changes.single()
        assertEquals(listOf(DiffSpan(0, 4, 7, 1, SpanLayer.SEMANTIC)), change.removedSpans)
        assertEquals(listOf(DiffSpan(0, 4, 7, 2, SpanLayer.SEMANTIC)), change.addedSpans)
    }

    @Test
    fun intraLineSpansNeverSplitSurrogatePairs() {
        val diff = EditorDiff.compute(
            "a 😀 b",
            "a 🚀 b",
            DiffIntraLineStyles(removedStyleId = 1, addedStyleId = 2),
        )
        val change = diff.changes.single()
        // Emoji occupy UTF-16 columns 2..4 on both sides.
        assertEquals(listOf(DiffSpan(0, 2, 4, 1)), change.removedSpans)
        assertEquals(listOf(DiffSpan(0, 2, 4, 2)), change.addedSpans)
    }

    @Test
    fun intraLineStylesMustBeNonNegative() {
        assertFailsWith<IllegalArgumentException> {
            EditorDiff.compute("a", "b", DiffIntraLineStyles(removedStyleId = -1, addedStyleId = 0))
        }
    }

    /** Rebuilds the current text from [original] plus [diff], checking hunk alignment. */
    private fun applyToOriginal(original: String, diff: EditorDiff): String {
        val originalLines = original.split("\n")
        val out = ArrayList<String>()
        var originalLine = 0
        for (change in diff.changes) {
            while (originalLine < change.originalStartLine) {
                out += originalLines[originalLine]
                originalLine++
            }
            assertEquals(
                change.removedLines,
                originalLines.subList(change.originalStartLine, change.originalEndLine),
            )
            out += change.addedLines
            originalLine = change.originalEndLine
        }
        while (originalLine < originalLines.size) {
            out += originalLines[originalLine]
            originalLine++
        }
        return out.joinToString("\n")
    }
}

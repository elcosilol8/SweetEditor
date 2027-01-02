package io.github.rotalexdev.sweeteditor.compose

import io.github.rotalexdev.sweeteditor.core.Diagnostic
import io.github.rotalexdev.sweeteditor.core.DiagnosticSeverity
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DiagnosticsAtTest {
    private val warning = Diagnostic(2, 4, 9, DiagnosticSeverity.WARNING, "unused", "lint")
    private val error = Diagnostic(2, 6, 12, DiagnosticSeverity.ERROR, "unresolved")
    private val otherLine = Diagnostic(5, 0, 3, DiagnosticSeverity.ERROR, "elsewhere")
    private val zeroWidth = Diagnostic(2, 20, 20, DiagnosticSeverity.HINT, "here")
    private val all = listOf(warning, otherLine, zeroWidth, error)

    @Test
    fun caretInsideRangeMatchesMostSevereFirst() {
        assertEquals(listOf(error, warning), diagnosticsAt(all, line = 2, column = 7))
    }

    @Test
    fun endColumnIsInclusiveButOutsideDoesNotMatch() {
        assertEquals(listOf(warning), diagnosticsAt(all, line = 2, column = 4))
        assertEquals(listOf(error), diagnosticsAt(all, line = 2, column = 12))
        assertEquals(emptyList(), diagnosticsAt(all, line = 2, column = 3))
        assertEquals(emptyList(), diagnosticsAt(all, line = 2, column = 13))
        assertEquals(emptyList(), diagnosticsAt(all, line = 3, column = 7))
    }

    @Test
    fun zeroWidthMatchesOnlyItsColumn() {
        assertEquals(listOf(zeroWidth), diagnosticsAt(all, line = 2, column = 20))
        assertEquals(emptyList(), diagnosticsAt(all, line = 2, column = 21))
    }
}

class AdjacentDiagnosticTest {
    private val first = Diagnostic(0, 2, 5, DiagnosticSeverity.WARNING, "a")
    private val sameStart = Diagnostic(0, 2, 8, DiagnosticSeverity.ERROR, "b")
    private val second = Diagnostic(3, 0, 4, DiagnosticSeverity.INFO, "c")
    private val third = Diagnostic(9, 10, 12, DiagnosticSeverity.HINT, "d")
    private val all = listOf(third, first, second, sameStart)

    @Test
    fun forwardWalksInDocumentOrderAndWraps() {
        assertEquals(second, adjacentDiagnostic(all, 0, 2, forward = true))
        assertEquals(third, adjacentDiagnostic(all, 3, 0, forward = true))
        // Wraps to the first stop; same-start group resolves to the
        // most severe diagnostic there.
        assertEquals(sameStart, adjacentDiagnostic(all, 9, 10, forward = true))
        assertEquals(sameStart, adjacentDiagnostic(all, 0, 0, forward = true))
    }

    @Test
    fun backwardWalksInDocumentOrderAndWraps() {
        assertEquals(second, adjacentDiagnostic(all, 9, 10, forward = false))
        assertEquals(sameStart, adjacentDiagnostic(all, 3, 0, forward = false))
        assertEquals(third, adjacentDiagnostic(all, 0, 2, forward = false))
    }

    @Test
    fun singleDiagnosticWrapsToItselfAndEmptyIsNull() {
        assertEquals(first, adjacentDiagnostic(listOf(first), 0, 2, forward = true))
        assertEquals(first, adjacentDiagnostic(listOf(first), 0, 2, forward = false))
        assertNull(adjacentDiagnostic(emptyList(), 0, 0, forward = true))
        assertNull(adjacentDiagnostic(emptyList(), 0, 0, forward = false))
    }
}

class DiagnosticCardOffsetTest {
    private fun offset(
        anchorX: Float = 100f,
        lineTop: Float = 200f,
        lineBottom: Float = 220f,
    ) = diagnosticCardOffset(
        anchorX = anchorX,
        lineTop = lineTop,
        lineBottom = lineBottom,
        cardWidth = 320f,
        cardHeight = 120f,
        viewportWidth = 400f,
        viewportHeight = 800f,
        gap = 8f,
        margin = 8f,
    )

    @Test
    fun floatsBelowCaretLineAtCaretX() {
        val o = offset()
        assertEquals(72f, o.x) // clamped: 400 - 320 - 8
        assertEquals(228f, o.y)
        assertEquals(40f, offset(anchorX = 40f).x)
    }

    @Test
    fun flipsAboveLineNearBottomEdge() {
        val o = offset(lineTop = 740f, lineBottom = 760f)
        assertEquals(612f, o.y) // 740 - 120 - 8
    }

    @Test
    fun clampsInsideViewportAtCorners() {
        assertEquals(8f, offset(anchorX = 0f).x)
        assertEquals(72f, offset(anchorX = 400f).x)
        // Card taller than the space above too: pinned to the margin.
        assertEquals(8f, offset(lineTop = 100f, lineBottom = 790f).y)
    }
}

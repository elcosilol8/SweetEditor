package io.github.rotalexdev.sweeteditor.core

import kotlin.test.Test
import kotlin.test.assertEquals

class NavigationTest {
    private val doc = EditorDocument("val total = a + b\nsecond line here\nthird")

    @Test
    fun wordBoundaryBeforeSkipsWhitespaceAndPunctuationRuns() {
        assertEquals(Cursor(0, 16), doc.wordBoundaryBefore(Cursor(0, 17)))
        assertEquals(Cursor(0, 14), doc.wordBoundaryBefore(Cursor(0, 16)))
        assertEquals(Cursor(0, 14), doc.wordBoundaryBefore(Cursor(0, 15)))
        assertEquals(Cursor(0, 10), doc.wordBoundaryBefore(Cursor(0, 12)))
        assertEquals(Cursor(0, 4), doc.wordBoundaryBefore(Cursor(0, 9)))
        assertEquals(Cursor(0, 0), doc.wordBoundaryBefore(Cursor(0, 0)))
        assertEquals(Cursor(0, 16), doc.wordBoundaryBefore(Cursor(1, 0)))
    }

    @Test
    fun wordBoundaryAfterLandsOnRunEnds() {
        assertEquals(Cursor(0, 3), doc.wordBoundaryAfter(Cursor(0, 0)))
        assertEquals(Cursor(0, 9), doc.wordBoundaryAfter(Cursor(0, 3)))
        assertEquals(Cursor(0, 11), doc.wordBoundaryAfter(Cursor(0, 9)))
        assertEquals(Cursor(2, 5), doc.wordBoundaryAfter(Cursor(2, 5)))
    }

    @Test
    fun pageCursorClampsLineAndColumn() {
        assertEquals(Cursor(1, 3), doc.pageCursor(Cursor(0, 3), pages = 1, pageLines = 1))
        assertEquals(Cursor(2, 5), doc.pageCursor(Cursor(0, 17), pages = 1, pageLines = 40))
        assertEquals(Cursor(0, 3), doc.pageCursor(Cursor(1, 3), pages = -1, pageLines = 0))
    }
}

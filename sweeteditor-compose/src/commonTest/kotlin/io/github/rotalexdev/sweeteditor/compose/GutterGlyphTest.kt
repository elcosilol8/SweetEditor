package io.github.rotalexdev.sweeteditor.compose

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class GutterGlyphTest {
    @Test
    fun mappedGlyphWinsAndUnmappedFallsBackToDot() {
        val glyphs = mapOf(1 to "●", 2 to "⚠")
        assertEquals("●", gutterGlyphFor(1, glyphs))
        assertEquals("⚠", gutterGlyphFor(2, glyphs))
        assertNull(gutterGlyphFor(3, glyphs))
        assertNull(gutterGlyphFor(1, emptyMap()))
    }

    @Test
    fun blankMappingCountsAsUnmapped() {
        assertNull(gutterGlyphFor(1, mapOf(1 to "")))
        assertNull(gutterGlyphFor(1, mapOf(1 to "  ")))
    }
}

package io.github.rotalexdev.sweeteditor.compose

import io.github.rotalexdev.sweeteditor.core.CoreScrollbar
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ScrollbarPaintTest {
    private fun bar(
        visible: Boolean = true,
        alpha: Float = 1f,
        thumbActive: Boolean = false,
    ): CoreScrollbar = CoreScrollbar(
        visible = visible,
        alpha = alpha,
        thumbActive = thumbActive,
        trackX = 90f, trackY = 0f, trackWidth = 10f, trackHeight = 100f,
        thumbX = 90f, thumbY = 10f, thumbWidth = 10f, thumbHeight = 30f,
    )

    @Test
    fun visibleBarPaintsFaintTrackAndStrongerThumb() {
        val paint = scrollbarPaint(bar())
        assertEquals(0.18f, paint?.trackAlpha)
        assertEquals(0.6f, paint?.thumbAlpha)
    }

    @Test
    fun draggedThumbPaintsStrongest() {
        assertEquals(0.9f, scrollbarPaint(bar(thumbActive = true))?.thumbAlpha)
    }

    @Test
    fun transientAlphaScalesBothRects() {
        val paint = scrollbarPaint(bar(alpha = 0.5f))
        assertEquals(0.09f, paint?.trackAlpha)
        assertEquals(0.3f, paint?.thumbAlpha)
    }

    @Test
    fun hiddenOrFadedBarPaintsNothing() {
        assertNull(scrollbarPaint(bar(visible = false)))
        assertNull(scrollbarPaint(bar(alpha = 0f)))
        assertNull(scrollbarPaint(bar(alpha = Float.NaN)))
    }

    @Test
    fun alphaAboveOneClamps() {
        val paint = scrollbarPaint(bar(alpha = 2f))
        assertEquals(0.18f, paint?.trackAlpha)
        assertEquals(0.6f, paint?.thumbAlpha)
    }
}

package io.github.rotalexdev.sweeteditor.native

import io.github.rotalexdev.sweeteditor.core.GotoBehavior
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

private class FarGotoMeasurer : NativeTextMeasurer {
    override fun measureTextWidth(text: String, fontStyle: Int): Float = text.length * 8f
    override fun measureInlayHintWidth(text: String): Float = text.length * 8f
    override fun measureIconWidth(iconId: Int): Float = 8f
    override fun fontMetrics(): FloatArray = floatArrayOf(-11f, 3f)
}

class FarGotoTest {
    @Test
    fun estimatedScrollYHonoursBehaviorAndClamps() {
        // 20px lines, 600px viewport: line 100 sits at y=2000.
        assertEquals(2000f, estimatedScrollYForLine(100, 20f, 600f, GotoBehavior.TOP))
        assertEquals(2000f - 290f, estimatedScrollYForLine(100, 20f, 600f, GotoBehavior.CENTER))
        assertEquals(2000f - 580f, estimatedScrollYForLine(100, 20f, 600f, GotoBehavior.BOTTOM))
        // Near the top the estimate never goes negative.
        assertEquals(0f, estimatedScrollYForLine(2, 20f, 600f, GotoBehavior.BOTTOM))
        assertEquals(0f, estimatedScrollYForLine(-5, 20f, 600f, GotoBehavior.TOP))
    }

    @Test
    fun farGotoNeedsFarTargetAndFarDistance() {
        assertTrue(isFarGoto(fromLine = 0, toLine = 50_000))
        assertTrue(isFarGoto(fromLine = 50_000, toLine = 60_000))
        // Near jumps stay exact.
        assertFalse(isFarGoto(fromLine = 0, toLine = 100))
        // Far down but near the caret: neighbourhood already laid out.
        assertFalse(isFarGoto(fromLine = 49_900, toLine = 50_000))
        // Back to the top is never far: the scan is 0..target, tiny.
        assertFalse(isFarGoto(fromLine = 50_000, toLine = 0))
        // Custom threshold is honoured on both conditions.
        assertTrue(isFarGoto(fromLine = 0, toLine = 11, thresholdLines = 10))
        assertFalse(isFarGoto(fromLine = 5, toLine = 11, thresholdLines = 10))
    }

    @Test
    fun gotoPositionFastLandsCaretAndViewportOnFarLine() {
        val load = SweetEditorNative.load()
        val text = buildString {
            repeat(20_000) { i ->
                if (i > 0) append('\n')
                append("val value").append(i)
            }
        }
        val session = try {
            createNativeEditorSession(text, FarGotoMeasurer())
        } catch (e: IllegalStateException) {
            assertTrue(!load.available, "session threw but load reported available: ${load.detail}")
            return
        }
        assertNotNull(session)
        session.use { s ->
            s.setViewport(800, 600)
            assertNotNull(s.renderModel())

            // Far jump takes the estimated path and still lands the
            // caret exactly, with the target inside the frame.
            assertTrue(s.gotoPositionFast(15_000, 4), "far jump must use the estimated path")
            assertEquals(15_000, s.cursorLine)
            assertEquals(4, s.cursorColumn)
            val model = assertNotNull(s.renderModel())
            assertTrue(
                model.lines.any { it.logicalLine == 15_000 },
                "target line must be in frame, got ${model.lines.firstOrNull()?.logicalLine}" +
                    "..${model.lines.lastOrNull()?.logicalLine}",
            )

            // Near jump stays on the exact core path.
            assertFalse(s.gotoPositionFast(15_010, 0), "near jump must stay exact")
            assertEquals(15_010, s.cursorLine)

            // Far scroll without caret move, then back near the top.
            assertTrue(s.scrollToLineFast(19_000), "far scroll must use the estimated path")
            assertEquals(15_010, s.cursorLine, "scrollToLineFast must not move the caret")
            val scrolled = assertNotNull(s.renderModel())
            assertTrue(
                scrolled.lines.any { it.logicalLine in 18_900..19_100 },
                "scrolled frame must cover the target neighbourhood, got " +
                    "${scrolled.lines.firstOrNull()?.logicalLine}..${scrolled.lines.lastOrNull()?.logicalLine}",
            )
            assertFalse(s.scrollToLineFast(0), "scroll to top must stay exact")

            // Out-of-range targets clamp instead of failing.
            assertTrue(s.gotoPositionFast(999_999, 0))
            assertEquals(19_999, s.cursorLine)
        }
    }

    @Test
    fun scrollCorrectionOnlyOnRealDrift() {
        // Landed exactly where TOP wants it: no correction.
        assertEquals(0f, gotoScrollCorrectionPx(0f, 20f, 600f, GotoBehavior.TOP))
        assertEquals(0f, gotoScrollCorrectionPx(0.5f, 20f, 600f, GotoBehavior.TOP))
        // Drifted 120px below the top: scroll down by the delta.
        assertEquals(120f, gotoScrollCorrectionPx(120f, 20f, 600f, GotoBehavior.TOP))
        // CENTER wants the row at (600-20)/2 = 290.
        assertEquals(0f, gotoScrollCorrectionPx(290f, 20f, 600f, GotoBehavior.CENTER))
        assertEquals(-90f, gotoScrollCorrectionPx(200f, 20f, 600f, GotoBehavior.CENTER))
        // BOTTOM wants it at 580; overshoot below the viewport corrects down.
        assertEquals(70f, gotoScrollCorrectionPx(650f, 20f, 600f, GotoBehavior.BOTTOM))
    }
}

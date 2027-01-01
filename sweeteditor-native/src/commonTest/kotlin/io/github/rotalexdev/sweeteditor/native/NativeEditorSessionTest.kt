package io.github.rotalexdev.sweeteditor.native

import io.github.rotalexdev.sweeteditor.core.FoldRange
import io.github.rotalexdev.sweeteditor.core.SyntaxSpan
import io.github.rotalexdev.sweeteditor.core.TokenKind
import io.github.rotalexdev.sweeteditor.core.encodeBatchLineSpans
import io.github.rotalexdev.sweeteditor.core.encodeFoldRegions
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class FakeMeasurer : NativeTextMeasurer {
    override fun measureTextWidth(text: String, fontStyle: Int): Float = text.length * 8f
    override fun measureInlayHintWidth(text: String): Float = text.length * 8f
    override fun measureIconWidth(iconId: Int): Float = 8f
    override fun fontMetrics(): FloatArray = floatArrayOf(-11f, 3f)
}

class NativeEditorSessionTest {
    @Test
    fun sessionEditsAndRendersThroughNativeCore() {
        val load = SweetEditorNative.load()
        assertTrue(load.detail.isNotEmpty())
        val session = try {
            createNativeEditorSession("val x = 1\n// hi", FakeMeasurer())
        } catch (e: IllegalStateException) {
            // No Kotlin fallback: a missing native library must fail loud,
            // and only when the probe also reports it unavailable.
            assertTrue(!load.available, "session threw but load reported available: ${load.detail}")
            return
        }
        assertNotNull(session)
        session.use { s ->
            assertEquals("val x = 1\n// hi", s.text)
            s.setViewport(800, 600)
            s.registerTextStyle(1, 0xFF000000.toInt(), 0, 0)
            s.setBatchLineSpans(
                encodeBatchLineSpans(listOf(SyntaxSpan(0, 0, 3, TokenKind.KEYWORD))) { 1 },
            )
            s.setFoldRegions(encodeFoldRegions(listOf(FoldRange(0, 1)), emptySet()))
            assertNotNull(s.renderModel(), "render model must decode after viewport is set")

            s.setCursor(0, 0)
            assertEquals(0, s.cursorLine)
            assertEquals(0, s.cursorColumn)
            s.insertText("X")
            assertTrue(s.text.startsWith("Xval"), "insert must reach the core document: ${s.text}")
            s.backspace()
            assertEquals("val x = 1\n// hi", s.text)
            s.undo()
            assertTrue(s.text.startsWith("Xval"), "undo must restore the deleted text: ${s.text}")
            s.redo()
            assertEquals("val x = 1\n// hi", s.text)

            s.selectAll()
            val selection = assertNotNull(s.selection)
            assertEquals(4, selection.size)
            s.moveCursor(0, false)
            s.setReadOnly(true)
            s.setReadOnly(false)
            s.toggleFold(0)
            s.toggleFold(0)
            s.deleteForward()
        }
        // After close: no crash, empty getters, idempotent close.
        session.close()
        assertEquals("", session.text)
        assertNull(session.selection)
        assertNull(session.renderModel())
        session.insertText("ignored")
    }
}

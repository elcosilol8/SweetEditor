package io.github.rotalexdev.sweeteditor.native

import io.github.rotalexdev.sweeteditor.core.CurrentLineMode
import io.github.rotalexdev.sweeteditor.core.EditorOptions
import io.github.rotalexdev.sweeteditor.core.ScrollbarConfig
import io.github.rotalexdev.sweeteditor.core.ScrollbarMode
import io.github.rotalexdev.sweeteditor.core.decodeLayoutMetrics
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

private class OptionsFakeMeasurer : NativeTextMeasurer {
    override fun measureTextWidth(text: String, fontStyle: Int): Float = text.length * 8f
    override fun measureInlayHintWidth(text: String): Float = text.length * 8f
    override fun measureIconWidth(iconId: Int): Float = 8f
    override fun fontMetrics(): FloatArray = floatArrayOf(-11f, 3f)
}

class EditorOptionsApplyTest {
    @Test
    fun createTimePayloadEncodesFlingAndRevealFields() {
        // Header order: f32 touch_slop, i64 double_tap, i64 long_press,
        // f32 fling_friction, f32 fling_min, f32 fling_max,
        // u64 max_undo, i64 key_chord, bool_u8 reveal. 49 bytes total.
        val payload = encodeEditorOptions(
            EditorOptions(
                flingFriction = 2.5f,
                flingMinVelocity = 25f,
                flingMaxVelocity = 4000f,
                revealSelectionEndOnSelectAll = true,
            ),
        )
        assertEquals(49, payload.size)
        assertEquals(2.5f, f32At(payload, 20))
        assertEquals(25f, f32At(payload, 24))
        assertEquals(4000f, f32At(payload, 28))
        assertEquals(1, payload[48].toInt())
        // Defaults keep the documented core values.
        val defaults = encodeEditorOptions(EditorOptions())
        assertEquals(3.5f, f32At(defaults, 20))
        assertEquals(50f, f32At(defaults, 24))
        assertEquals(8000f, f32At(defaults, 28))
        assertEquals(0, defaults[48].toInt())
    }

    private fun f32At(payload: ByteArray, offset: Int): Float {
        var bits = 0
        for (i in 0 until 4) bits = bits or ((payload[offset + i].toInt() and 0xFF) shl (8 * i))
        return Float.fromBits(bits)
    }

    @Test
    fun optionDefaultsMatchFreshCoreSession() {
        // applyOptions(EditorOptions()) must not change a fresh core:
        // every host default has to equal the core's own default, or
        // wiring a new field silently changes behavior for all hosts.
        val load = SweetEditorNative.load()
        val session = try {
            createNativeEditorSession("    x\nval y = 2", OptionsFakeMeasurer())
        } catch (e: IllegalStateException) {
            assertTrue(!load.available, "session threw but load reported available: ${load.detail}")
            return
        }
        assertNotNull(session)
        session.use { s ->
            s.setViewport(800, 600)
            val defaults = EditorOptions()
            val model = assertNotNull(s.renderModel())
            assertEquals(
                defaults.currentLineMode.ordinal,
                model.currentLineRenderMode,
                "core current-line default differs from EditorOptions default",
            )
            assertEquals(
                defaults.showSplitLine,
                model.splitLineVisible,
                "core split-line default differs from EditorOptions default",
            )
            val metrics = decodeLayoutMetrics(assertNotNull(s.layoutMetricsPayload()))
            assertEquals(defaults.lineSpacingAddPx, metrics.lineSpacingAdd, "actual add=${metrics.lineSpacingAdd} mult=${metrics.lineSpacingMult} pad=${metrics.contentStartPadding}")
            assertEquals(defaults.lineSpacingMultiplier, metrics.lineSpacingMult)
            assertEquals(defaults.contentStartPaddingPx, metrics.contentStartPadding)
            // Backspace-unindent default, observed through behavior:
            // one indent level (tabSize spaces) vs one character.
            s.setCursor(0, 4)
            s.backspace()
            assertEquals(
                if (defaults.backspaceUnindent) "x\nval y = 2" else "   x\nval y = 2",
                s.text,
                "core backspace-unindent default differs from EditorOptions default",
            )
        }
    }

    @Test
    fun applyOptionsForwardsNewLiveSetters() {
        val load = SweetEditorNative.load()
        val session = try {
            createNativeEditorSession("    x\nval y = 2", OptionsFakeMeasurer())
        } catch (e: IllegalStateException) {
            assertTrue(!load.available, "session threw but load reported available: ${load.detail}")
            return
        }
        assertNotNull(session)
        session.use { s ->
            s.setViewport(800, 600)
            s.applyOptions(
                EditorOptions(
                    currentLineMode = CurrentLineMode.BORDER,
                    showSplitLine = false,
                    backspaceUnindent = false,
                    scale = 1.25f,
                    lineSpacingAddPx = 2f,
                    lineSpacingMultiplier = 1.5f,
                    contentStartPaddingPx = 6f,
                ),
            )
            val model = assertNotNull(s.renderModel())
            assertEquals(CurrentLineMode.BORDER.ordinal, model.currentLineRenderMode)
            assertFalse(model.splitLineVisible)
            val metrics = decodeLayoutMetrics(assertNotNull(s.layoutMetricsPayload()))
            assertEquals(2f, metrics.lineSpacingAdd)
            assertEquals(1.5f, metrics.lineSpacingMult)
            assertEquals(6f, metrics.contentStartPadding)

            // Backspace-unindent off deletes one space; on deletes the
            // whole indent level.
            s.setCursor(0, 4)
            s.backspace()
            assertEquals("   x\nval y = 2", s.text)
            s.undo()
            assertEquals("    x\nval y = 2", s.text)
            s.applyOptions(EditorOptions(backspaceUnindent = true))
            s.setCursor(0, 4)
            s.backspace()
            assertEquals("x\nval y = 2", s.text)

            // Restoring defaults restores the render state.
            s.applyOptions(EditorOptions())
            val restored = assertNotNull(s.renderModel())
            assertEquals(CurrentLineMode.BACKGROUND.ordinal, restored.currentLineRenderMode)
            assertTrue(restored.splitLineVisible)
        }
    }

    @Test
    fun applyOptionsForwardsScrollbarConfig() {
        val load = SweetEditorNative.load()
        // Content overflows both axes: bars only show for an axis
        // whose content exceeds the viewport.
        val text = (1..200).joinToString("\n") { "x".repeat(100) }
        val session = try {
            createNativeEditorSession(text, OptionsFakeMeasurer())
        } catch (e: IllegalStateException) {
            assertTrue(!load.available, "session threw but load reported available: ${load.detail}")
            return
        }
        assertNotNull(session)
        session.use { s ->
            s.setViewport(200, 200)
            // Fresh core = EditorOptions defaults: ALWAYS, 12px thick.
            val fresh = assertNotNull(s.renderModel())
            assertTrue(fresh.verticalScrollbar.visible)
            assertTrue(fresh.horizontalScrollbar.visible)
            assertEquals(1f, fresh.verticalScrollbar.alpha)
            assertEquals(12f, fresh.verticalScrollbar.trackWidth)
            assertEquals(12f, fresh.horizontalScrollbar.trackHeight)

            // Thickness and min-thumb forward to both axes; with this
            // much content the proportional thumb is below the floor,
            // so the vertical thumb is exactly minThumbPx.
            s.applyOptions(
                EditorOptions(
                    scrollbar = ScrollbarConfig(thicknessPx = 20f, minThumbPx = 48f),
                ),
            )
            val thick = assertNotNull(s.renderModel())
            assertEquals(20f, thick.verticalScrollbar.trackWidth)
            assertEquals(20f, thick.horizontalScrollbar.trackHeight)
            assertEquals(48f, thick.verticalScrollbar.thumbHeight)
            assertTrue(thick.horizontalScrollbar.thumbWidth >= 48f)

            // NEVER hides both axes; TRANSIENT without interaction is
            // faded out; restoring defaults brings the bars back.
            s.applyOptions(
                EditorOptions(scrollbar = ScrollbarConfig(mode = ScrollbarMode.NEVER)),
            )
            val never = assertNotNull(s.renderModel())
            assertFalse(never.verticalScrollbar.visible)
            assertFalse(never.horizontalScrollbar.visible)

            s.applyOptions(
                EditorOptions(scrollbar = ScrollbarConfig(mode = ScrollbarMode.TRANSIENT)),
            )
            val transient = assertNotNull(s.renderModel())
            assertFalse(transient.verticalScrollbar.visible)
            assertFalse(transient.horizontalScrollbar.visible)

            s.applyOptions(EditorOptions())
            val restored = assertNotNull(s.renderModel())
            assertTrue(restored.verticalScrollbar.visible)
            assertTrue(restored.horizontalScrollbar.visible)
            assertEquals(12f, restored.verticalScrollbar.trackWidth)
        }
    }
}

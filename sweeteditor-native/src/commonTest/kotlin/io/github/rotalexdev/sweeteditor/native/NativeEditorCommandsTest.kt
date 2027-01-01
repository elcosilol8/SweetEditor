package io.github.rotalexdev.sweeteditor.native

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class CommandsFakeMeasurer : NativeTextMeasurer {
    override fun measureTextWidth(text: String, fontStyle: Int): Float = text.length * 8f
    override fun measureInlayHintWidth(text: String): Float = text.length * 8f
    override fun measureIconWidth(iconId: Int): Float = 8f
    override fun fontMetrics(): FloatArray = floatArrayOf(-11f, 3f)
}

class NativeEditorCommandsTest {
    @Test
    fun codePointPairsPayloadRoundTrips() {
        val payload = encodeCodePointPairsPayload(
            intArrayOf('('.code, '['.code),
            intArrayOf(')'.code, ']'.code),
        )
        // LE u32 count, then opens, then closes.
        assertEquals(4 + 16, payload.size)
        assertEquals(2, payload[0].toInt())
        val (opens, closes) = assertNotNull(decodeCodePointPairsPayload(payload))
        assertContentEquals(intArrayOf('('.code, '['.code), opens)
        assertContentEquals(intArrayOf(')'.code, ']'.code), closes)
        // Null/empty means an empty pair list; truncated is malformed.
        assertEquals(0, assertNotNull(decodeCodePointPairsPayload(null)).first.size)
        assertEquals(0, assertNotNull(decodeCodePointPairsPayload(ByteArray(0))).first.size)
        assertNull(decodeCodePointPairsPayload(byteArrayOf(5, 0, 0, 0)))
        assertNull(decodeCodePointPairsPayload(byteArrayOf(1, 0)))
    }

    @Test
    fun dispatchCommandsAndQueriesReachNativeCore() {
        val load = SweetEditorNative.load()
        val session = try {
            createNativeEditorSession(
                "val x = 1\nval y = 2\nval z = 3",
                CommandsFakeMeasurer(),
            )
        } catch (e: IllegalStateException) {
            assertTrue(!load.available, "session threw but load reported available: ${load.detail}")
            return
        }
        assertNotNull(session)
        session.use { s ->
            s.setViewport(800, 600)
            assertNotNull(s.renderModel())

            // Queries.
            assertEquals(3, s.documentLineCount())
            assertEquals("val y = 2", s.documentLineText(1))
            assertFalse(s.canUndo())
            assertFalse(s.isReadOnly())
            assertTrue(s.autoIndentMode() in 0..1)
            assertTrue(s.isLineVisible(0))
            assertFalse(s.isInLinkedEditing())
            assertEquals("", s.linkTargetAt(0, 0) ?: "")
            s.setCursor(0, 3)
            assertEquals("val", s.wordAtCursor())
            assertContentEquals(intArrayOf(0, 0, 0, 3), s.wordRangeAtCursor())
            s.selectAll()
            assertEquals(s.text, s.selectedText())
            assertEquals(2, assertNotNull(s.visibleLineRange()).size)
            assertEquals(3, assertNotNull(s.cursorRect()).size)
            assertEquals(3, assertNotNull(s.positionRect(1, 4)).size)
            assertTrue(assertNotNull(s.layoutMetricsPayload()).isNotEmpty())
            assertTrue(assertNotNull(s.scrollMetricsPayload()).isNotEmpty())
            // Wrong-shape query kinds return 0/null, never crash.
            assertEquals(0, s.editorQueryInt(EditorQueryKind.SELECTED_TEXT))
            assertNull(s.editorQueryText(EditorQueryKind.CAN_UNDO))
            assertNull(s.editorQueryPayload(EditorQueryKind.CAN_UNDO))
            assertNull(s.editorQueryFloats(EditorQueryKind.CAN_UNDO))
            assertNull(s.editorQueryInts(EditorQueryKind.CAN_UNDO))

            // Navigation / float commands.
            assertNotNull(s.gotoPosition(1, 4))
            assertEquals(1, s.cursorLine)
            assertNotNull(s.scrollToLine(2, behavior = 1))
            assertNotNull(s.ensureCursorVisible())
            assertNotNull(s.setScroll(0f, 0f))
            assertNotNull(s.setScale(1f))
            assertNotNull(s.setLineSpacing(0f, 1f))
            assertNotNull(s.setContentStartPadding(4f))
            assertNotNull(s.onFontMetricsChanged())
            s.tickAnimations()
            s.updatePointerModifiers(0)
            s.moveCursorToLineStart()
            assertEquals(0, s.cursorColumn)
            s.moveCursorToLineEnd()
            assertEquals("val y = 2".length, s.cursorColumn)

            // Appended editor options.
            s.setEditorOption(EditorOptionKind.CURRENT_LINE_MODE, 1)
            s.setEditorOption(EditorOptionKind.SHOW_SPLIT_LINE, 0)
            s.setEditorOption(EditorOptionKind.BACKSPACE_UNINDENT, 1)
            s.setReadOnly(true)
            assertTrue(s.isReadOnly())
            s.setReadOnly(false)
            assertFalse(s.isReadOnly())

            // Line operations + text commands.
            s.setCursor(0, 0)
            assertNotNull(s.moveLineDown())
            assertTrue(s.text.startsWith("val y = 2"), "moveLineDown: ${s.text}")
            assertNotNull(s.moveLineUp())
            assertTrue(s.text.startsWith("val x = 1"), "moveLineUp: ${s.text}")
            assertNotNull(s.copyLineDown())
            assertEquals(4, s.documentLineCount())
            assertNotNull(s.deleteLine())
            assertEquals(3, s.documentLineCount())
            assertNotNull(s.insertLineBelow())
            assertEquals(4, s.documentLineCount())
            assertNotNull(s.deleteLine())
            assertNotNull(s.insertLineAbove())
            assertEquals(4, s.documentLineCount())
            assertNotNull(s.deleteLine())
            assertEquals(3, s.documentLineCount())
            assertNotNull(s.replaceText(0, 4, 0, 5, "w"))
            assertTrue(s.text.startsWith("val w = 1"), "replaceText: ${s.text}")
            assertTrue(s.canUndo())
            s.undo()
            assertTrue(s.canRedo())
            s.redo()
            assertNotNull(s.deleteTextRange(0, 4, 0, 5))
            assertTrue(s.text.startsWith("val  = 1"), "deleteTextRange: ${s.text}")
            s.undo()

            // Folding / clears / matched brackets: no regions set,
            // so these must be harmless action results, not crashes.
            s.foldAt(0)
            s.unfoldAt(0)
            s.foldAll()
            s.unfoldAll()
            s.clearHighlights()
            s.clearHighlightsLayer(0)
            s.clearLineSpans(0, 0)
            s.clearDocumentHighlights()
            s.clearGuides()
            assertNotNull(s.setMatchedBrackets(0, 0, 0, 3))
            s.clearMatchedBrackets()

            // Pair payloads, including the malformed no-op.
            assertNotNull(
                s.setBracketPairs(intArrayOf('('.code), intArrayOf(')'.code)),
            )
            assertNotNull(s.setAutoClosingPairs(IntArray(0), IntArray(0)))
            assertNull(
                s.editorPayloadCommand(
                    EditorPayloadCommandKind.SET_BRACKET_PAIRS,
                    byteArrayOf(5, 0, 0, 0),
                ),
            )

            // Snippet + linked editing lifecycle.
            s.setCursor(2, 9)
            s.insertSnippet(" // done")
            assertTrue(s.text.contains("// done"), "insertSnippet: ${s.text}")
            s.linkedEditingNext()
            s.linkedEditingPrev()
            s.cancelLinkedEditing()
            assertFalse(s.isInLinkedEditing())

            // Compute-diff against the original, then clear.
            assertNotNull(s.computeDiff("val x = 1\nval y = 2\nval z = 3"))
            s.clearDiff()

            // IME session lifecycle: ImeState is enum_i32 result,
            // then u64 session id (little-endian).
            val imeState = assertNotNull(s.imeBeginSession(mutationModel = 0))
            assertTrue(imeState.size >= 12, "ImeState payload: ${imeState.size} bytes")
            var sessionId = 0L
            for (i in 0 until 8) {
                sessionId = sessionId or
                    ((imeState[4 + i].toLong() and 0xFF) shl (8 * i))
            }
            assertNotNull(s.imeStatePayload(sessionId))
            s.imeContextPayload(sessionId, source = 0, startUtf16 = 0, lengthUtf16 = 5)
            assertNotNull(s.imeEndSession(sessionId))

            // Key event with null text (special key) must not crash.
            s.handleKeyEvent(keyCode = 0, text = null, modifiers = 0)
        }
        // After close: dispatch primitives are no-op / 0 / null.
        session.close()
        assertNull(session.editorCommand(EditorCommandKind.FOLD_ALL))
        assertNull(session.editorFloatCommand(EditorFloatCommandKind.SET_SCALE, 1f))
        assertNull(
            session.editorPayloadCommand(EditorPayloadCommandKind.SET_KEYMAP, ByteArray(0)),
        )
        assertNull(session.editorTextCommand(EditorTextCommandKind.INSERT_SNIPPET, "x"))
        assertEquals(0, session.editorQueryInt(EditorQueryKind.CAN_UNDO))
        assertNull(session.editorQueryText(EditorQueryKind.SELECTED_TEXT))
        assertNull(session.editorQueryPayload(EditorQueryKind.LAYOUT_METRICS))
        assertNull(session.editorQueryFloats(EditorQueryKind.CURSOR_RECT))
        assertNull(session.editorQueryInts(EditorQueryKind.VISIBLE_LINE_RANGE))
        assertFalse(session.canUndo())
        assertEquals(0, session.documentLineCount())
    }
}

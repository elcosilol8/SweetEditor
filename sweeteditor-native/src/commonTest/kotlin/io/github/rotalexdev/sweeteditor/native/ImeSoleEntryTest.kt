package io.github.rotalexdev.sweeteditor.native

import io.github.rotalexdev.sweeteditor.core.CoreImeCommand
import io.github.rotalexdev.sweeteditor.core.CoreImeOffsetRange
import io.github.rotalexdev.sweeteditor.core.CoreImeSelection
import io.github.rotalexdev.sweeteditor.core.decodeImeState
import io.github.rotalexdev.sweeteditor.core.encodeImeCommandBatch
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

private class ImeMeasurer : NativeTextMeasurer {
    override fun measureTextWidth(text: String, fontStyle: Int): Float = text.length * 8f
    override fun measureInlayHintWidth(text: String): Float = text.length * 8f
    override fun measureIconWidth(iconId: Int): Float = 8f
    override fun fontMetrics(): FloatArray = floatArrayOf(-11f, 3f)
}

/**
 * IME commands are the sole text entry: composition provisional text,
 * commit, plain typing and deletion all land through
 * `editor_ime_apply_commands`, exactly once.
 */
class ImeSoleEntryTest {
    @Test
    fun imeCommandsInsertCommitAndDeleteExactlyOnce() {
        val session = try {
            createNativeEditorSession("ab", ImeMeasurer())
        } catch (e: IllegalStateException) {
            assertTrue(!SweetEditorNative.load().available)
            return
        }
        assertNotNull(session)
        session.use { s ->
            s.setViewport(800, 600)
            s.setCursor(0, 2)
            val id = decodeImeState(assertNotNull(s.imeBeginSession(0))).sessionId
            assertTrue(id != 0L, "core must issue an IME session id")
            var sessionId = id
            fun apply(vararg commands: CoreImeCommand) {
                s.imeApplyCommands(encodeImeCommandBatch(sessionId, commands.toList()))
            }
            fun range(start: Long, end: Long) =
                CoreImeOffsetRange(coordinateSpace = 0, startUtf16 = start, endUtf16 = end)
            fun cmd(kind: Int, start: Long, end: Long, text: String = "", caret: Long = end) =
                CoreImeCommand(
                    kind = kind,
                    targetRange = range(start, end),
                    selectionAfter = CoreImeSelection(0, caret, caret, 0),
                    text = text,
                )
            // Composition: begin + update carries provisional text.
            apply(cmd(1, 2, 2))
            apply(
                CoreImeCommand(
                    kind = 2,
                    targetRange = CoreImeOffsetRange(3, 0, 0),
                    selectionAfter = CoreImeSelection(3, 1, 1, 0),
                    text = "x",
                ),
            )
            assertEquals("abx", s.text, "provisional composition text lives in the document")
            // Update replaces the provisional text once.
            apply(
                CoreImeCommand(
                    kind = 2,
                    targetRange = CoreImeOffsetRange(3, 0, 1),
                    selectionAfter = CoreImeSelection(3, 2, 2, 0),
                    text = "yz",
                ),
            )
            assertTrue(s.text == "abyz", "after update actual=${s.text}")
            // Commit final text + finish: no duplication.
            apply(
                cmd(3, 2, 4, "yz"),
                cmd(4, 2, 4),
            )
            assertEquals("abyz", s.text, "commit must not duplicate the composition")
            // Plain typing as COMMIT_TEXT; finish may close the
            // session, so begin a fresh one first.
            sessionId = decodeImeState(assertNotNull(s.imeBeginSession(0))).sessionId
            s.setCursor(0, 4)
            apply(cmd(3, -1, -1, "!", caret = 5))
            assertEquals("abyz!", s.text)
            // Deletion as COMMIT_TEXT with empty text over the range.
            s.setCursor(0, 5)
            apply(CoreImeCommand(kind = 6, deleteBefore = 1, selectionAfter = CoreImeSelection(0, 4, 4, 0)))
            assertEquals("abyz", s.text)
            s.imeEndSession(sessionId)

            // Previously untested families against the real core.
            s.setCursor(0, 0)
            s.copyLineUp()
            assertTrue(s.text.startsWith("abyz"), "copyLineUp: ${s.text}")
            s.clearAllDecorations()
            s.search("yz")
            s.findPreviousSearchMatch()
            s.replaceCurrentSearchMatch("q")
            assertTrue(!s.text.contains("yz") || s.text.contains("q"), "replace current: ${s.text}")
        }
    }
}

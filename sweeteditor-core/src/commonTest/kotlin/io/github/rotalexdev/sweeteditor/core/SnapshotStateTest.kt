package io.github.rotalexdev.sweeteditor.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Snapshot helpers only: editing/undo/folding belong to the compiled
 * core session, so these tests drive the state the way the view does —
 * by syncing from the session — and assert the pure queries.
 */
class SnapshotStateTest {
    @Test
    fun copyUsesSyncedSelection() {
        val clip = InMemoryClipboard()
        val s = SweetEditorState(EditorDocument("hello world"))
        s.syncFromNative("hello world", 0, 11, intArrayOf(0, 6, 0, 11))
        s.copy(clip)
        assertEquals("world", clip.read())
        s.syncFromNative("hello world", 0, 0, null)
        s.copy(clip)
        assertEquals("world", clip.read())
    }

    @Test
    fun wordRangeAndCompletionPrefix() {
        val s = SweetEditorState(EditorDocument("val println = 1"))
        assertEquals(Selection(0, 4, 0, 11), s.wordRangeAt(0, 6))
        assertNull(s.wordRangeAt(0, 3))
        assertNull(s.wordRangeAt(9, 0))
        s.syncFromNative("val pri", 0, 7, null)
        assertEquals(Selection(0, 4, 0, 7), s.completionPrefixRange())
    }

    @Test
    fun snapshotCarriesHostValues() {
        val s = SweetEditorState(EditorDocument("abc"))
        s.readOnly = true
        s.syncFromNative("abcd", 0, 4, intArrayOf(0, 0, 0, 4))
        val snap = s.snapshot()
        assertEquals("abcd", snap.document.text)
        assertEquals(Cursor(0, 4), snap.cursor)
        assertEquals(Selection(0, 0, 0, 4), snap.selection)
        assertEquals(true, snap.readOnly)
    }

    @Test
    fun extraCursorsAreDecorations() {
        val s = SweetEditorState(EditorDocument("ab\ncd"))
        s.addCursorAt(1, 1)
        assertEquals(listOf(Cursor(1, 1)), s.extraCursors)
        s.clearExtraCursors()
        assertEquals(emptyList(), s.extraCursors)
    }
}

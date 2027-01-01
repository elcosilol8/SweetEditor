package io.github.rotalexdev.sweeteditor.core
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class EditingTest {
    @Test fun insertDeleteUndoRedo() {
        val s = SweetEditorState(EditorDocument("val x = 1"))
        s.moveCursorTo(0, 9); s.insertText(" + 2")
        assertEquals("val x = 1 + 2", s.document.text)
        s.deleteBackward(); assertEquals("val x = 1 + ", s.document.text)
        s.undo(); assertEquals("val x = 1 + 2", s.document.text)
        s.undo(); assertEquals("val x = 1", s.document.text)
        s.redo(); assertEquals("val x = 1 + 2", s.document.text)
        assertTrue(s.canUndo)
    }
    @Test fun selectionReplaceCopyCutPaste() {
        val clip = InMemoryClipboard()
        val s = SweetEditorState(EditorDocument("hello world"))
        s.selection = Selection(0, 6, 0, 11); s.copy(clip)
        assertEquals("world", clip.read())
        s.insertText("Kotlin"); assertEquals("hello Kotlin", s.document.text)
        s.selectAll(); s.cut(clip); assertEquals("", s.document.text)
        assertEquals("hello Kotlin", clip.read())
        s.paste(clip); assertEquals("hello Kotlin", s.document.text)
    }
    @Test fun readOnlyBlocksEdits() {
        val s = SweetEditorState(EditorDocument("abc")); s.readOnly = true
        s.insertText("x"); s.deleteBackward(); s.undo()
        assertEquals("abc", s.document.text); assertFalse(s.canUndo)
    }
    @Test fun multilineInsertAndCursor() {
        val s = SweetEditorState(EditorDocument("ab\ncd"))
        s.moveCursorTo(1, 1); s.insertText("X\nY")
        assertEquals("ab\ncX\nYd", s.document.text)
        assertEquals(Cursor(2, 1), s.cursor)
    }
}

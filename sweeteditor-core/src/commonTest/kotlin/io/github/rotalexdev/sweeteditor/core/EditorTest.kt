package io.github.rotalexdev.sweeteditor.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class EditorTest {
    @Test
    fun foldProviderIsDecorationInput() {
        val doc = EditorDocument("fun a() {\n val x=1\n}")
        assertEquals(listOf(FoldRange(0, 2)), BraceFoldProvider.folds(doc))
    }

    @Test
    fun syntaxAndSelection() {
        val doc = EditorDocument("val s=\"hi\" // c")
        val spans = BasicSyntaxProvider.spans(doc)
        assertTrue(spans.any { it.kind == TokenKind.KEYWORD })
        assertTrue(spans.any { it.kind == TokenKind.STRING })
        assertEquals("val", Selection(0, 0, 0, 3).textIn(doc))
    }

    @Test
    fun multilineSelection() {
        val doc = EditorDocument("abc\ndef\nghi")
        assertEquals("bc\ndef\ngh", Selection(0, 1, 2, 2).textIn(doc))
        assertEquals("bc\ndef\ngh", Selection(2, 2, 0, 1).textIn(doc))
    }

    @Test
    fun syncFromNativeMirrorsSession() {
        val s = SweetEditorState(EditorDocument("val x", "kotlin"))
        s.syncFromNative("val xy = 2", 0, 6, intArrayOf(0, 4, 0, 6))
        assertEquals("val xy = 2", s.document.text)
        assertEquals("kotlin", s.document.languageId)
        assertEquals(1L, s.document.version)
        assertEquals(Cursor(0, 6), s.cursor)
        assertEquals("xy", s.selectedText())
        assertEquals(4 to 6, s.selectionOffsets())
        assertEquals(6, s.caretOffset())
        s.syncFromNative("val xy = 2", 0, 10, null)
        assertEquals(null, s.selection)
        assertEquals(1L, s.document.version)
    }
}

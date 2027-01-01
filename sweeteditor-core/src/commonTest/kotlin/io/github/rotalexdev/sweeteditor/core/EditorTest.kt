package io.github.rotalexdev.sweeteditor.core
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
class EditorTest {
    @Test fun foldingHidesLines() {
        val s=SweetEditorState(EditorDocument("fun a() {\n val x=1\n}"))
        assertEquals(3,s.render().lines.size); s.toggleFold(0); assertEquals(1,s.render().lines.size)
    }
    @Test fun syntaxAndSelection() {
        val doc=EditorDocument("val s=\"hi\" // c")
        val spans=BasicSyntaxProvider.spans(doc); assertTrue(spans.any{it.kind==TokenKind.KEYWORD}); assertTrue(spans.any{it.kind==TokenKind.STRING})
        assertEquals("val", Selection(0,0,0,3).textIn(doc))
    }
    @Test fun multilineSelection() {
        val doc=EditorDocument("abc\ndef\nghi"); assertEquals("bc\ndef\ngh", Selection(0,1,2,2).textIn(doc))
    }
}

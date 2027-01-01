package io.github.rotalexdev.sweeteditor.core
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ParityTest {
    @Test fun snippetExpansion() {
        val e = expandSnippet("fun \$1(\$2) { \$0 }")
        assertEquals("fun () {  }", e.text); assertEquals(3, e.tabstops.size)
        val d = expandSnippet("val \${1:name} = \$0")
        assertEquals("val name = ", d.text)
    }
    @Test fun searchReplaceBatchLineOps() {
        val s = SweetEditorState(EditorDocument("foo bar foo\nbaz"))
        assertEquals(2, s.search("foo").size)
        assertEquals(2, s.replaceAll("foo", "qux"))
        assertEquals("qux bar qux\nbaz", s.document.text)
        s.moveCursorTo(1, 1); s.duplicateLine()
        assertEquals("qux bar qux\nbaz\nbaz", s.document.text)
        s.moveCursorTo(2, 0); s.deleteLine(); assertEquals(2, s.document.lines.size)
    }
    @Test fun completionAndBracketAndFoldAll() {
        val s = SweetEditorState(EditorDocument("fun main() {\n pri\n}"))
        val provider = WordCompletionProvider(listOf("println", "print", "private"))
        s.moveCursorTo(1, 4)
        assertEquals(listOf("print", "println", "private"), s.completions(provider).map { it.label }.sorted())
        s.acceptCompletion(CompletionItem("println"))
        assertTrue(s.document.text.contains("println"))
        s.moveCursorTo(0, 11)
        assertTrue(s.bracketMatch() != null)
        s.foldAll(); assertEquals(1, s.render().lines.size)
        s.unfoldAll(); assertEquals(3, s.render().lines.size)
    }
    @Test fun decorationsSnapshot() {
        val s = SweetEditorState(EditorDocument("val x = 1"))
        s.decorations = EditorDecorations(
            diagnostics = listOf(Diagnostic(0, 4, 5, DiagnosticSeverity.WARNING, "unused")),
            ghostText = listOf(GhostText(0, 9, " // ai")),
        )
        assertEquals(1, s.snapshot().decorations.diagnostics.size)
    }
}

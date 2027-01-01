package io.github.rotalexdev.sweeteditor.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ParityTest {
    @Test
    fun snippetExpansion() {
        val e = expandSnippet("fun \$1(\$2) { \$0 }")
        assertEquals("fun () {  }", e.text)
        assertEquals(3, e.tabstops.size)
        val d = expandSnippet("val \${1:name} = \$0")
        assertEquals("val name = ", d.text)
    }

    @Test
    fun searchFindsSnapshotMatches() {
        val s = SweetEditorState(EditorDocument("foo bar foo\nbaz"))
        assertEquals(
            listOf(SearchMatch(0, 3), SearchMatch(8, 11)),
            s.search("foo"),
        )
        assertEquals(2, s.search("FOO", ignoreCase = true).size)
        assertEquals(emptyList(), s.search(""))
    }

    @Test
    fun completionBracketAndFoldInput() {
        val s = SweetEditorState(EditorDocument("fun main() {\n pri\n}"))
        val provider = WordCompletionProvider(listOf("println", "print", "private"))
        s.syncFromNative("fun main() {\n pri\n}", 1, 4, null)
        assertEquals(
            listOf("print", "println", "private"),
            s.completions(provider).map { it.label }.sorted(),
        )
        s.syncFromNative("fun main() {\n pri\n}", 0, 11, null)
        assertTrue(s.bracketMatch() != null)
        assertEquals(listOf(FoldRange(0, 2)), BraceFoldProvider.folds(s.document))
    }

    @Test
    fun decorationsSnapshot() {
        val s = SweetEditorState(EditorDocument("val x = 1"))
        s.decorations = EditorDecorations(
            diagnostics = listOf(Diagnostic(0, 4, 5, DiagnosticSeverity.WARNING, "unused")),
            ghostText = listOf(GhostText(0, 9, " // ai")),
        )
        assertEquals(1, s.snapshot().decorations.diagnostics.size)
    }
}

package io.github.rotalexdev.sweeteditor.syntax

import io.github.rotalexdev.sweeteditor.core.Cursor
import io.github.rotalexdev.sweeteditor.core.EditorDocument
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SyntaxGuidesTest {

    private val kotlin = SyntaxStructureProvider(SyntaxLanguage.KOTLIN)

    @Test
    fun indentGuidesPerLevelWithBlankBridge() {
        val doc = EditorDocument(
            """
            fun f() {
                if (x) {
                    y()

                    z()
                }
                w()
            }
            """.trimIndent(),
            "kotlin",
        )
        val guides = kotlin.indentGuides(doc, tabSize = 4)
        // Level 1 (column 4): lines 1..6; level 2 (column 8):
        // lines 2..4, blank line 3 bridges without ending the run.
        assertEquals(
            listOf(1 to 6, 2 to 4),
            guides.map { it.start.line to it.end.line },
        )
        assertEquals(listOf(4, 8), guides.map { it.start.column })
        assertTrue(guides.all { it.start.column == it.end.column })
    }

    @Test
    fun indentGuidesTabsAndSingleLineRuns() {
        val doc = EditorDocument("a\n\tb\n\tc\nd\n    e\nf", "kotlin")
        val guides = kotlin.indentGuides(doc, tabSize = 4)
        // Tab lines form one level-1 run; the lone 4-space line
        // gets no guide.
        assertEquals(1, guides.size)
        assertEquals(1, guides[0].start.line)
        assertEquals(2, guides[0].end.line)
        assertEquals(4, guides[0].start.column)
    }

    @Test
    fun indentGuidesWithoutKnownLanguage() {
        val provider = SyntaxStructureProvider()
        val doc = EditorDocument("a\n    b\n    c", null)
        assertEquals(1, provider.indentGuides(doc, tabSize = 4).size)
        // Bracket matching never guesses a language.
        assertNull(provider.bracketMatch(EditorDocument("(x)", null), Cursor(0, 0)))
    }

    @Test
    fun bracketMatchAtAndBeforeCaret() {
        val text = "fun f() {\n    g(x[1])\n}"
        // Caret on the opening brace.
        assertEquals(
            Cursor(0, 8) to Cursor(2, 0),
            kotlin.bracketMatch(text, SyntaxLanguage.KOTLIN, Cursor(0, 8))
                ?.let { it.open to it.close },
        )
        // Caret just after the closing paren of g(...).
        assertEquals(
            Cursor(1, 5) to Cursor(1, 10),
            kotlin.bracketMatch(text, SyntaxLanguage.KOTLIN, Cursor(1, 11))
                ?.let { it.open to it.close },
        )
        // Caret on plain code matches nothing.
        assertNull(kotlin.bracketMatch(text, SyntaxLanguage.KOTLIN, Cursor(1, 4)))
    }

    @Test
    fun bracketsInStringsAndCommentsNeverMatch() {
        val text = "val s = \"(\"\n// )\nval x = (1)"
        val pairs = kotlin.bracketPairs(EditorDocument(text, "kotlin"))
        assertEquals(1, pairs.size)
        assertEquals(Cursor(2, 8), pairs[0].open)
        assertEquals(Cursor(2, 10), pairs[0].close)
        assertNull(kotlin.bracketMatch(text, SyntaxLanguage.KOTLIN, Cursor(0, 9)))
    }

    @Test
    fun unmatchedOpenerRecoversAtCloser() {
        // The inner '(' is never closed; the '}' still matches '{'
        // and the outer pair survives.
        val text = "fun f() {\n    g(x\n}"
        val pairs = kotlin.bracketPairs(EditorDocument(text, "kotlin"))
        assertTrue(pairs.any { it.open == Cursor(0, 8) && it.close == Cursor(2, 0) })
    }

    @Test
    fun bracketGuidesForSwitchLabels() {
        val java = SyntaxStructureProvider(SyntaxLanguage.JAVA)
        val doc = EditorDocument(
            """
            switch (x) {
                case 1:
                    a();
                    break;
                case 2: {
                    b();
                    break;
                }
                default:
                    c();
            }
            """.trimIndent(),
            "java",
        )
        val guides = java.bracketGuides(doc)
        assertEquals(1, guides.size)
        assertEquals(0, guides[0].parent.line)
        assertEquals(10, guides[0].end.line)
        assertEquals(listOf(1, 4, 8), guides[0].children.map { it.line })
    }

    @Test
    fun markupHasNoBracketMatching() {
        val html = SyntaxStructureProvider(SyntaxLanguage.HTML)
        assertNull(
            html.bracketMatch("<div>(x)</div>", SyntaxLanguage.HTML, Cursor(0, 5)),
        )
        assertTrue(html.bracketPairs(EditorDocument("<div>(x)</div>", "html")).isEmpty())
    }
}

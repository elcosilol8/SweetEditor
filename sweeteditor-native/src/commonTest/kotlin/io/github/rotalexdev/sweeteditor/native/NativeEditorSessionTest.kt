package io.github.rotalexdev.sweeteditor.native

import io.github.rotalexdev.sweeteditor.core.CodeLens
import io.github.rotalexdev.sweeteditor.core.Diagnostic
import io.github.rotalexdev.sweeteditor.core.DiagnosticSeverity
import io.github.rotalexdev.sweeteditor.core.DiffIntraLineStyles
import io.github.rotalexdev.sweeteditor.core.EditorDecorations
import io.github.rotalexdev.sweeteditor.core.EditorDiff
import io.github.rotalexdev.sweeteditor.core.EditorLink
import io.github.rotalexdev.sweeteditor.core.EditorOptions
import io.github.rotalexdev.sweeteditor.core.FoldRange
import io.github.rotalexdev.sweeteditor.core.GhostText
import io.github.rotalexdev.sweeteditor.core.GutterIcon
import io.github.rotalexdev.sweeteditor.core.InlayHint
import io.github.rotalexdev.sweeteditor.core.WrapMode
import io.github.rotalexdev.sweeteditor.core.SyntaxSpan
import io.github.rotalexdev.sweeteditor.core.TokenKind
import io.github.rotalexdev.sweeteditor.core.encodeBatchLineSpans
import io.github.rotalexdev.sweeteditor.core.encodeEditorRenderColors
import io.github.rotalexdev.sweeteditor.core.encodeFoldRegions
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class FakeMeasurer : NativeTextMeasurer {
    override fun measureTextWidth(text: String, fontStyle: Int): Float = text.length * 8f
    override fun measureInlayHintWidth(text: String): Float = text.length * 8f
    override fun measureIconWidth(iconId: Int): Float = 8f
    override fun fontMetrics(): FloatArray = floatArrayOf(-11f, 3f)
}

class NativeEditorSessionTest {
    @Test
    fun sessionEditsAndRendersThroughNativeCore() {
        val load = SweetEditorNative.load()
        assertTrue(load.detail.isNotEmpty())
        val session = try {
            createNativeEditorSession("val x = 1\n// hi", FakeMeasurer())
        } catch (e: IllegalStateException) {
            // No Kotlin fallback: a missing native library must fail loud,
            // and only when the probe also reports it unavailable.
            assertTrue(!load.available, "session threw but load reported available: ${load.detail}")
            return
        }
        assertNotNull(session)
        session.use { s ->
            assertEquals("val x = 1\n// hi", s.text)
            s.setViewport(800, 600)
            s.registerTextStyle(1, 0xFF000000.toInt(), 0, 0)
            s.setBatchLineSpans(
                encodeBatchLineSpans(listOf(SyntaxSpan(0, 0, 3, TokenKind.KEYWORD))) { 1 },
            )
            s.setFoldRegions(encodeFoldRegions(listOf(FoldRange(0, 1)), emptySet()))
            assertNotNull(s.renderModel(), "render model must decode after viewport is set")

            s.setCursor(0, 0)
            assertEquals(0, s.cursorLine)
            assertEquals(0, s.cursorColumn)
            s.insertText("X")
            assertTrue(s.text.startsWith("Xval"), "insert must reach the core document: ${s.text}")
            s.backspace()
            assertEquals("val x = 1\n// hi", s.text)
            s.undo()
            assertTrue(s.text.startsWith("Xval"), "undo must restore the deleted text: ${s.text}")
            s.redo()
            assertEquals("val x = 1\n// hi", s.text)

            s.selectAll()
            val selection = assertNotNull(s.selection)
            assertEquals(4, selection.size)
            s.moveCursor(0, false)
            s.setReadOnly(true)
            s.setReadOnly(false)
            s.toggleFold(0)
            s.toggleFold(0)
            s.deleteForward()
        }
        // After close: no crash, empty getters, idempotent close.
        session.close()
        assertEquals("", session.text)
        assertNull(session.selection)
        assertNull(session.renderModel())
        session.insertText("ignored")
    }

    @Test
    fun decorationsOptionsAndSearchReachNativeCore() {
        val load = SweetEditorNative.load()
        val session = try {
            createNativeEditorSession(
                "val x = 1\nval y = 2",
                FakeMeasurer(),
                EditorOptions(tabSize = 2, wrapMode = WrapMode.WORD_BREAK),
            )
        } catch (e: IllegalStateException) {
            assertTrue(!load.available, "session threw but load reported available: ${load.detail}")
            return
        }
        assertNotNull(session)
        session.use { s ->
            s.setViewport(800, 600)
            s.applyOptions(EditorOptions(tabSize = 2, wrapMode = WrapMode.WORD_BREAK))
            s.applyDecorations(
                EditorDecorations(
                    diagnostics = listOf(
                        Diagnostic(0, 4, 5, DiagnosticSeverity.WARNING, "unused"),
                    ),
                    inlayHints = listOf(InlayHint(0, 5, ": Int")),
                    ghostText = listOf(GhostText(1, 9, " // done")),
                    codeLens = listOf(CodeLens(0, "2 references", "refs")),
                    links = listOf(EditorLink(0, 0, 3, "https://example.com")),
                    gutterIcons = listOf(GutterIcon(0, 7), GutterIcon(0, 8)),
                ),
            )
            val model = assertNotNull(s.renderModel())
            assertTrue(
                model.lines.flatMap { it.runs }.any { it.text.contains(": Int") },
                "inlay hint must render through the core: ${model.lines}",
            )
            assertEquals(2, model.maxGutterIcons)

            // Wholesale replace with empty clears families instead of
            // leaving stale decorations behind.
            s.applyDecorations(EditorDecorations.Empty)
            val cleared = assertNotNull(s.renderModel())
            assertTrue(
                cleared.lines.flatMap { it.runs }.none { it.text.contains(": Int") },
                "cleared inlay hint must not render",
            )

            s.search("val")
            val found = assertNotNull(s.searchState(), "search state must decode")
            assertEquals("val", found.pattern)
            assertEquals(2, found.matchCount)
            s.findNextSearchMatch()
            val next = assertNotNull(s.searchState())
            assertTrue(next.currentIndex in 0 until 2, "current index: ${next.currentIndex}")
            s.replaceAllSearchMatches("var")
            assertEquals("var x = 1\nvar y = 2", s.text)
            s.clearSearch()
            val clearedSearch = s.searchState()
            assertTrue(
                clearedSearch == null || clearedSearch.matchCount == 0,
                "clearSearch must drop matches: $clearedSearch",
            )
        }
    }

    @Test
    fun diffReachesNativeCoreAndClears() {
        val load = SweetEditorNative.load()
        val session = try {
            createNativeEditorSession("val x = 1\nval y = 20\nval z = 3", FakeMeasurer())
        } catch (e: IllegalStateException) {
            assertTrue(!load.available, "session threw but load reported available: ${load.detail}")
            return
        }
        assertNotNull(session)
        session.use { s ->
            s.setViewport(800, 600)
            s.registerTextStyle(90, 0xFF000000.toInt(), 0x66C62828, 0)
            s.registerTextStyle(91, 0xFF000000.toInt(), 0x662E7D32, 0)
            s.setRenderColors(encodeEditorRenderColors(0xFF000000.toInt(), 0, 0, 0, 0))
            val diff = EditorDiff.compute(
                originalText = "val x = 1\nval y = 2\nval z = 3",
                currentText = "val x = 1\nval y = 20\nval z = 3",
                intraLineStyles = DiffIntraLineStyles(removedStyleId = 90, addedStyleId = 91),
            )
            s.applyDecorations(EditorDecorations(diff = diff))
            val model = assertNotNull(s.renderModel())
            // Core VisualLineKind.REMOVED = 3: the removed original
            // line renders as a read-only row carrying its text.
            val removedRows = model.lines.filter { it.kind == 3 }
            assertEquals(1, removedRows.size, "removed rows: ${model.lines}")
            assertTrue(
                removedRows.single().runs.any { it.text.contains("val y = 2") },
                "removed row must carry the original text: ${removedRows.single().runs}",
            )
            assertEquals(0x33C62828, removedRows.single().lineBackgroundColor)
            val addedRow = model.lines.single { it.kind == 0 && it.logicalLine == 1 }
            assertEquals(0x332E7D32, addedRow.lineBackgroundColor)

            s.clearDiff()
            val cleared = assertNotNull(s.renderModel())
            assertTrue(cleared.lines.none { it.kind == 3 }, "clearDiff must drop removed rows")

            s.setDiff(diff)
            val restored = assertNotNull(s.renderModel())
            assertEquals(1, restored.lines.count { it.kind == 3 })

            // Wholesale empty decorations clear the diff too.
            s.applyDecorations(EditorDecorations.Empty)
            val emptied = assertNotNull(s.renderModel())
            assertTrue(emptied.lines.none { it.kind == 3 }, "empty decorations must clear diff")
        }
    }
}

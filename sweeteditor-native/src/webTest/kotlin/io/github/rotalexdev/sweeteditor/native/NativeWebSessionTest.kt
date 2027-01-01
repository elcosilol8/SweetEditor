package io.github.rotalexdev.sweeteditor.native

import io.github.rotalexdev.sweeteditor.core.FoldRange
import io.github.rotalexdev.sweeteditor.core.SyntaxSpan
import io.github.rotalexdev.sweeteditor.core.TokenKind
import io.github.rotalexdev.sweeteditor.core.encodeBatchLineSpans
import io.github.rotalexdev.sweeteditor.core.encodeFoldRegions
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class WebFakeMeasurer : NativeTextMeasurer {
    override fun measureTextWidth(text: String, fontStyle: Int): Float = text.length * 8f
    override fun measureInlayHintWidth(text: String): Float = text.length * 8f
    override fun measureIconWidth(iconId: Int): Float = 16f
    override fun fontMetrics(): FloatArray = floatArrayOf(-12f, 3f)
}

/**
 * JS/Wasm session round-trip against the real compiled core module
 * (Emscripten `sweeteditor_c_abi.js`/`.wasm` from resources). Shared by
 * the jsTest/wasmJsTest Promise wrappers; runs on Node in CI. Browser
 * (Karma) execution is not wired yet, so this does not claim browser
 * coverage.
 *
 * No fallback is acceptable here: if preload fails, the test fails.
 */
internal suspend fun nativeWebSessionRoundTrip() {
    assertTrue(
        preloadSweetEditorCore(),
        "compiled core module must preload from resources; " +
            "load detail: ${SweetEditorNative.load().detail}",
    )
    assertTrue(SweetEditorNative.load().available)

    val session = assertNotNull(
        createNativeEditorSession("fun a() {\n val x = 1\n}", WebFakeMeasurer()),
    )
    session.use { s ->
        assertEquals("fun a() {\n val x = 1\n}", s.text)
        s.setViewport(800, 600)

        s.setCursor(1, 5)
        assertEquals(1, s.cursorLine)
        assertEquals(5, s.cursorColumn)
        s.insertText("ZZ")
        assertEquals("fun a() {\n val ZZx = 1\n}", s.text)
        assertEquals(7, s.cursorColumn)

        val model = assertNotNull(s.renderModel(), "render model must decode")
        assertTrue(model.lines.isNotEmpty(), "render model lines must not be empty")
        assertEquals(3, model.lines.size)

        s.registerTextStyle(1, 0xFFFF0000.toInt(), 0, 1)
        s.setBatchLineSpans(
            encodeBatchLineSpans(listOf(SyntaxSpan(0, 0, 3, TokenKind.KEYWORD))) { 1 },
        )
        s.setFoldRegions(encodeFoldRegions(listOf(FoldRange(0, 2)), emptySet()))
        assertEquals(3, assertNotNull(s.renderModel()).lines.size)
        s.toggleFold(0)
        assertEquals(1, assertNotNull(s.renderModel()).lines.size)
        s.toggleFold(0)
        assertEquals(3, assertNotNull(s.renderModel()).lines.size)

        s.selectAll()
        val selection = assertNotNull(s.selection)
        assertEquals(listOf(0, 0, 2, 1), selection.toList())
        s.moveCursor(0, false)
        s.setSelection(0, 0, 0, 3)
        s.deleteForward()
        assertTrue(s.text.startsWith(" a()"), "deleteForward must edit core text: ${s.text}")
        s.undo()
        assertTrue(s.text.startsWith("fun a()"), "undo must restore text: ${s.text}")
        s.redo()
        assertTrue(s.text.startsWith(" a()"), "redo must reapply edit: ${s.text}")
        s.undo()

        s.setReadOnly(true)
        s.setReadOnly(false)
        s.backspace()
    }
    // After close: no crash, empty getters, idempotent close.
    session.close()
    assertEquals("", session.text)
    assertNull(session.selection)
    assertNull(session.renderModel())
    session.insertText("ignored")
}

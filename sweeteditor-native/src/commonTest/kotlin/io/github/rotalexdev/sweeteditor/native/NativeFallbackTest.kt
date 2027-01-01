package io.github.rotalexdev.sweeteditor.native
import io.github.rotalexdev.sweeteditor.core.EditorDocument
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
class NativeFallbackTest {
    @Test fun loadNeverCrashesAndFallbackRenders() {
        val result = SweetEditorNative.load() // available only where a native lib is actually linked
        assertTrue(result.detail.isNotEmpty())
        val model = SweetEditorNative.engineOrFallback()
            .render(EditorDocument("fun a() {\n val x=1\n}"), foldedStarts = setOf(0))
        assertEquals(1, model.lines.size)
        assertEquals(3, model.totalLines)
    }
}

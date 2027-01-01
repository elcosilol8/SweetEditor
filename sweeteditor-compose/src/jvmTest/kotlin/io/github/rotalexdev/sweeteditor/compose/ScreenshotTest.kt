package io.github.rotalexdev.sweeteditor.compose

import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.use
import io.github.rotalexdev.sweeteditor.core.EditorDocument
import io.github.rotalexdev.sweeteditor.core.SweetEditorState
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

class ScreenshotTest {
    @Test fun editorRendersToPng() {
        val state = SweetEditorState(EditorDocument("fun main() {\n    println(\"hi\")\n}", "kotlin"))
        val scene = ImageComposeScene(800, 400) {
            SweetEditorView(state = state, editable = true)
        }
        scene.use {
            val image = it.render()
            val data = image.encodeToData(EncodedImageFormat.PNG)
            assertTrue(data != null && data.size > 1_000, "screenshot PNG too small")
            File("build/screenshot-editor.png").apply { parentFile.mkdirs() }
                .writeBytes(data.bytes)
        }
    }
}

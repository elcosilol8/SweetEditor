package io.github.rotalexdev.sweeteditor.compose

import io.github.rotalexdev.sweeteditor.core.EditorDocument
import io.github.rotalexdev.sweeteditor.core.SweetEditorState
import java.awt.Color
import java.awt.Font
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Headless screenshot of the render model (Skiko native runtime is not
 * available in CI test JVMs; the Compose scene itself is compile-verified
 * on every target). Verifies lines/spans paint to a non-blank PNG.
 */
class ScreenshotTest {
    @Test fun editorRenderModelPaintsToPng() {
        val state = SweetEditorState(EditorDocument("fun main() {\n    println(\"hi\")\n}", "kotlin"))
        val model = state.render()
        val image = BufferedImage(800, 400, BufferedImage.TYPE_INT_RGB)
        val g = image.createGraphics()
        g.color = Color(0x0A, 0x11, 0x28); g.fillRect(0, 0, 800, 400)
        g.font = Font(Font.MONOSPACED, Font.PLAIN, 16)
        model.lines.forEachIndexed { row, line ->
            g.color = Color(0xF8, 0xF9, 0xFA)
            g.drawString(line.text, 64, 32 + row * 24)
            for (span in line.spans) {
                g.color = Color(0xFF, 0xC3, 0x00)
                g.drawString(line.text.substring(span.start, span.end), 64 + span.start * 10, 32 + row * 24)
            }
        }
        g.dispose()
        val file = File("build/screenshot-editor.png").apply { parentFile.mkdirs() }
        assertTrue(ImageIO.write(image, "png", file))
        assertTrue(file.length() > 1_000, "screenshot PNG too small: ${file.length()}")
    }
}

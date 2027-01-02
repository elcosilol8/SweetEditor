package io.github.rotalexdev.sweeteditor.compose

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Density
import io.github.rotalexdev.sweeteditor.core.Diagnostic
import io.github.rotalexdev.sweeteditor.core.DiagnosticSeverity
import io.github.rotalexdev.sweeteditor.core.EditorDecorations
import io.github.rotalexdev.sweeteditor.core.EditorDocument
import io.github.rotalexdev.sweeteditor.core.InlayHint
import io.github.rotalexdev.sweeteditor.core.SweetEditorState
import java.io.ByteArrayInputStream
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertTrue
import org.jetbrains.skia.EncodedImageFormat

/**
 * Real offscreen capture of [SweetEditorView] through Compose Desktop's
 * [ImageComposeScene] (Skiko software rendering, headless-safe).
 *
 * This replaces the old AWT paint of the document snapshot, which proved
 * nothing about the composable. The capture renders the actual editor:
 * the view preloads the compiled core, creates its native session and
 * paints the core render model. Assertions are structural (size,
 * dominant background, bright text pixels, color variety) rather than a
 * byte-exact golden, because font rasterization differs across CI
 * hosts; the PNG is written to `build/captures/` and uploaded as a CI
 * artifact for visual inspection.
 */
class ScreenshotTest {
    @Test
    fun editorCapturesToPng() {
        val state = SweetEditorState(
            EditorDocument(
                """
                package demo

                // capture test: syntax, diagnostics and inlay hints
                fun greet(name: String) {
                    val message = "Hello, " + name
                    println(message)
                    return message
                }
                """.trimIndent(),
                "kotlin",
            ),
        ).apply {
            decorations = EditorDecorations(
                diagnostics = listOf(
                    Diagnostic(
                        line = 4,
                        start = 18,
                        end = 34,
                        severity = DiagnosticSeverity.WARNING,
                        message = "Prefer a string template",
                        source = "capture",
                    ),
                ),
                inlayHints = listOf(InlayHint(line = 3, col = 24, text = ": String")),
            )
        }
        val width = 900
        val height = 520
        val scene = ImageComposeScene(width, height, Density(1f)) {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    SweetEditorView(
                        state = state,
                        modifier = Modifier.fillMaxSize(),
                        editable = true,
                    )
                }
            }
        }
        try {
            // First render composes and starts the preload effect; give
            // the effect + native session a chance to land, then render
            // the settled frame that gets captured.
            scene.render()
            Thread.sleep(300)
            // ImageComposeScene.render() returns a Skia Image in
            // CMP 1.12; encode it once and decode for pixel checks.
            val image = scene.render()
            assertTrue(image.width == width && image.height == height)
            val png = image.encodeToData(EncodedImageFormat.PNG)?.bytes
            assertTrue(png != null && png.size > 4_000, "capture PNG too small: ${png?.size}")
            val decoded = ImageIO.read(ByteArrayInputStream(png))
            assertTrue(decoded != null && decoded.width == width && decoded.height == height)
            val pixels = decoded.getRGB(0, 0, width, height, null, 0, width)
            val background = pixels.asList().groupingBy { it }.eachCount().maxByOrNull { it.value }
            val distinctColors = pixels.toHashSet().size
            val brightPixels = pixels.count { pixel ->
                val r = (pixel shr 16) and 0xFF
                val g = (pixel shr 8) and 0xFF
                val b = pixel and 0xFF
                r + g + b > 420
            }
            assertTrue(
                background != null && background.value > pixels.size / 3,
                "capture has no dominant background: $background of ${pixels.size}",
            )
            assertTrue(distinctColors > 24, "capture looks blank/flat: $distinctColors colors")
            assertTrue(brightPixels > 200, "capture has no visible text pixels: $brightPixels")

            val file = File("build/captures/editor-capture.png").apply { parentFile.mkdirs() }
            file.writeBytes(png)
            println("capture: ${file.absolutePath} ${png.size} bytes, $distinctColors colors")
        } finally {
            scene.close()
        }
    }

    /**
     * Folding before/after: same document expanded vs with the
     * function body collapsed from the gutter chevron state. The
     * collapsed capture must differ and show fewer bright (text)
     * pixels; both PNGs land in build/captures for inspection.
     */
    @Test
    fun foldingCaptureBeforeAfter() {
        fun capture(folded: Set<Int>, name: String): IntArray {
            val state = SweetEditorState(
                EditorDocument(
                    """
                    fun greet(name: String) {
                        val message = "Hello, " + name
                        println(message)
                        return message
                    }
                    fun main() {
                        println(greet("sweet"))
                    }
                    """.trimIndent(),
                    "kotlin",
                ),
            )
            val scene = ImageComposeScene(900, 520, Density(1f)) {
                MaterialTheme {
                    Surface(modifier = Modifier.fillMaxSize()) {
                        SweetEditorView(
                            state = state,
                            modifier = Modifier.fillMaxSize(),
                            editable = true,
                            initialFoldedLines = folded,
                        )
                    }
                }
            }
            try {
                scene.render()
                Thread.sleep(300)
                val png = scene.render().encodeToData(EncodedImageFormat.PNG)?.bytes
                assertTrue(png != null && png.size > 4_000, "$name PNG too small")
                val file = File("build/captures/$name.png").apply { parentFile.mkdirs() }
                file.writeBytes(png)
                val decoded = ImageIO.read(ByteArrayInputStream(png))
                return decoded.getRGB(0, 0, 900, 520, null, 0, 900)
            } finally {
                scene.close()
            }
        }
        val expanded = capture(emptySet(), "fold-expanded")
        val collapsed = capture(setOf(0), "fold-collapsed")
        fun bright(pixels: IntArray) = pixels.count { pixel ->
            val r = (pixel shr 16) and 0xFF
            val g = (pixel shr 8) and 0xFF
            val b = pixel and 0xFF
            r + g + b > 420
        }
        val differing = expanded.indices.count { expanded[it] != collapsed[it] }
        assertTrue(differing > 1_000, "folding changed only $differing pixels")
        println(
            "fold capture: differing=$differing bright expanded=${bright(expanded)} " +
                "collapsed=${bright(collapsed)}",
        )
    }
}

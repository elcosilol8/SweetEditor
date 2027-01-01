package io.github.rotalexdev.sweeteditor.compose
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp
import io.github.rotalexdev.sweeteditor.core.SweetEditorState
import io.github.rotalexdev.sweeteditor.core.TokenKind

public data class SweetEditorTheme(
    val background: Color = Color(0xFF0A1128), val foreground: Color = Color(0xFFF8F9FA),
    val keyword: Color = Color(0xFFFFC300), val string: Color = Color(0xFF06D6A0),
    val number: Color = Color(0xFF4CC9F0), val comment: Color = Color(0xFF9AA5B1),
    val type: Color = Color(0xFF4CC9F0), val gutter: Color = Color(0xFF9AA5B1),
) { public fun color(kind: TokenKind): Color = when(kind){ TokenKind.KEYWORD->keyword; TokenKind.STRING->string; TokenKind.NUMBER->number; TokenKind.COMMENT->comment; TokenKind.TYPE->type; TokenKind.PLAIN->foreground } }

/** Read-only Canvas renderer consuming the immutable RenderModel. Tap gutter toggles fold. */
@Composable
public fun SweetEditorView(state: SweetEditorState, modifier: Modifier = Modifier, theme: SweetEditorTheme = SweetEditorTheme(), fontSizeSp: Float = 14f) {
    val measurer = rememberTextMeasurer()
    val model = remember(state.document, state.foldedStarts) { state.render() }
    val style = TextStyle(color = theme.foreground, fontSize = fontSizeSp.sp, fontFamily = FontFamily.Monospace)
    val lineHeight = fontSizeSp * 1.45f
    Canvas(modifier.fillMaxSize().pointerInput(model) {
        detectTapGestures { offset ->
            val row = (offset.y / (lineHeight * density)).toInt()
            val line = model.lines.getOrNull(row)
            if (line != null && line.foldable && offset.x < 56f * density) state.toggleFold(line.index)
        }
    }) {
        drawRect(theme.background)
        model.lines.forEachIndexed { row, line ->
            val y = row * lineHeight * density
            if (y > size.height) return@forEachIndexed
            val num = measurer.measure((line.index + 1).toString(), style.copy(color = theme.gutter))
            drawText(num, topLeft = Offset(4f, y))
            if (line.foldable) drawText(measurer.measure(if (line.folded) ">" else "v", style.copy(color = theme.gutter)), topLeft = Offset(40f * density, y))
            val layout = measurer.measure(line.text.ifEmpty { " " }, style)
            drawText(layout, topLeft = Offset(64f * density, y))
            for (span in line.spans) {
                val sub = line.text.substring(span.start.coerceIn(0,line.text.length), span.end.coerceIn(0,line.text.length))
                if (sub.isEmpty()) continue
                val before = measurer.measure(line.text.substring(0, span.start), style).size.width
                drawText(measurer.measure(sub, style.copy(color = theme.color(span.kind))), topLeft = Offset(64f * density + before, y))
            }
        }
    }
}

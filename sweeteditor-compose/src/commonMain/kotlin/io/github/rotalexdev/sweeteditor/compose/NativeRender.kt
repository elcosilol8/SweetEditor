package io.github.rotalexdev.sweeteditor.compose

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import io.github.rotalexdev.sweeteditor.core.CoreRenderModel
import io.github.rotalexdev.sweeteditor.core.CoreScrollbar
import io.github.rotalexdev.sweeteditor.native.NativeTextMeasurer

/**
 * Compose text measurement exposed to the native core.
 * Why: the core owns layout, so it must measure with the exact font the
 * Canvas draws with; any other metrics would misplace every run.
 */
// Keep-name note: the native core resolves these measurer callbacks
// by name (GetMethodID); consumer-rules.pro in this module ships the
// keep rule in the AAR so minified consumers do not rename it. (No
// @Keep here: androidx.annotation is not available on JS/Wasm.)
internal class ComposeNativeMeasurer(
    private val measurer: TextMeasurer,
    private val baseStyle: TextStyle,
    private val gutterGlyphs: () -> Map<Int, String> = { emptyMap() },
) : NativeTextMeasurer {
    override fun measureTextWidth(text: String, fontStyle: Int): Float {
        if (text.isEmpty()) return 0f
        val style = baseStyle.copy(
            fontWeight = if (fontStyle and 1 != 0) FontWeight.Bold else FontWeight.Normal,
            fontStyle = if (fontStyle and 2 != 0) FontStyle.Italic else FontStyle.Normal,
        )
        return measurer.measure(text, style).size.width.toFloat()
    }

    override fun measureInlayHintWidth(text: String): Float = measureTextWidth(text, 2)

    override fun measureIconWidth(iconId: Int): Float =
        measurer.measure(gutterGlyphFor(iconId, gutterGlyphs()) ?: "M", baseStyle)
            .size.width.toFloat()

    override fun fontMetrics(): FloatArray {
        val layout = measurer.measure("Mg", baseStyle)
        val baseline = layout.firstBaseline
        return floatArrayOf(-baseline, layout.size.height - baseline)
    }
}

private fun argb(value: Int, fallback: Color): Color =
    if (value == 0) fallback else Color(value)

/**
 * Host glyph text for gutter [iconId], or null when unmapped (the
 * marker-dot paint). Blank mappings count as unmapped: painting
 * nothing would hide a decoration that still occupies gutter width.
 */
internal fun gutterGlyphFor(iconId: Int, gutterGlyphs: Map<Int, String>): String? =
    gutterGlyphs[iconId]?.takeIf { it.isNotBlank() }

/**
 * Paints the native core's render model verbatim.
 * Why: geometry, colors and visibility were resolved by the MIT core;
 * re-deriving them in Kotlin is exactly the fake engine this replaces.
 */
internal fun DrawScope.drawCoreRenderModel(
    model: CoreRenderModel,
    measurer: TextMeasurer,
    baseStyle: TextStyle,
    theme: SweetEditorTheme,
    cursorVisible: Boolean = true,
    gutterGlyphs: Map<Int, String> = emptyMap(),
    emphasizedFoldLine: Int? = null,
    showLineNumbers: Boolean = true,
    relativeLineNumbers: Boolean = false,
    cursorLine: Int = -1,
) {
    drawRect(theme.background)
    for (effect in model.rangeEffects) {
        val bg = effect.backgroundColor
        if (bg != 0) {
            drawRect(
                Color(bg),
                topLeft = Offset(effect.x, effect.y),
                size = Size(effect.width, effect.height),
            )
        }
        if (effect.underlineColor != 0) {
            drawLine(
                Color(effect.underlineColor),
                Offset(effect.x, effect.y + effect.height - 1f),
                Offset(effect.x + effect.width, effect.y + effect.height - 1f),
                strokeWidth = 2f,
            )
        }
    }
    if (model.splitLineVisible) {
        drawLine(
            theme.gutter.copy(alpha = 0.35f),
            Offset(model.splitX, 0f),
            Offset(model.splitX, size.height),
            strokeWidth = 1f,
        )
    }
    for (line in model.lines) {
        if (line.lineBackgroundColor != 0) {
            val top = line.lineNumberY - model.cursor.height.coerceAtLeast(1f)
            drawRect(Color(line.lineBackgroundColor), Offset(0f, top), Size(size.width, model.cursor.height))
        }
        val numberLabel = if (showLineNumbers) {
            lineNumberLabel(line.lineNumber, cursorLine, relativeLineNumbers)
        } else {
            null
        }
        if (numberLabel != null) {
            val layout = measurer.measure(
                numberLabel,
                baseStyle.copy(color = theme.gutter),
            )
            drawText(
                layout,
                topLeft = Offset(line.lineNumberX, line.lineNumberY - layout.firstBaseline),
            )
        }
        for (run in line.runs) {
            if (run.text.isEmpty()) continue
            if (run.backgroundColor != 0) {
                drawRect(
                    Color(run.backgroundColor),
                    topLeft = Offset(run.x, run.y - model.cursor.height.coerceAtLeast(1f)),
                    size = Size(run.width, model.cursor.height),
                )
            }
            val style = baseStyle.copy(
                color = argb(run.color, theme.foreground),
                fontWeight = if (run.fontStyle and 1 != 0) FontWeight.Bold else FontWeight.Normal,
                fontStyle = if (run.fontStyle and 2 != 0) FontStyle.Italic else FontStyle.Normal,
            )
            val layout = measurer.measure(run.text, style)
            drawText(layout, topLeft = Offset(run.x + run.margin + run.padding, run.y - layout.firstBaseline))
        }
    }
    for (guide in model.guideSegments) {
        drawLine(
            theme.gutter.copy(alpha = 0.25f),
            Offset(guide.startX, guide.startY),
            Offset(guide.endX, guide.endY),
            strokeWidth = 1f,
        )
    }
    // Gutter decoration icons: the core resolved their rectangles.
    // A host-mapped glyph paints centered in the rectangle; unmapped
    // ids keep the filled marker dot (clickable through
    // onGutterIconClick either way). Drawing nothing would make the
    // decoration invisible while still occupying gutter width.
    for (icon in model.gutterIcons) {
        val glyph = gutterGlyphFor(icon.iconId, gutterGlyphs)
        if (glyph != null) {
            val layout = measurer.measure(glyph, baseStyle.copy(color = theme.number))
            drawText(
                layout,
                topLeft = Offset(
                    icon.x + (icon.width - layout.size.width) / 2f,
                    icon.y + (icon.height - layout.size.height) / 2f,
                ),
            )
        } else {
            val radius = minOf(icon.width, icon.height) * 0.32f
            if (radius > 0f) {
                drawCircle(
                    color = theme.number,
                    radius = radius,
                    center = Offset(icon.x + icon.width / 2f, icon.y + icon.height / 2f),
                )
            }
        }
    }
    for (marker in model.foldMarkers) {
        // Chevron beside the brace line, always visible; the one
        // under the mouse or on the caret line is emphasized with a
        // filled pill and the cursor color, like Android Studio.
        val emphasized = marker.logicalLine == emphasizedFoldLine
        if (emphasized) {
            drawRoundRect(
                color = theme.gutter.copy(alpha = 0.25f),
                topLeft = Offset(marker.x - 3f, marker.y - 1f),
                size = Size(marker.width + 6f, marker.height + 2f),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(4f, 4f),
            )
        }
        val glyph = if (marker.foldState == 2) ">" else "v"
        val layout = measurer.measure(
            glyph,
            baseStyle.copy(
                color = if (emphasized) theme.cursor else theme.gutter,
                fontWeight = if (emphasized) FontWeight.Bold else FontWeight.Normal,
            ),
        )
        drawText(layout, topLeft = Offset(marker.x, marker.y))
    }
    if (model.cursor.visible && cursorVisible) {
        drawLine(
            theme.cursor,
            Offset(model.cursor.x, model.cursor.y),
            Offset(model.cursor.x, model.cursor.y + model.cursor.height),
            strokeWidth = 2f,
        )
    }
    drawScrollbar(model.verticalScrollbar, theme.gutter)
    drawScrollbar(model.horizontalScrollbar, theme.gutter)
}

/** Track/thumb alphas for one bar; null paint means draw nothing. */
internal data class ScrollbarPaint(val trackAlpha: Float, val thumbAlpha: Float)

/**
 * Paint decision for one scrollbar axis: faint track, stronger thumb,
 * both scaled by the model's alpha (the TRANSIENT fade), thumb
 * strongest while dragged. A hidden or fully faded bar paints nothing;
 * geometry stays the core's, this only resolves opacity.
 */
internal fun scrollbarPaint(bar: CoreScrollbar): ScrollbarPaint? {
    if (!bar.visible || !(bar.alpha > 0f)) return null
    val alpha = bar.alpha.coerceIn(0f, 1f)
    return ScrollbarPaint(
        trackAlpha = alpha * 0.18f,
        thumbAlpha = alpha * if (bar.thumbActive) 0.9f else 0.6f,
    )
}

/** Paints one scrollbar axis exactly where the core resolved it. */
internal fun DrawScope.drawScrollbar(bar: CoreScrollbar, color: Color) {
    val paint = scrollbarPaint(bar) ?: return
    drawRect(
        color.copy(alpha = paint.trackAlpha),
        topLeft = Offset(bar.trackX, bar.trackY),
        size = Size(bar.trackWidth, bar.trackHeight),
    )
    drawRect(
        color.copy(alpha = paint.thumbAlpha),
        topLeft = Offset(bar.thumbX, bar.thumbY),
        size = Size(bar.thumbWidth, bar.thumbHeight),
    )
}

/**
 * Gutter label for [lineNumber] (1-based, 0 = no number row):
 * absolute normally, distance from the caret line when [relative]
 * (caret line itself stays absolute, Vim-style). Pure so the rule
 * is testable without a canvas.
 */
internal fun lineNumberLabel(lineNumber: Int, cursorLine: Int, relative: Boolean): String? {
    if (lineNumber <= 0) return null
    if (!relative || cursorLine < 0) return lineNumber.toString()
    val distance = kotlin.math.abs(lineNumber - 1 - cursorLine)
    return if (distance == 0) lineNumber.toString() else distance.toString()
}

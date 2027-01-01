package io.github.rotalexdev.sweeteditor.compose
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp
import io.github.rotalexdev.sweeteditor.core.EditorClipboard
import io.github.rotalexdev.sweeteditor.core.SweetEditorState
import io.github.rotalexdev.sweeteditor.core.CompletionItem
import io.github.rotalexdev.sweeteditor.core.CompletionProvider
import io.github.rotalexdev.sweeteditor.core.DiagnosticSeverity
import io.github.rotalexdev.sweeteditor.core.DiffKind
import io.github.rotalexdev.sweeteditor.core.EditorLink
import io.github.rotalexdev.sweeteditor.core.TokenKind

public data class SweetEditorTheme(
    val background: Color = Color(0xFF0A1128), val foreground: Color = Color(0xFFF8F9FA),
    val keyword: Color = Color(0xFFFFC300), val string: Color = Color(0xFF06D6A0),
    val number: Color = Color(0xFF4CC9F0), val comment: Color = Color(0xFF9AA5B1),
    val type: Color = Color(0xFF4CC9F0), val gutter: Color = Color(0xFF9AA5B1),
    val selection: Color = Color(0x664CC9F0), val cursor: Color = Color(0xFFFFC300),
) { public fun color(kind: TokenKind): Color = when(kind){ TokenKind.KEYWORD->keyword; TokenKind.STRING->string; TokenKind.NUMBER->number; TokenKind.COMMENT->comment; TokenKind.TYPE->type; TokenKind.PLAIN->foreground } }

/**
 * Canvas renderer + editable basics: tap places caret, drag selects,
 * gutter tap toggles fold, hardware keys edit (chars, Enter, Backspace,
 * Delete, arrows, Ctrl/Cmd+A/C/X/V/Z/Y) through the platform clipboard.
 * Soft-keyboard IME on every target via a transparent Compose text field
 * behind the Canvas (focus requested on tap); read-only when [editable]
 * is false. The Canvas remains the only visible renderer.
 */
@Composable
public fun SweetEditorView(
    state: SweetEditorState,
    modifier: Modifier = Modifier,
    theme: SweetEditorTheme = SweetEditorTheme(),
    fontSizeSp: Float = 14f,
    editable: Boolean = false,
    completionProvider: CompletionProvider? = null,
    onLinkClick: ((EditorLink) -> Unit)? = null,
    completionPopup: @Composable (List<CompletionItem>, (CompletionItem) -> Unit) -> Unit =
        { items, onPick -> DefaultCompletionPopup(items, theme, onPick) },
) {
    val measurer = rememberTextMeasurer()
    var tick by remember { mutableIntStateOf(0) }
    val model = remember(state.document, state.foldedStarts, tick) { state.render() }
    val style = TextStyle(color = theme.foreground, fontSize = fontSizeSp.sp, fontFamily = FontFamily.Monospace)
    val lineHeight = fontSizeSp * 1.45f
    val clipboardManager = LocalClipboardManager.current
    val clipboard = remember(clipboardManager) {
        object : EditorClipboard {
            override fun read(): String? = clipboardManager.getText()?.text
            override fun write(text: String) { clipboardManager.setText(AnnotatedString(text)) }
        }
    }
    val focusRequester = remember { FocusRequester() }
    fun bump() { tick++ }

    Box(modifier.fillMaxSize()) {
    if (editable) {
        val sel = state.selectionOffsets()
        BasicTextField(
            value = TextFieldValue(
                text = state.document.text,
                selection = if (sel != null) TextRange(sel.first, sel.second) else TextRange(state.caretOffset()),
            ),
            onValueChange = { v ->
                state.applyExternalText(v.text, v.selection.start, v.selection.end); bump()
            },
            modifier = Modifier.fillMaxSize().focusRequester(focusRequester),
            textStyle = TextStyle(color = Color.Transparent, fontSize = fontSizeSp.sp, fontFamily = FontFamily.Monospace),
            cursorBrush = SolidColor(Color.Transparent),
        )
    }
    Canvas(
        Modifier.fillMaxSize()
            .focusable()
            .onPreviewKeyEvent { event ->
                if (!editable || event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val mod = event.isCtrlPressed || event.isMetaPressed
                val handled = when {
                    mod && event.key == Key.A -> { state.selectAll(); true }
                    mod && event.key == Key.C -> { state.copy(clipboard); true }
                    mod && event.key == Key.X -> { state.cut(clipboard); true }
                    mod && event.key == Key.V -> { state.paste(clipboard); true }
                    mod && event.key == Key.Z && event.isShiftPressed -> { state.redo(); true }
                    mod && event.key == Key.Z -> { state.undo(); true }
                    mod && event.key == Key.Y -> { state.redo(); true }
                    event.key == Key.Backspace -> { state.deleteBackward(); true }
                    event.key == Key.Delete -> { state.deleteForward(); true }
                    event.key == Key.Enter || event.key == Key.NumPadEnter -> { state.insertText("\n"); true }
                    event.key == Key.Tab -> { state.insertText("    "); true }
                    event.key == Key.DirectionLeft -> { state.moveCursorTo(state.cursor.line, state.cursor.col - 1, event.isShiftPressed); true }
                    event.key == Key.DirectionRight -> { state.moveCursorTo(state.cursor.line, state.cursor.col + 1, event.isShiftPressed); true }
                    event.key == Key.DirectionUp -> { state.moveCursorTo(state.cursor.line - 1, state.cursor.col, event.isShiftPressed); true }
                    event.key == Key.DirectionDown -> { state.moveCursorTo(state.cursor.line + 1, state.cursor.col, event.isShiftPressed); true }
                    event.key == Key.MoveHome -> { state.moveCursorTo(state.cursor.line, 0, event.isShiftPressed); true }
                    event.key == Key.MoveEnd -> { state.moveCursorTo(state.cursor.line, Int.MAX_VALUE / 2, event.isShiftPressed); true }
                    else -> {
                        val cp = event.utf16CodePoint
                        if (!mod && cp >= 32 && cp != 127) { state.insertText(cp.toChar().toString()); true } else false
                    }
                }
                if (handled) bump()
                handled
            }
            .pointerInput(model, editable) {
                val charWidth = measurer.measure("M", style).size.width.toFloat().coerceAtLeast(1f)
                fun posAt(offset: Offset): Pair<Int, Int>? {
                    val row = (offset.y / (lineHeight * density)).toInt()
                    val line = model.lines.getOrNull(row) ?: return null
                    val col = ((offset.x - 64f * density) / charWidth).toInt().coerceIn(0, line.text.length)
                    return line.index to col
                }
                detectTapGestures(
                    onDoubleTap = { offset -> posAt(offset)?.let { (l, c) -> state.selectWordAt(l, c) }; bump() },
                    onLongPress = { offset -> posAt(offset)?.let { (l, c) -> state.selectWordAt(l, c) }; bump() },
                ) { offset ->
                    focusRequester.requestFocus()
                    val row = (offset.y / (lineHeight * density)).toInt()
                    val line = model.lines.getOrNull(row)
                    if (line != null && line.foldable && offset.x < 56f * density) state.toggleFold(line.index)
                    else posAt(offset)?.let { (l, c) ->
                        state.moveCursorTo(l, c)
                        state.decorations.links.firstOrNull { it.line == l && c in it.start..it.end }
                            ?.let { link -> onLinkClick?.invoke(link) }
                    }
                    bump()
                }
            }
            .pointerInput(model, editable) {
                val charWidth = measurer.measure("M", style).size.width.toFloat().coerceAtLeast(1f)
                fun posAt(offset: Offset): Pair<Int, Int>? {
                    val row = (offset.y / (lineHeight * density)).toInt()
                    val line = model.lines.getOrNull(row) ?: return null
                    val col = ((offset.x - 64f * density) / charWidth).toInt().coerceIn(0, line.text.length)
                    return line.index to col
                }
                detectDragGestures(
                    onDragStart = { offset -> focusRequester.requestFocus(); posAt(offset)?.let { (l, c) -> state.moveCursorTo(l, c) }; bump() },
                    onDrag = { change, _ -> posAt(change.position)?.let { (l, c) -> state.moveCursorTo(l, c, extendSelection = true) }; bump() },
                )
            }
    ) {
        drawRect(theme.background)
        val charWidth = measurer.measure("M", style).size.width.toFloat().coerceAtLeast(1f)
        model.lines.forEachIndexed { row, line ->
            val y = row * lineHeight * density
            if (y > size.height) return@forEachIndexed
            val sel = state.selection
            if (sel != null && line.index in minOf(sel.startLine, sel.endLine)..maxOf(sel.startLine, sel.endLine)) {
                val from = if (line.index == minOf(sel.startLine, sel.endLine)) (if (sel.startLine <= sel.endLine) sel.startCol else sel.endCol) else 0
                val to = if (line.index == maxOf(sel.startLine, sel.endLine)) (if (sel.startLine <= sel.endLine) sel.endCol else sel.startCol) else line.text.length
                drawRect(theme.selection, topLeft = Offset(64f * density + from * charWidth, y), size = Size((to - from).coerceAtLeast(0) * charWidth, lineHeight * density))
            }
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
            // decorations: diff bg, diagnostics, inlay, ghost, gutter
            state.decorations.diff.firstOrNull { it.line == line.index }?.let { d ->
                val col = when (d.kind) { DiffKind.ADDED -> Color(0x3306D6A0); DiffKind.REMOVED -> Color(0x33EF476F); DiffKind.CONTEXT -> Color.Transparent }
                drawRect(col, topLeft = Offset(0f, y), size = Size(size.width, lineHeight * density))
            }
            for (diag in state.decorations.diagnostics.filter { it.line == line.index }) {
                val col = when (diag.severity) { DiagnosticSeverity.ERROR -> Color(0xFFEF476F); DiagnosticSeverity.WARNING -> Color(0xFFFFC300); else -> Color(0xFF4CC9F0) }
                val x1 = 64f * density + diag.start * charWidth; val x2 = 64f * density + diag.end.coerceAtLeast(diag.start + 1) * charWidth
                drawLine(col, Offset(x1, y + lineHeight * density - 2f), Offset(x2, y + lineHeight * density - 2f), strokeWidth = 2f)
                drawCircle(col, radius = 4f, center = Offset(56f * density, y + lineHeight * density / 2))
            }
            for (hint in state.decorations.inlayHints.filter { it.line == line.index }) {
                drawText(measurer.measure(hint.text, style.copy(color = theme.gutter)),
                    topLeft = Offset(64f * density + hint.col * charWidth, y))
            }
            for (ghost in state.decorations.ghostText.filter { it.line == line.index }) {
                drawText(measurer.measure(ghost.text, style.copy(color = theme.gutter.copy(alpha = 0.6f))),
                    topLeft = Offset(64f * density + ghost.col * charWidth, y))
            }
            if (state.options.indentGuides) {
                val indent = line.text.takeWhile { it == ' ' }.length
                for (g in 0 until indent / state.options.tabSize.coerceAtLeast(1)) {
                    val x = 64f * density + g * state.options.tabSize * charWidth
                    drawLine(theme.gutter.copy(alpha = 0.25f), Offset(x, y), Offset(x, y + lineHeight * density), strokeWidth = 1f)
                }
            }
            if (editable && state.cursor.line == line.index) {
                val x = 64f * density + state.cursor.col * charWidth
                drawLine(theme.cursor, Offset(x, y), Offset(x, y + lineHeight * density), strokeWidth = 2f)
            }
        }
    }
    }
    if (state.options.scrollbarVisible && model.totalLines > 0) {
        Canvas(Modifier.fillMaxSize()) {
            val thumbH = (size.height * model.lines.size / model.totalLines).coerceIn(24f, size.height)
            drawRect(theme.gutter.copy(alpha = 0.5f),
                topLeft = Offset(size.width - 6f, 0f), size = Size(4f, thumbH))
        }
    }
    if (editable && completionProvider != null) {
        val items = remember(state.document, state.cursor, tick) { state.completions(completionProvider) }
        if (items.isNotEmpty()) {
            Box(Modifier.offset(x = 64.dp, y = (state.cursor.line * lineHeight + lineHeight).dp)) {
                completionPopup(items) { item -> state.acceptCompletion(item); bump() }
            }
        }
    }
}

/** Default completion popup (slot-overridable in [SweetEditorView]). */
@Composable
public fun DefaultCompletionPopup(items: List<CompletionItem>, theme: SweetEditorTheme, onPick: (CompletionItem) -> Unit) {
    Column(Modifier.background(theme.background).padding(4.dp)) {
        items.take(8).forEach { item ->
            BasicText(
                text = item.label + (item.detail?.let { "  $it" } ?: ""),
                style = TextStyle(color = theme.foreground, fontSize = 13.sp, fontFamily = FontFamily.Monospace),
                modifier = Modifier.clickable { onPick(item) }.padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
    }
}

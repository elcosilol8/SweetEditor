package io.github.rotalexdev.sweeteditor.compose

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.toArgb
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
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.rotalexdev.sweeteditor.core.BasicSyntaxProvider
import io.github.rotalexdev.sweeteditor.core.BraceFoldProvider
import io.github.rotalexdev.sweeteditor.core.CompletionItem
import io.github.rotalexdev.sweeteditor.core.CompletionProvider
import io.github.rotalexdev.sweeteditor.core.CoreRenderModel
import io.github.rotalexdev.sweeteditor.core.EditorClipboard
import io.github.rotalexdev.sweeteditor.core.EditorLink
import io.github.rotalexdev.sweeteditor.core.SweetEditorState
import io.github.rotalexdev.sweeteditor.core.TokenKind
import io.github.rotalexdev.sweeteditor.core.encodeBatchLineSpans
import io.github.rotalexdev.sweeteditor.core.encodeFoldRegions
import io.github.rotalexdev.sweeteditor.core.expandSnippet
import io.github.rotalexdev.sweeteditor.native.NativeEditorSession
import io.github.rotalexdev.sweeteditor.native.createNativeEditorSession
import io.github.rotalexdev.sweeteditor.native.preloadSweetEditorCore
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException

public data class SweetEditorTheme(
    val background: Color = Color(0xFF0A1128), val foreground: Color = Color(0xFFF8F9FA),
    val keyword: Color = Color(0xFFFFC300), val string: Color = Color(0xFF06D6A0),
    val number: Color = Color(0xFF4CC9F0), val comment: Color = Color(0xFF9AA5B1),
    val type: Color = Color(0xFF4CC9F0), val gutter: Color = Color(0xFF9AA5B1),
    val selection: Color = Color(0x664CC9F0), val cursor: Color = Color(0xFFFFC300),
) {
    public fun color(kind: TokenKind): Color = when (kind) {
        TokenKind.KEYWORD -> keyword
        TokenKind.STRING -> string
        TokenKind.NUMBER -> number
        TokenKind.COMMENT -> comment
        TokenKind.TYPE -> type
        TokenKind.PLAIN -> foreground
    }
}

/**
 * Editor view backed only by the compiled core session: the core owns
 * the document, cursor/selection, undo, folding and layout on every
 * target, and the Canvas paints its render model verbatim. There is no
 * Kotlin rendering/editing fallback: while the core preloads (JS/Wasm
 * load the Emscripten C ABI module) a placeholder text shows, and a
 * load/session failure shows an error state instead of a degraded
 * editor.
 *
 * Interaction: tap places caret, drag selects, double-tap/long-press
 * selects the word, gutter fold marker toggles the fold, hardware keys
 * edit (chars, Enter, Backspace, Delete, arrows, Home/End,
 * Ctrl/Cmd+A/C/X/V/Z/Y) through the platform clipboard, and the
 * soft-keyboard IME runs through a transparent Compose text field
 * behind the Canvas (focus requested on tap). Read-only when
 * [editable] is false or [SweetEditorState.readOnly] is true.
 * [state] is only the snapshot/decorations mirror of the session.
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
    var viewport by remember { mutableStateOf(IntSize.Zero) }
    var foldedStarts by remember(state) { mutableStateOf<Set<Int>>(emptySet()) }
    var dragAnchor by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    val effectiveEditable = editable && !state.readOnly

    // Preload gate: the compiled core must be ready before any session
    // exists. Failure is an error state, never a Kotlin-rendered editor.
    var coreReady by remember { mutableStateOf(false) }
    var coreError by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        try {
            preloadSweetEditorCore()
            coreReady = true
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            coreError = t.message ?: t::class.simpleName ?: "unknown error"
        }
    }
    val sessionState: Pair<NativeEditorSession?, String?>? = remember(state, coreReady) {
        if (!coreReady) {
            null
        } else {
            try {
                val created = createNativeEditorSession(
                    state.document.text,
                    ComposeNativeMeasurer(measurer, style),
                )
                if (created == null) {
                    null to "compiled core session unavailable on this target"
                } else {
                    created to null
                }
            } catch (t: Throwable) {
                null to (t.message ?: t::class.simpleName ?: "unknown error")
            }
        }
    }
    val session = sessionState?.first
    DisposableEffect(session) { onDispose { session?.close() } }
    fun syncNative(active: NativeEditorSession) {
        state.syncFromNative(active.text, active.cursorLine, active.cursorColumn, active.selection)
        bump()
    }
    val coreModel = remember(session, tick, viewport, effectiveEditable, theme, state.document, foldedStarts) {
        session?.let { s ->
            if (viewport.width > 0 && viewport.height > 0) s.setViewport(viewport.width, viewport.height)
            s.setReadOnly(!effectiveEditable)
            for (kind in TokenKind.entries) {
                s.registerTextStyle(kind.ordinal + 1, theme.color(kind).toArgb(), 0, 0)
            }
            // Decoration inputs only: spans/fold ranges go to the core,
            // which decides layout, visibility and final geometry.
            s.setBatchLineSpans(encodeBatchLineSpans(BasicSyntaxProvider.spans(state.document)) { it.ordinal + 1 })
            s.setFoldRegions(encodeFoldRegions(BraceFoldProvider.folds(state.document), foldedStarts))
            s.renderModel()
        }
    }
    val currentCoreModel by rememberUpdatedState(coreModel)
    val loadError = coreError ?: sessionState?.second

    Box(
        modifier.fillMaxSize().background(theme.background)
            .onSizeChanged { viewport = it },
    ) {
        when {
            loadError != null -> BasicText(
                text = "SweetEditor core failed to load: $loadError",
                style = style.copy(color = theme.keyword),
                modifier = Modifier.padding(16.dp),
            )
            !coreReady || session == null -> BasicText(
                text = "Loading SweetEditor core…",
                style = style.copy(color = theme.gutter),
                modifier = Modifier.padding(16.dp),
            )
            else -> {
                if (effectiveEditable) {
                    val sel = state.selectionOffsets()
                    BasicTextField(
                        value = TextFieldValue(
                            text = state.document.text,
                            selection = if (sel != null) {
                                TextRange(sel.first, sel.second)
                            } else {
                                TextRange(state.caretOffset())
                            },
                        ),
                        onValueChange = { v ->
                            val old = state.document.text
                            fun lineCol(off: Int): Pair<Int, Int> {
                                val upto = old.substring(0, off.coerceIn(0, old.length))
                                return upto.count { it == '\n' } to
                                    (off - (upto.lastIndexOf('\n') + 1))
                            }
                            if (v.text != old) {
                                var pre = 0
                                while (pre < minOf(old.length, v.text.length) &&
                                    old[pre] == v.text[pre]
                                ) pre++
                                var suf = 0
                                while (suf < minOf(old.length - pre, v.text.length - pre) &&
                                    old[old.length - 1 - suf] == v.text[v.text.length - 1 - suf]
                                ) suf++
                                val (sl, sc) = lineCol(pre)
                                val (el, ec) = lineCol(old.length - suf)
                                session.setSelection(sl, sc, el, ec)
                                session.insertText(v.text.substring(pre, v.text.length - suf))
                            } else if (v.selection.start != v.selection.end ||
                                v.selection.start != state.caretOffset()
                            ) {
                                val (sl, sc) = lineCol(v.selection.start)
                                val (el, ec) = lineCol(v.selection.end)
                                session.setSelection(sl, sc, el, ec)
                            }
                            syncNative(session)
                        },
                        modifier = Modifier.fillMaxSize().focusRequester(focusRequester),
                        textStyle = TextStyle(
                            color = Color.Transparent,
                            fontSize = fontSizeSp.sp,
                            fontFamily = FontFamily.Monospace,
                        ),
                        cursorBrush = SolidColor(Color.Transparent),
                    )
                }
                Canvas(
                    Modifier.fillMaxSize()
                        .focusable()
                        .onPreviewKeyEvent { event ->
                            if (!effectiveEditable || event.type != KeyEventType.KeyDown) {
                                return@onPreviewKeyEvent false
                            }
                            val mod = event.isCtrlPressed || event.isMetaPressed
                            fun homeEnd(end: Boolean) {
                                val line = state.cursor.line
                                val col = if (end) {
                                    state.document.lines.getOrElse(line) { "" }.length
                                } else {
                                    0
                                }
                                if (event.isShiftPressed) {
                                    val anchor = state.selection
                                    session.setSelection(
                                        anchor?.startLine ?: state.cursor.line,
                                        anchor?.startCol ?: state.cursor.col,
                                        line,
                                        col,
                                    )
                                } else {
                                    session.setCursor(line, col)
                                }
                                syncNative(session)
                            }
                            val handled = when {
                                mod && event.key == Key.A -> { session.selectAll(); syncNative(session); true }
                                mod && event.key == Key.C -> { state.copy(clipboard); true }
                                mod && event.key == Key.X -> {
                                    state.copy(clipboard); session.backspace(); syncNative(session); true
                                }
                                mod && event.key == Key.V -> {
                                    clipboard.read()?.let { session.insertText(it); syncNative(session) }; true
                                }
                                mod && event.key == Key.Z && event.isShiftPressed -> {
                                    session.redo(); syncNative(session); true
                                }
                                mod && event.key == Key.Z -> { session.undo(); syncNative(session); true }
                                mod && event.key == Key.Y -> { session.redo(); syncNative(session); true }
                                event.key == Key.Backspace -> { session.backspace(); syncNative(session); true }
                                event.key == Key.Delete -> { session.deleteForward(); syncNative(session); true }
                                event.key == Key.Enter || event.key == Key.NumPadEnter -> {
                                    session.insertText("\n"); syncNative(session); true
                                }
                                event.key == Key.Tab -> { session.insertText("    "); syncNative(session); true }
                                event.key == Key.DirectionLeft -> {
                                    session.moveCursor(0, event.isShiftPressed); syncNative(session); true
                                }
                                event.key == Key.DirectionRight -> {
                                    session.moveCursor(1, event.isShiftPressed); syncNative(session); true
                                }
                                event.key == Key.DirectionUp -> {
                                    session.moveCursor(2, event.isShiftPressed); syncNative(session); true
                                }
                                event.key == Key.DirectionDown -> {
                                    session.moveCursor(3, event.isShiftPressed); syncNative(session); true
                                }
                                event.key == Key.MoveHome -> { homeEnd(end = false); true }
                                event.key == Key.MoveEnd -> { homeEnd(end = true); true }
                                else -> {
                                    val cp = event.utf16CodePoint
                                    if (!mod && cp >= 32 && cp != 127) {
                                        session.insertText(cp.toChar().toString())
                                        syncNative(session)
                                        true
                                    } else {
                                        false
                                    }
                                }
                            }
                            if (handled) bump()
                            handled
                        }
                        .pointerInput(session, effectiveEditable) {
                            fun selectWordAt(offset: Offset) {
                                currentCoreModel?.positionAt(offset)?.let { (l, c) ->
                                    state.wordRangeAt(l, c)?.let { range ->
                                        session.setSelection(
                                            range.startLine, range.startCol,
                                            range.endLine, range.endCol,
                                        )
                                        syncNative(session)
                                    }
                                }
                                bump()
                            }
                            detectTapGestures(
                                onDoubleTap = { offset -> selectWordAt(offset) },
                                onLongPress = { offset -> selectWordAt(offset) },
                            ) { offset ->
                                focusRequester.requestFocus()
                                val marker = currentCoreModel?.foldMarkers?.firstOrNull { m ->
                                    offset.x in (m.x - 12f)..(m.x + m.width + 12f) &&
                                        offset.y in (m.y - 12f)..(m.y + m.height + 12f)
                                }
                                if (marker != null) {
                                    foldedStarts = if (marker.logicalLine in foldedStarts) {
                                        foldedStarts - marker.logicalLine
                                    } else {
                                        foldedStarts + marker.logicalLine
                                    }
                                    session.toggleFold(marker.logicalLine)
                                    syncNative(session)
                                } else {
                                    currentCoreModel?.positionAt(offset)?.let { (l, c) ->
                                        session.setCursor(l, c)
                                        syncNative(session)
                                        state.decorations.links
                                            .firstOrNull { it.line == l && c in it.start..it.end }
                                            ?.let { link -> onLinkClick?.invoke(link) }
                                    }
                                }
                                bump()
                            }
                        }
                        .pointerInput(session, effectiveEditable) {
                            detectDragGestures(
                                onDragStart = { offset ->
                                    focusRequester.requestFocus()
                                    currentCoreModel?.positionAt(offset)?.let { (l, c) ->
                                        dragAnchor = l to c
                                        session.setCursor(l, c)
                                        syncNative(session)
                                    }
                                    bump()
                                },
                                onDrag = { change, _ ->
                                    currentCoreModel?.positionAt(change.position)?.let { (l, c) ->
                                        val anchor = dragAnchor
                                            ?: (state.cursor.line to state.cursor.col)
                                        session.setSelection(anchor.first, anchor.second, l, c)
                                        syncNative(session)
                                    }
                                    bump()
                                },
                                onDragEnd = { dragAnchor = null },
                                onDragCancel = { dragAnchor = null },
                            )
                        },
                ) {
                    if (coreModel != null) {
                        drawCoreRenderModel(coreModel, measurer, style, theme)
                    } else {
                        drawRect(theme.background)
                    }
                }
                if (effectiveEditable && completionProvider != null) {
                    val items = remember(state.document, state.cursor, tick) {
                        state.completions(completionProvider)
                    }
                    if (items.isNotEmpty()) {
                        val density = LocalDensity.current.density
                        val popupX = coreModel?.let { (it.cursor.x / density).dp } ?: 64.dp
                        val popupY = coreModel?.let {
                            ((it.cursor.y + it.cursor.height) / density).dp
                        } ?: (state.cursor.line * lineHeight + lineHeight).dp
                        Box(Modifier.offset(x = popupX, y = popupY)) {
                            completionPopup(items) { item ->
                                val range = state.completionPrefixRange()
                                session.setSelection(
                                    range.startLine, range.startCol,
                                    range.endLine, range.endCol,
                                )
                                if (item.snippet) {
                                    val expanded = expandSnippet(item.insertText)
                                    session.insertText(expanded.text)
                                    syncNative(session)
                                    expanded.tabstops.firstOrNull()?.let { tabstop ->
                                        val before = expanded.text.substring(
                                            0,
                                            tabstop.coerceIn(0, expanded.text.length),
                                        )
                                        val line = range.startLine + before.count { it == '\n' }
                                        val col = if ('\n' in before) {
                                            before.length - (before.lastIndexOf('\n') + 1)
                                        } else {
                                            range.startCol + before.length
                                        }
                                        session.setCursor(line, col)
                                        syncNative(session)
                                    }
                                } else {
                                    session.insertText(item.insertText)
                                    syncNative(session)
                                }
                                bump()
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Pointer position to logical (line, column) from the core render model
 * alone: nearest visual line by its line-number anchor, then column by
 * walking that line's document runs (TEXT/WHITESPACE/TAB/LINK) in x
 * order. Inlay/phantom/fold-placeholder/code-lens runs carry no
 * document columns and are skipped; wrapped segments add the document
 * length of earlier segments of the same logical line.
 */
private fun CoreRenderModel.positionAt(offset: Offset): Pair<Int, Int>? {
    if (lines.isEmpty()) return null
    val (index, line) = lines.withIndex().minByOrNull { (_, candidate) ->
        val anchor = if (candidate.lineNumberY != 0f) {
            candidate.lineNumberY
        } else {
            candidate.runs.firstOrNull()?.y ?: 0f
        }
        abs(anchor - offset.y)
    } ?: return null
    fun isDocumentRun(type: Int): Boolean = type == 0 || type == 1 || type == 2 || type == 8
    var col = 0
    for (earlier in lines.subList(0, index)) {
        if (earlier.logicalLine == line.logicalLine) {
            col += earlier.runs.filter { isDocumentRun(it.type) }.sumOf { it.text.length }
        }
    }
    for (run in line.runs.sortedBy { it.x }) {
        if (!isDocumentRun(run.type)) continue
        val start = run.x + run.margin + run.padding
        val end = start + run.width
        if (offset.x < start) return line.logicalLine to col
        if (offset.x <= end) {
            val fraction = if (run.width > 0f) {
                ((offset.x - start) / run.width).coerceIn(0f, 1f)
            } else {
                0f
            }
            return line.logicalLine to col + (fraction * run.text.length).roundToInt()
        }
        col += run.text.length
    }
    return line.logicalLine to col
}

/** Default completion popup (slot-overridable in [SweetEditorView]). */
@Composable
public fun DefaultCompletionPopup(
    items: List<CompletionItem>,
    theme: SweetEditorTheme,
    onPick: (CompletionItem) -> Unit,
) {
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

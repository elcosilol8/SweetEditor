package io.github.rotalexdev.sweeteditor.compose

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isAltPressed
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isMetaPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.rotalexdev.sweeteditor.core.BasicSyntaxProvider
import io.github.rotalexdev.sweeteditor.core.BraceFoldProvider
import io.github.rotalexdev.sweeteditor.core.CodeLens
import io.github.rotalexdev.sweeteditor.core.CompletionItem
import io.github.rotalexdev.sweeteditor.core.CompletionProvider
import io.github.rotalexdev.sweeteditor.core.CoreRenderModel
import io.github.rotalexdev.sweeteditor.core.CoreSearchState
import io.github.rotalexdev.sweeteditor.core.CoreTextEdit
import io.github.rotalexdev.sweeteditor.core.CoreTextPosition
import io.github.rotalexdev.sweeteditor.core.CoreTextRange
import io.github.rotalexdev.sweeteditor.core.Diagnostic
import io.github.rotalexdev.sweeteditor.core.DocumentHighlightProvider
import io.github.rotalexdev.sweeteditor.core.EditorBuiltinCommand
import io.github.rotalexdev.sweeteditor.core.EditorKeymap
import io.github.rotalexdev.sweeteditor.core.KeyChord
import io.github.rotalexdev.sweeteditor.core.EditorClipboard
import io.github.rotalexdev.sweeteditor.core.EditorLink
import io.github.rotalexdev.sweeteditor.core.FoldProvider
import io.github.rotalexdev.sweeteditor.core.DocumentSymbol
import io.github.rotalexdev.sweeteditor.core.GutterIcon
import io.github.rotalexdev.sweeteditor.core.OutlineProvider
import io.github.rotalexdev.sweeteditor.core.SpanLayer
import io.github.rotalexdev.sweeteditor.core.StructureProvider
import io.github.rotalexdev.sweeteditor.core.SweetEditorState
import io.github.rotalexdev.sweeteditor.core.SyntaxProvider
import io.github.rotalexdev.sweeteditor.core.CoreImeCommand
import io.github.rotalexdev.sweeteditor.core.CoreImeOffsetRange
import io.github.rotalexdev.sweeteditor.core.CoreImeSelection
import io.github.rotalexdev.sweeteditor.core.CorePoint
import io.github.rotalexdev.sweeteditor.core.TokenKind
import io.github.rotalexdev.sweeteditor.core.decodeEditorActionResult
import io.github.rotalexdev.sweeteditor.core.decodeImeState
import io.github.rotalexdev.sweeteditor.core.encodeBatchLineSpans
import io.github.rotalexdev.sweeteditor.core.encodeBracketGuides
import io.github.rotalexdev.sweeteditor.core.encodeEditorRenderColors
import io.github.rotalexdev.sweeteditor.core.encodeFoldRegions
import io.github.rotalexdev.sweeteditor.core.encodeGestureEvent
import io.github.rotalexdev.sweeteditor.core.encodeTextEdits
import io.github.rotalexdev.sweeteditor.core.encodeImeCommandBatch
import io.github.rotalexdev.sweeteditor.core.encodeIndentGuides
import io.github.rotalexdev.sweeteditor.core.expandSnippet
import io.github.rotalexdev.sweeteditor.core.pageCursor
import io.github.rotalexdev.sweeteditor.core.wordBoundaryAfter
import io.github.rotalexdev.sweeteditor.core.wordBoundaryBefore
import io.github.rotalexdev.sweeteditor.native.NativeEditorSession
import io.github.rotalexdev.sweeteditor.native.applyDecorations
import io.github.rotalexdev.sweeteditor.native.applyOptions
import io.github.rotalexdev.sweeteditor.native.clearMatchedBrackets
import io.github.rotalexdev.sweeteditor.native.createNativeEditorSession
import io.github.rotalexdev.sweeteditor.native.ensureCursorVisible
import io.github.rotalexdev.sweeteditor.native.gotoPositionFast
import io.github.rotalexdev.sweeteditor.native.gotoScrollCorrectionPx
import io.github.rotalexdev.sweeteditor.native.applyTextEdits
import io.github.rotalexdev.sweeteditor.native.handleGestureEvent
import io.github.rotalexdev.sweeteditor.native.handleKeyEvent
import io.github.rotalexdev.sweeteditor.native.setKeymap
import io.github.rotalexdev.sweeteditor.native.imeApplyCommands
import io.github.rotalexdev.sweeteditor.native.imeBeginSession
import io.github.rotalexdev.sweeteditor.native.imeEndSession
import io.github.rotalexdev.sweeteditor.native.setBracketGuides
import io.github.rotalexdev.sweeteditor.native.setIndentGuides
import io.github.rotalexdev.sweeteditor.native.setMatchedBrackets
import io.github.rotalexdev.sweeteditor.native.setScroll
import io.github.rotalexdev.sweeteditor.native.tickAnimations
import io.github.rotalexdev.sweeteditor.native.preloadSweetEditorCore
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/**
 * Editor view backed only by the compiled core session: the core owns
 * the document, cursor/selection, undo, folding and layout on every
 * target, and the Canvas paints its render model verbatim. There is no
 * Kotlin rendering/editing fallback: while the core preloads (JS/Wasm
 * load the Emscripten C ABI module) a Material 3 loading indicator
 * shows, and a
 * load/session failure shows an error state instead of a degraded
 * editor.
 *
 * Interaction: tap places caret, drag selects while editable,
 * double-tap/long-press selects the word, gutter fold marker toggles
 * the fold, hardware keys edit (chars, Enter, Backspace, Delete,
 * arrows, Home/End, Ctrl/Cmd+A/C/X/V/Z/Y) through the platform
 * clipboard, and the soft-keyboard IME runs through a transparent
 * Compose text field behind the Canvas (focus requested on tap).
 * Scrolling is core-owned: mouse-wheel events and, while read-only,
 * drags are forwarded to the core as gesture events (editable drags
 * keep selecting; there is no two-finger scroll, it would fight
 * drag-select), and core animations (fling, edge scroll, transient
 * scrollbar) are ticked on the delay each action result asks for.
 * Selection handles are draggable in both modes, long-press/word
 * select raises the Material 3 selection toolbar (copy/cut/paste/
 * select-all through the core session), PageUp/PageDown move by a
 * viewport, Ctrl/Cmd+Left/Right jump by word, Ctrl/Cmd+Home/End go
 * to the document edges, the caret standing on a host diagnostic
 * raises the Material 3 diagnostic card (message/source, which the
 * core never receives) with F8 / Shift+F8 jumping between problems
 * (also read-only; Escape dismisses the card until the caret moves),
 * hovering a diagnostic with the mouse raises the same card without
 * moving the caret, clicking a CodeLens label or a gutter icon
 * reports it through [onCodeLensClick] / [onGutterIconClick]
 * (hit-tested against the core frame, caret untouched), and the
 * pointer turns into a hand over those clickables,
 * and the caret blinks while editable and focused. A touch drag-select
 * shows a magnifier over the finger, and holding the drag pointer at
 * a viewport edge autoscrolls while extending the selection.
 * While editable and the text field is focused, a core IME command
 * session mirrors the soft keyboard's composition state. Read-only
 * when [editable] is false or [SweetEditorState.readOnly] is true.
 * [state] is only the snapshot/decorations mirror of the session.
 *
 * Host seams, all state-hoisted: [theme] null (the default) derives
 * a [SweetEditorTheme] from the surrounding Material 3 theme
 * ([sweetEditorThemeFromMaterialTheme]); pass an explicit theme to
 * pin the editor palette independently of the app. [syntaxProvider]
 * and [foldProvider] supply the syntax spans / fold ranges fed to
 * the core as decoration inputs; they default to the built-in
 * [BasicSyntaxProvider] / [BraceFoldProvider], a host with a real
 * parser passes its own, and null disables that input entirely
 * (host [io.github.rotalexdev.sweeteditor.core.EditorDecorations]
 * spans still apply, and win over provider spans on the lines they
 * cover). Providers are re-queried whenever the document snapshot
 * changes, so they must be cheap and side-effect free; swapping a
 * provider instance re-feeds the core on the next frame.
 * [structureProvider] supplies the indent guides, bracket-branch
 * guides and caret bracket pair fed to the core the same way; it
 * defaults to null (no guides, and the core's built-in bracket
 * scan applies), because only a host lexer knows which brackets
 * sit in strings/comments. Guides are gated by
 * [io.github.rotalexdev.sweeteditor.core.EditorOptions.indentGuides]
 * and re-queried only when the document, those options or the
 * provider change; the bracket pair is gated by
 * [io.github.rotalexdev.sweeteditor.core.EditorOptions.bracketMatching]
 * and re-queried when the caret moves. Null provider or a gated-off
 * option feeds empty guide lists / clears the external bracket
 * match, so stale structure never survives a provider swap.
 * [diagnosticCard] is the same kind of slot as [completionPopup]:
 * it receives the diagnostics under the caret (or under the mouse
 * hover) plus previous / next / dismiss callbacks, and defaults to
 * [SweetEditorDiagnosticCard]. [onLinkClick], [onCodeLensClick] and
 * [onGutterIconClick] are plain host callbacks; null means the
 * decoration is display-only and clicks fall through to caret
 * placement. [gutterGlyphs] maps host gutter icon ids to the glyph
 * text painted in the core-resolved icon rectangle (and measured
 * for gutter width); unmapped ids keep the marker-dot paint.
 * [outlineProvider] supplies the symbol tree behind sticky scroll:
 * while [stickyScroll] is on, the declarations enclosing the first
 * visible line pin to the top of the viewport (at most
 * [stickyScrollMaxRows] rows, deepest kept), and clicking a row
 * jumps to its declaration and reports it through
 * [onOutlineSymbolClick]. Null provider (the default) or
 * [stickyScroll] off renders no header; symbols are re-queried only
 * when the document snapshot changes, never per scroll frame.
 * [keymap] rebinds keys through the core keymap: bound chords are
 * forwarded to the core before the view's own key handling (so a
 * host binding wins over a default), two-chord sequences included;
 * COPY/CUT/PASTE bindings execute through the platform clipboard
 * here because the core has none, and host-defined command ids
 * report through [onKeymapCommand]. Right-click (secondary mouse
 * button) raises the Material 3 desktop context menu
 * (Cut/Copy/Paste/Select all, greyed by state, plus
 * [contextMenuItems] below a divider; [contextMenu] is its slot):
 * right-clicking outside the selection moves the caret there first,
 * inside it keeps the selection, as desktop editors do.
 * Host navigation goes through
 * [io.github.rotalexdev.sweeteditor.core.SweetEditorState.requestGoto]:
 * the view consumes it on the next frame and routes far jumps
 * through the estimated-scroll workaround instead of the core's
 * exact goto, which lays out every intervening line.
 */
@Composable
public fun SweetEditorView(
    state: SweetEditorState,
    modifier: Modifier = Modifier,
    theme: SweetEditorTheme? = null,
    fontSizeSp: Float = 14f,
    editable: Boolean = false,
    completionProvider: CompletionProvider? = null,
    syntaxProvider: SyntaxProvider? = BasicSyntaxProvider,
    foldProvider: FoldProvider? = BraceFoldProvider,
    initialFoldedLines: Set<Int> = emptySet(),
    structureProvider: StructureProvider? = null,
    outlineProvider: OutlineProvider? = null,
    documentHighlightProvider: DocumentHighlightProvider? = null,
    stickyScroll: Boolean = true,
    stickyScrollMaxRows: Int = 5,
    onOutlineSymbolClick: ((DocumentSymbol) -> Unit)? = null,
    onLinkClick: ((EditorLink) -> Unit)? = null,
    onCodeLensClick: ((CodeLens) -> Unit)? = null,
    onGutterIconClick: ((GutterIcon) -> Unit)? = null,
    gutterGlyphs: Map<Int, String> = emptyMap(),
    completionPopup: @Composable (List<CompletionItem>, Int, (CompletionItem) -> Unit) -> Unit =
        { items, selectedIndex, onPick -> CompletionPopup(items, selectedIndex, onPick) },
    diagnosticCard: @Composable (List<Diagnostic>, () -> Unit, () -> Unit, () -> Unit) -> Unit =
        { diagnostics, onPrevious, onNext, onDismiss ->
            SweetEditorDiagnosticCard(diagnostics, onPrevious, onNext, onDismiss)
        },
    keymap: EditorKeymap = EditorKeymap.Empty,
    onKeymapCommand: ((Int) -> Unit)? = null,
    contextMenuItems: List<EditorContextMenuItem> = emptyList(),
    contextMenu: @Composable (List<EditorContextMenuItem>, () -> Unit) -> Unit =
        { items, onDismiss ->
            SweetEditorContextMenu(expanded = true, items = items, onDismiss = onDismiss)
        },
) {
    val editorTheme = theme ?: sweetEditorThemeFromMaterialTheme()
    val measurer = rememberTextMeasurer()
    var tick by remember { mutableIntStateOf(0) }
    val style = TextStyle(color = editorTheme.foreground, fontSize = fontSizeSp.sp, fontFamily = FontFamily.Monospace)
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
    var foldedStarts by remember(state) { mutableStateOf(initialFoldedLines) }
    var dragAnchor by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    val effectiveEditable = editable && !state.readOnly
    var searchVisible by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var replaceText by remember { mutableStateOf("") }
    var coreSearchState by remember { mutableStateOf<CoreSearchState?>(null) }
    var completionSelected by remember { mutableIntStateOf(0) }
    var completionDismissed by remember { mutableStateOf(false) }
    var selectionToolbarVisible by remember { mutableStateOf(false) }
    // Desktop context menu anchor in viewport px; null = closed.
    var contextMenuAt by remember { mutableStateOf<Offset?>(null) }
    // First chord of an armed two-chord keymap sequence.
    var pendingKeyChord by remember { mutableStateOf<KeyChord?>(null) }
    var selectionToolbarSize by remember { mutableStateOf(IntSize.Zero) }
    var diagnosticCardSize by remember { mutableStateOf(IntSize.Zero) }
    // Caret position where the user dismissed the diagnostic card;
    // moving the caret clears it, so the card can return.
    var diagnosticDismissedAt by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    // Mouse hover over a diagnostic: document position + viewport
    // anchor of the hovered row, so the card can float there without
    // moving the caret. Null when not hovering a diagnostic.
    var hoverDiagnosticAt by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var hoverAnchor by remember { mutableStateOf(Offset.Zero) }
    var hoverDismissedAt by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    // Hand pointer while the mouse is over a clickable decoration.
    var hoverClickable by remember { mutableStateOf(false) }
    // Gutter fold chevron under the mouse, emphasized in the paint.
    var hoverFoldLine by remember { mutableStateOf<Int?>(null) }
    // Ghost suggestions dismissed with Escape; host decorations are
    // immutable snapshots, so dismissal is view-local until the host
    // publishes a new snapshot without them.
    var dismissedGhosts by remember(state) {
        mutableStateOf<Set<io.github.rotalexdev.sweeteditor.core.GhostText>>(emptySet())
    }
    var cursorBlinkOn by remember { mutableStateOf(true) }
    // Core animation scheduling: the last action result's flags/delay.
    // Nonzero flags keep the tick loop below alive; zero stops it.
    var animationFlags by remember { mutableIntStateOf(0) }
    var nextAnimationDelayMs by remember { mutableStateOf(0L) }
    // Core IME command session, live only while editable + focused.
    var imeFocused by remember { mutableStateOf(false) }
    var imeSessionId by remember { mutableStateOf<Long?>(null) }
    // Last composition reported by the text field, for transition
    // detection in onValueChange (range + its composing text).
    var lastComposition by remember { mutableStateOf<TextRange?>(null) }
    var lastComposingText by remember { mutableStateOf("") }
    val density = LocalDensity.current.density
    // Selection-drag presentation: magnifier center while a touch
    // drag selects (null hides it), and edge-autoscroll direction
    // (-1 up, 0 none, 1 down) while the drag pointer sits at a
    // viewport edge. Both are host-side, generic editor behavior;
    // geometry still comes from the core render model.
    var magnifierCenter by remember { mutableStateOf<Offset?>(null) }
    var dragEdgeDirection by remember { mutableIntStateOf(0) }
    var dragPointerOffset by remember { mutableStateOf(Offset.Zero) }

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
    // Live glyph mapping for the measurer: the session (and its
    // measurer) outlives recompositions, so it reads through this.
    val currentGutterGlyphs by rememberUpdatedState(gutterGlyphs)
    // Create-time options are baked into the core session payload,
    // so changing one recreates the session (text/cursor survive via
    // state sync; undo history does not) instead of being silently
    // ignored until the host rebuilds the whole editor.
    val createTimeOptions = with(state.options) {
        listOf(
            touchSlop, doubleTapTimeoutMs, longPressMs, flingFriction,
            flingMinVelocity, flingMaxVelocity, maxUndoStackSize,
            keyChordTimeoutMs, revealSelectionEndOnSelectAll,
        )
    }
    val sessionState: Pair<NativeEditorSession?, String?>? =
        remember(state, coreReady, createTimeOptions) {
            if (!coreReady) {
                null
            } else {
                try {
                    val created = createNativeEditorSession(
                        state.document.text,
                        ComposeNativeMeasurer(measurer, style) { currentGutterGlyphs },
                        state.options,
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
    // Initial folds ride the collapsed flag in setFoldRegions (see
    // coreModel below); toggleFold would re-expand them.
    fun syncNative(active: NativeEditorSession) {
        state.syncFromNative(active.text, active.cursorLine, active.cursorColumn, active.selection)
        bump()
    }
    // Decodes one core action result (gesture / animation tick / IME
    // commands) and applies its scheduling half: animation flags and
    // delay drive the tick loop below, needsRedraw repaints. Scroll
    // is NOT re-applied from scrollXAfter here: the core already moved
    // it, and a redundant setScroll could cancel a running fling.
    // Returns the decoded result, or null for no/undecodable payload.
    fun applyActionResult(bytes: ByteArray?) =
        bytes?.takeIf { it.isNotEmpty() }?.let {
            try {
                decodeEditorActionResult(it)
            } catch (_: IllegalArgumentException) {
                null
            }
        }?.also { result ->
            animationFlags = result.animationFlags.toInt()
            nextAnimationDelayMs = result.nextAnimationDelayMs.toLong()
            // Keep the live IME session id fresh, never resurrect one
            // after the session ended (imeSessionId == null).
            result.imeState.sessionId.takeIf { it != 0L }?.let { id ->
                if (imeSessionId != null) imeSessionId = id
            }
            if (result.needsRedraw) bump()
        }
    fun sendGesture(
        active: NativeEditorSession,
        type: Int,
        points: List<Pair<Float, Float>>,
        modifiers: Int = 0,
        wheelDeltaX: Float = 0f,
        wheelDeltaY: Float = 0f,
    ) = applyActionResult(
        active.handleGestureEvent(
            encodeGestureEvent(
                type,
                points.map { (x, y) -> CorePoint(x, y) },
                modifiers,
                wheelDeltaX,
                wheelDeltaY,
                1f,
            ),
        ),
    )
    // Host goto requests (state.requestGoto): consumed on the next
    // frame after they are set. Far jumps take the estimated-scroll
    // workaround; exact core goto would lay out every intervening
    // line and hang on very large files (docs/PERFORMANCE.md).
    LaunchedEffect(session, tick, state.pendingGoto?.sequence) {
        val active = session ?: return@LaunchedEffect
        val request = state.pendingGoto ?: return@LaunchedEffect
        state.consumeGoto(request)
        val estimated = active.gotoPositionFast(
            request.line, request.column, request.behavior,
        )
        if (estimated) {
            // Drift correction: the estimated scroll assumed uniform
            // line heights; once the core lays out the visible
            // neighbourhood the caret row's real Y is in the render
            // model, so nudge scroll by the exact delta instead of
            // leaving the target off-screen on wrapped/folded files.
            val model = active.renderModel()
            if (model != null && viewport.height > 0) {
                val correction = gotoScrollCorrectionPx(
                    cursorY = model.cursor.y,
                    cursorHeightPx = model.cursor.height,
                    viewportHeightPx = viewport.height.toFloat(),
                    behavior = request.behavior,
                )
                if (correction != 0f) {
                    active.setScroll(model.scrollX, model.scrollY + correction)
                }
            }
        }
        syncNative(active)
    }
    // IME is the sole text entry while a core session is live:
    // composition begin/update carry the provisional text, commit
    // carries the final text, and plain typing/deletion arrives as
    // COMMIT_TEXT over the replaced range. Ranges are document
    // UTF-16 offsets (coordinateSpace 0), matching TextRange.
    fun sendImeComposition(
        active: NativeEditorSession,
        transition: ImeCompositionTransition,
        range: TextRange?,
        composingText: String,
        plainRange: TextRange? = null,
        plainText: String = "",
    ) {
        val id = imeSessionId ?: return
        fun docRange(r: TextRange?) = CoreImeOffsetRange(
            coordinateSpace = 0,
            startUtf16 = (r?.start ?: 0).toLong(),
            endUtf16 = (r?.end ?: 0).toLong(),
        )
        fun compCommand(kind: Int, from: Int, to: Int, text: String) = CoreImeCommand(
            kind = kind,
            targetRange = CoreImeOffsetRange(3, from.toLong(), to.toLong()),
            selectionAfter = CoreImeSelection(3, text.length.toLong(), text.length.toLong(), 0),
            text = text,
        )
        fun restartSession() {
            // FINISH closes the core session; plain typing after a
            // composition needs a fresh one (verified against core).
            imeSessionId = active.imeBeginSession(IME_MODEL_COMMAND)
                ?.takeIf { it.isNotEmpty() }
                ?.let {
                    try {
                        decodeImeState(it).sessionId
                    } catch (_: IllegalArgumentException) {
                        null
                    }
                }
                ?.takeIf { it != 0L }
        }
        when (transition) {
            ImeCompositionTransition.BEGIN -> {
                applyActionResult(
                    active.imeApplyCommands(
                        encodeImeCommandBatch(
                            id,
                            listOf(CoreImeCommand(IME_CMD_COMPOSITION_BEGIN, docRange(range))),
                        ),
                    ),
                )
                applyActionResult(
                    active.imeApplyCommands(
                        encodeImeCommandBatch(
                            id,
                            listOf(compCommand(IME_CMD_COMPOSITION_UPDATE, 0, 0, composingText)),
                        ),
                    ),
                )
            }
            ImeCompositionTransition.UPDATE -> applyActionResult(
                active.imeApplyCommands(
                    encodeImeCommandBatch(
                        id,
                        listOf(
                            compCommand(
                                IME_CMD_COMPOSITION_UPDATE,
                                0,
                                lastComposingText.length,
                                composingText,
                            ),
                        ),
                    ),
                ),
            )
            ImeCompositionTransition.COMMIT -> {
                applyActionResult(
                    active.imeApplyCommands(
                        encodeImeCommandBatch(
                            id,
                            listOf(
                                CoreImeCommand(
                                    IME_CMD_COMPOSITION_COMMIT,
                                    docRange(range),
                                    text = composingText,
                                ),
                                CoreImeCommand(IME_CMD_COMPOSITION_FINISH, docRange(range)),
                            ),
                        ),
                    ),
                )
                restartSession()
            }
            ImeCompositionTransition.FINISH -> {
                applyActionResult(
                    active.imeApplyCommands(
                        encodeImeCommandBatch(
                            id,
                            listOf(CoreImeCommand(IME_CMD_COMPOSITION_FINISH, docRange(range))),
                        ),
                    ),
                )
                restartSession()
            }
            ImeCompositionTransition.NONE -> {
                if (plainRange == null) return
                val caret = plainRange.start + plainText.length
                applyActionResult(
                    active.imeApplyCommands(
                        encodeImeCommandBatch(
                            id,
                            listOf(
                                CoreImeCommand(
                                    kind = IME_CMD_COMPOSITION_COMMIT,
                                    targetRange = if (plainRange.collapsed) {
                                        CoreImeOffsetRange(0, -1, -1)
                                    } else {
                                        docRange(plainRange)
                                    },
                                    selectionAfter = CoreImeSelection(
                                        0,
                                        caret.toLong(),
                                        caret.toLong(),
                                        0,
                                    ),
                                    text = plainText,
                                ),
                            ),
                        ),
                    ),
                )
            }
        }
    }
    // The text field leaves composition when read-only, so its
    // onFocusChanged may never report the focus loss; reset here so
    // returning to editable does not begin a session unfocused.
    LaunchedEffect(effectiveEditable) {
        if (!effectiveEditable) imeFocused = false
    }
    // Caret blink: host presentation only. The core decides where the
    // caret is and whether it exists; the view toggles its paint
    // while editable + focused, and pins it on otherwise (read-only
    // or unfocused carets must not vanish).
    LaunchedEffect(effectiveEditable, imeFocused, state.cursor) {
        cursorBlinkOn = true
        if (effectiveEditable && imeFocused) {
            while (true) {
                delay(530L)
                cursorBlinkOn = !cursorBlinkOn
            }
        }
    }
    // Core IME command session: begun when editable + text-field
    // focused, ended on focus loss, read-only, session swap or
    // dispose (declared before the session-close effect below).
    DisposableEffect(session, effectiveEditable, imeFocused) {
        val active = session
        var begunId: Long? = null
        if (active != null && effectiveEditable && imeFocused) {
            val id = active.imeBeginSession(IME_MODEL_COMMAND)
                ?.takeIf { it.isNotEmpty() }
                ?.let {
                    try {
                        decodeImeState(it).sessionId
                    } catch (_: IllegalArgumentException) {
                        null
                    }
                }
                ?.takeIf { it != 0L }
            begunId = id
            imeSessionId = id
            // Focus regained mid-composition: replay begin+update so
            // the new session sees the composition already in flight.
            val composition = lastComposition
            if (id != null && composition != null) {
                sendImeComposition(
                    active,
                    ImeCompositionTransition.BEGIN,
                    composition,
                    lastComposingText,
                )
            }
        }
        onDispose {
            begunId?.let { id ->
                session?.imeEndSession(id)
                if (imeSessionId == id) imeSessionId = null
            }
        }
    }
    // Animation tick loop: runs while the last result reported
    // nonzero animation flags, waiting the delay that result asked
    // for (0 = next frame). Each tick's own result decides whether
    // the loop continues, so flag changes mid-loop need no restart.
    LaunchedEffect(session, animationFlags != 0) {
        val active = session ?: return@LaunchedEffect
        if (animationFlags == 0) return@LaunchedEffect
        var delayMs = nextAnimationDelayMs
        while (true) {
            if (delayMs <= 0L) {
                withFrameNanos { }
            } else {
                delay(delayMs.coerceAtMost(1000L))
            }
            val result = applyActionResult(active.tickAnimations()) ?: break
            syncNative(active)
            if (result.animationFlags.toInt() == 0) break
            delayMs = result.nextAnimationDelayMs.toLong()
        }
        animationFlags = 0
    }
    DisposableEffect(session) { onDispose { session?.close() } }
    // Structure decoration inputs, split by what invalidates them so
    // caret moves never recompute guides: guides re-feed only on
    // document/options/provider/session change, the bracket pair
    // also on caret move. Both run before the coreModel block below
    // in the same composition, so its renderModel() already paints
    // the fresh structure. state.cursor is a plain mirror var (not
    // snapshot state); caret moves reach composition through the
    // tick bump in syncNative, and the cursor key here catches any
    // move that arrived alongside another recomposition trigger.
    // Null provider or indentGuides off feeds empty lists, clearing
    // guides a previous provider/option state left in the core.
    remember(
        session, structureProvider, state.document,
        state.options.indentGuides, state.options.tabSize,
    ) {
        session?.let { s ->
            val provider = structureProvider?.takeIf { state.options.indentGuides }
            s.setIndentGuides(
                encodeIndentGuides(
                    provider?.indentGuides(state.document, state.options.tabSize)
                        ?: emptyList(),
                ),
            )
            s.setBracketGuides(
                encodeBracketGuides(
                    provider?.bracketGuides(state.document) ?: emptyList(),
                ),
            )
        }
    }
    remember(
        session, structureProvider, state.document,
        state.options.bracketMatching, state.cursor,
    ) {
        session?.let { s ->
            val pair = if (state.options.bracketMatching) {
                structureProvider?.bracketMatch(state.document, state.cursor)
            } else {
                null
            }
            if (pair != null) {
                s.setMatchedBrackets(
                    pair.open.line, pair.open.col, pair.close.line, pair.close.col,
                )
            } else {
                s.clearMatchedBrackets()
            }
        }
    }
    val coreModel = remember(
        session, tick, viewport, effectiveEditable, editorTheme, state.document,
        syntaxProvider, foldProvider, documentHighlightProvider, state.cursor,
        foldedStarts, state.decorations, state.options, dismissedGhosts,
    ) {
        session?.let { s ->
            if (viewport.width > 0 && viewport.height > 0) s.setViewport(viewport.width, viewport.height)
            s.setReadOnly(!effectiveEditable)
            for (kind in TokenKind.entries) {
                s.registerTextStyle(kind.ordinal + 1, editorTheme.color(kind).toArgb(), 0, 0)
            }
            s.applyOptions(state.options)
            s.setRenderColors(
                encodeEditorRenderColors(
                    text = editorTheme.foreground.toArgb(),
                    link = editorTheme.number.toArgb(),
                    activeLink = editorTheme.keyword.toArgb(),
                    codeLens = editorTheme.gutter.toArgb(),
                    activeCodeLens = editorTheme.foreground.toArgb(),
                ),
            )
            // Decoration inputs only: spans/fold ranges go to the core,
            // which decides layout, visibility and final geometry.
            // Host decorations apply first (empty families clear), then
            // provider syntax spans fill the lines host SYNTAX spans do
            // not cover, so host spans win without going stale. A null
            // provider feeds nothing (and clears what a previous
            // provider fed, via the empty batch).
            // Document highlights: host decorations win; otherwise
            // the provider's occurrences for the caret word feed the
            // core highlight channel (re-queried per frame build,
            // which caret moves already trigger via tick).
            val providerHighlights =
                if (state.decorations.documentHighlights.isEmpty()) {
                    documentHighlightProvider
                        ?.highlights(state.document, state.cursor)
                        .orEmpty()
                } else {
                    state.decorations.documentHighlights
                }
            s.applyDecorations(
                state.decorations.copy(
                    ghostText = state.decorations.ghostText - dismissedGhosts,
                    documentHighlights = providerHighlights,
                ),
            )
            val hostSyntaxLines = state.decorations.spans
                .filter { it.layer == SpanLayer.SYNTAX }
                .map { it.line }
                .toSet()
            s.setBatchLineSpans(
                encodeBatchLineSpans(
                    (syntaxProvider?.spans(state.document) ?: emptyList())
                        .filter { it.line !in hostSyntaxLines },
                ) { it.ordinal + 1 },
            )
            s.setFoldRegions(
                encodeFoldRegions(
                    foldProvider?.folds(state.document) ?: emptyList(),
                    foldedStarts,
                ),
            )
            s.renderModel()
        }
    }
    val currentCoreModel by rememberUpdatedState(coreModel)
    // Sticky-scroll symbols: recomputed on document change only, the
    // per-frame part is the pure enclosing-chain lookup against the
    // core frame's first visible line.
    val outlineSymbols = remember(outlineProvider, state.document, stickyScroll) {
        if (stickyScroll) {
            outlineProvider?.symbols(state.document) ?: emptyList()
        } else {
            emptyList()
        }
    }
    // Edge autoscroll while drag-selecting: the pointer can sit still
    // at the viewport edge, so scrolling/extending runs on a timer,
    // not on move events. Each step scrolls one line through the
    // core (which clamps), then extends the selection to the pointer
    // against the fresh render model.
    LaunchedEffect(session, dragEdgeDirection) {
        val active = session ?: return@LaunchedEffect
        if (dragEdgeDirection == 0) return@LaunchedEffect
        while (true) {
            delay(50L)
            val model = currentCoreModel ?: break
            active.setScroll(
                model.scrollX,
                model.scrollY + dragEdgeDirection * lineHeight * density,
            )
            bump()
            val anchor = dragAnchor ?: break
            currentCoreModel?.positionAt(dragPointerOffset)?.let { (l, c) ->
                active.setSelection(anchor.first, anchor.second, l, c)
            }
            syncNative(active)
        }
    }
    // Host keymap feeds the core wholesale; swapping the instance
    // rebinds, Empty restores core defaults.
    LaunchedEffect(session, keymap) {
        session?.setKeymap(keymap.encode())
        pendingKeyChord = null
    }
    val loadError = coreError ?: sessionState?.second
    val completionItems = remember(
        state.document, state.cursor, tick, effectiveEditable, completionProvider, session,
    ) {
        if (effectiveEditable && completionProvider != null && session != null) {
            state.completions(completionProvider)
        } else {
            emptyList()
        }
    }
    val completionVisible = completionItems.isNotEmpty() && !completionDismissed
    // Diagnostics under the caret, from the host decorations (the
    // core only got severity/range; message/source live here). The
    // card yields to the completion popup, selection toolbar and
    // search bar, which own the caret area while they are up.
    val caretDiagnostics = diagnosticsAt(
        state.decorations.diagnostics,
        state.cursor.line,
        state.cursor.col,
    )
    // Hover wins over the caret card: the mouse is where the user is
    // looking. Both feed the same slot; only the anchor differs.
    val hoverDiagnostics = hoverDiagnosticAt?.let { (line, col) ->
        diagnosticsAt(state.decorations.diagnostics, line, col)
    }.orEmpty()
    val hoverCardVisible = hoverDiagnostics.isNotEmpty() &&
        hoverDismissedAt != hoverDiagnosticAt &&
        !completionVisible && !selectionToolbarVisible && !searchVisible
    val shownDiagnostics = if (hoverCardVisible) hoverDiagnostics else caretDiagnostics
    val diagnosticCardVisible = hoverCardVisible || (
        caretDiagnostics.isNotEmpty() &&
            diagnosticDismissedAt != (state.cursor.line to state.cursor.col) &&
            !completionVisible && !selectionToolbarVisible && !searchVisible
        )
    LaunchedEffect(state.cursor) {
        if (diagnosticDismissedAt != (state.cursor.line to state.cursor.col)) {
            diagnosticDismissedAt = null
        }
    }
    fun navigateDiagnostic(forward: Boolean) {
        val active = session ?: return
        // Base on the shown problem's start, not the caret inside it,
        // so previous/next leave the current problem instead of
        // landing back on it (see adjacentDiagnostic).
        val base = shownDiagnostics.minWithOrNull(compareBy({ it.line }, { it.start }))
        val target = adjacentDiagnostic(
            state.decorations.diagnostics,
            base?.line ?: state.cursor.line,
            base?.start ?: state.cursor.col,
            forward,
        ) ?: return
        diagnosticDismissedAt = null
        hoverDismissedAt = null
        selectionToolbarVisible = false
        active.setCursor(target.line, target.start)
        active.ensureCursorVisible()
        syncNative(active)
    }
    LaunchedEffect(completionItems) { completionSelected = 0 }
    LaunchedEffect(state.document, state.cursor) { completionDismissed = false }
    fun acceptCompletion(item: CompletionItem) {
        val active = session ?: return
        // LSP semantics: textEdit.range replaces the typed prefix
        // range, additionalTextEdits land in the same undoable
        // operation. Without either, the prefix range is replaced
        // by insertText as before.
        val mainRange = item.textEdit?.range ?: state.completionPrefixRange()
        val rawText = item.textEdit?.newText ?: item.insertText
        val expanded = if (item.snippet) expandSnippet(rawText) else null
        val mainText = expanded?.text ?: rawText
        if (item.textEdit != null || item.additionalTextEdits.isNotEmpty()) {
            fun coreEdit(range: io.github.rotalexdev.sweeteditor.core.Selection, text: String) =
                CoreTextEdit(
                    CoreTextRange(
                        CoreTextPosition(range.startLine, range.startCol),
                        CoreTextPosition(range.endLine, range.endCol),
                    ),
                    text,
                )
            // Main edit first: the core places the caret from the
            // first edit, and additional edits (imports) must not
            // steal it. Ranges are provider positions in the
            // pre-accept document; the core applies them as one op.
            active.applyTextEdits(
                encodeTextEdits(
                    listOf(coreEdit(mainRange, mainText)) +
                        item.additionalTextEdits.map { coreEdit(it.range, it.newText) },
                ),
            )
            syncNative(active)
        } else {
            active.setSelection(
                mainRange.startLine, mainRange.startCol,
                mainRange.endLine, mainRange.endCol,
            )
            active.insertText(mainText)
            syncNative(active)
        }
        expanded?.tabstops?.firstOrNull()?.let { tabstop ->
            val before = mainText.substring(0, tabstop.coerceIn(0, mainText.length))
            // Additional edits above the main range shift its line;
            // only same-line predecessors shift the column. The
            // common case (import at top) is a pure line shift.
            val lineShift = item.additionalTextEdits
                .filter { it.range.endLine < mainRange.startLine }
                .sumOf { edit ->
                    edit.newText.count { it == '\n' } -
                        (edit.range.endLine - edit.range.startLine)
                }
            val line = mainRange.startLine + lineShift + before.count { it == '\n' }
            val col = if ('\n' in before) {
                before.length - (before.lastIndexOf('\n') + 1)
            } else {
                mainRange.startCol + before.length
            }
            active.setCursor(line, col)
            syncNative(active)
        }
        active.ensureCursorVisible()
        syncNative(active)
    }
    fun refreshSearchState() {
        coreSearchState = session?.searchState()
    }
    fun runSearch(query: String) {
        val active = session ?: return
        if (query.isEmpty()) {
            active.clearSearch()
        } else {
            active.search(query)
        }
        syncNative(active)
        refreshSearchState()
    }
    fun runSelectionToolbarAction(action: SelectionToolbarAction) {
        when (action) {
            SelectionToolbarAction.COPY -> state.copy(clipboard)
            SelectionToolbarAction.CUT -> {
                state.copy(clipboard)
                session?.backspace()
                session?.let { syncNative(it) }
            }
            SelectionToolbarAction.PASTE -> {
                clipboard.read()?.let { text ->
                    session?.insertText(text)
                    session?.let { syncNative(it) }
                }
            }
            SelectionToolbarAction.SELECT_ALL -> {
                session?.selectAll()
                session?.let { syncNative(it) }
            }
        }
        selectionToolbarVisible = false
        session?.ensureCursorVisible()
        bump()
    }
    fun closeSearch() {
        searchVisible = false
        session?.clearSearch()
        coreSearchState = null
        session?.let { syncNative(it) }
    }

    Box(
        modifier.fillMaxSize().background(editorTheme.background)
            .onSizeChanged { viewport = it },
    ) {
        when {
            loadError != null -> Text(
                text = "SweetEditor core failed to load: $loadError",
                style = MaterialTheme.typography.bodyMedium,
                color = editorTheme.keyword,
                modifier = Modifier.padding(16.dp),
            )
            !coreReady || session == null -> Row(
                modifier = Modifier.padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircularProgressIndicator(color = editorTheme.gutter)
                Text(
                    text = "Loading SweetEditor core…",
                    style = MaterialTheme.typography.bodyMedium,
                    color = editorTheme.gutter,
                )
            }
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
                            // Hoisted so recomposition does not drop an
                            // in-flight IME composition; updated from
                            // onValueChange below.
                            composition = lastComposition,
                        ),
                        onValueChange = { v ->
                            val old = state.document.text
                            fun lineCol(off: Int): Pair<Int, Int> {
                                val upto = old.substring(0, off.coerceIn(0, old.length))
                                return upto.count { it == '\n' } to
                                    (off - (upto.lastIndexOf('\n') + 1))
                            }
                            var plainRange: TextRange? = null
                            var plainText = ""
                            if (v.text != old && imeSessionId != null) {
                                var pre = 0
                                while (pre < minOf(old.length, v.text.length) &&
                                    old[pre] == v.text[pre]
                                ) pre++
                                var suf = 0
                                while (suf < minOf(old.length - pre, v.text.length - pre) &&
                                    old[old.length - 1 - suf] == v.text[v.text.length - 1 - suf]
                                ) suf++
                                plainRange = TextRange(pre, old.length - suf)
                                plainText = v.text.substring(pre, v.text.length - suf)
                            } else if (v.text != old) {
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
                            // With a live core IME session the commands
                            // below are the only text entry (no diff
                            // insert above); without one, the diff is
                            // the fallback entry. See sendImeComposition.
                            val composingText = v.composition?.let { range ->
                                v.text.substring(
                                    range.start.coerceIn(0, v.text.length),
                                    range.end.coerceIn(0, v.text.length),
                                )
                            } ?: ""
                            val transition = imeCompositionTransition(
                                prevRange = lastComposition,
                                prevText = lastComposingText,
                                nextRange = v.composition,
                                nextText = composingText,
                                textChanged = v.text != old,
                            )
                            val transitionRange = v.composition ?: lastComposition
                            lastComposition = v.composition
                            lastComposingText = composingText
                            sendImeComposition(
                                session,
                                transition,
                                transitionRange,
                                if (transition == ImeCompositionTransition.COMMIT) {
                                    plainText
                                } else {
                                    composingText
                                },
                                plainRange = if (
                                    transition == ImeCompositionTransition.NONE
                                ) {
                                    plainRange
                                } else {
                                    null
                                },
                                plainText = plainText,
                            )
                            session.ensureCursorVisible()
                            syncNative(session)
                        },
                        modifier = Modifier.fillMaxSize().focusRequester(focusRequester)
                            .onFocusChanged { imeFocused = it.isFocused },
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
                        .semantics {
                            contentDescription =
                                (if (effectiveEditable) "Code editor" else "Code viewer") +
                                    ", line ${state.cursor.line + 1}, " +
                                    "column ${state.cursor.col + 1}" +
                                    if (foldedStarts.isEmpty()) {
                                        ""
                                    } else {
                                        ", ${foldedStarts.size} folded " +
                                            if (foldedStarts.size == 1) "region" else "regions"
                                    }
                        }
                        .pointerHoverIcon(
                            if (hoverClickable) PointerIcon.Hand else PointerIcon.Text,
                        )
                        .focusable()
                        .onPreviewKeyEvent { event ->
                            if (event.type != KeyEventType.KeyDown) {
                                return@onPreviewKeyEvent false
                            }
                            // Host keymap first: an explicit binding
                            // wins over every default below. Bound
                            // chords forward to the core (which owns
                            // sequence state and built-in execution);
                            // COPY/CUT/PASTE execute here through the
                            // platform clipboard, which the core
                            // does not have; host-defined ids report
                            // through onKeymapCommand.
                            if (keymap.bindings.isNotEmpty()) {
                                val chord = keyChordOf(event)
                                if (chord != null) {
                                    val binding = resolveKeyBinding(
                                        keymap.bindings, pendingKeyChord, chord,
                                    )
                                    val sequenceStart = binding == null &&
                                        isSequenceStart(keymap.bindings, chord)
                                    if (binding != null || sequenceStart) {
                                        // Arm the sequence even when a
                                        // single-chord binding also fired:
                                        // Ctrl+K then Ctrl+C must still
                                        // resolve the two-chord binding.
                                        pendingKeyChord =
                                            if (isSequenceStart(keymap.bindings, chord)) {
                                                chord
                                            } else {
                                                null
                                            }
                                        val modifiers = chord.modifiers
                                            .fold(0) { acc, m -> acc or m.bit }
                                        when (binding?.builtinCommand) {
                                            EditorBuiltinCommand.COPY ->
                                                state.copy(clipboard)
                                            EditorBuiltinCommand.CUT -> {
                                                state.copy(clipboard)
                                                if (effectiveEditable) {
                                                    session.backspace()
                                                    syncNative(session)
                                                }
                                            }
                                            EditorBuiltinCommand.PASTE -> {
                                                if (effectiveEditable) {
                                                    clipboard.read()?.let { text ->
                                                        session.insertText(text)
                                                        syncNative(session)
                                                    }
                                                }
                                            }
                                            else -> {
                                                val result = applyActionResult(
                                                    session.handleKeyEvent(
                                                        chord.keyCode, null, modifiers,
                                                    ),
                                                )
                                                val command = result?.command ?: 0
                                                if (command >
                                                    EditorBuiltinCommand
                                                        .TRIGGER_COMPLETION.ordinal
                                                ) {
                                                    onKeymapCommand?.invoke(command)
                                                }
                                                syncNative(session)
                                            }
                                        }
                                        session.ensureCursorVisible()
                                        bump()
                                        return@onPreviewKeyEvent true
                                    }
                                    pendingKeyChord = null
                                }
                            }
                            val mod = event.isCtrlPressed || event.isMetaPressed
                            if (mod && event.key == Key.F) {
                                searchVisible = true
                                return@onPreviewKeyEvent true
                            }
                            if (event.key == Key.Escape && completionVisible) {
                                completionDismissed = true
                                return@onPreviewKeyEvent true
                            }
                            if (event.key == Key.Escape && diagnosticCardVisible) {
                                diagnosticDismissedAt =
                                    state.cursor.line to state.cursor.col
                                hoverDismissedAt = hoverDiagnosticAt
                                return@onPreviewKeyEvent true
                            }
                            if (event.key == Key.F8 &&
                                state.decorations.diagnostics.isNotEmpty()
                            ) {
                                navigateDiagnostic(forward = !event.isShiftPressed)
                                return@onPreviewKeyEvent true
                            }
                            if (event.key == Key.Escape && contextMenuAt != null) {
                                contextMenuAt = null
                                return@onPreviewKeyEvent true
                            }
                            if (event.key == Key.Escape && searchVisible) {
                                closeSearch()
                                return@onPreviewKeyEvent true
                            }
                            if (event.key == Key.Escape && selectionToolbarVisible) {
                                selectionToolbarVisible = false
                                return@onPreviewKeyEvent true
                            }
                            val navigationKey = event.key in setOf(
                                Key.DirectionLeft, Key.DirectionRight,
                                Key.DirectionUp, Key.DirectionDown,
                                Key.MoveHome, Key.MoveEnd,
                                Key.PageUp, Key.PageDown,
                            ) || (mod && event.key == Key.A) || (mod && event.key == Key.C)
                            if (!effectiveEditable && !navigationKey) {
                                return@onPreviewKeyEvent false
                            }
                            if (completionVisible) {
                                when (event.key) {
                                    Key.DirectionDown -> {
                                        completionSelected =
                                            (completionSelected + 1) % completionItems.size
                                        return@onPreviewKeyEvent true
                                    }
                                    Key.DirectionUp -> {
                                        completionSelected =
                                            (completionSelected - 1 + completionItems.size) %
                                            completionItems.size
                                        return@onPreviewKeyEvent true
                                    }
                                    Key.Enter, Key.NumPadEnter, Key.Tab -> {
                                        acceptCompletion(
                                            completionItems[
                                                completionSelected.coerceIn(
                                                    0,
                                                    completionItems.lastIndex,
                                                ),
                                            ],
                                        )
                                        return@onPreviewKeyEvent true
                                    }
                                    else -> Unit
                                }
                            }
                            fun moveTo(targetLine: Int, targetCol: Int) {
                                if (event.isShiftPressed) {
                                    val anchor = state.selection
                                    session.setSelection(
                                        anchor?.startLine ?: state.cursor.line,
                                        anchor?.startCol ?: state.cursor.col,
                                        targetLine,
                                        targetCol,
                                    )
                                } else {
                                    session.setCursor(targetLine, targetCol)
                                }
                                syncNative(session)
                            }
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
                                // Android Studio fold toggle:
                                // Ctrl/Cmd+Shift+- collapses the block
                                // at the caret, + expands it.
                                mod && event.isShiftPressed &&
                                    (event.key == Key.Minus || event.key == Key.Equals) -> {
                                    val folds = foldProvider?.folds(state.document)
                                        ?: emptyList()
                                    val start = foldStartAtLine(folds, state.cursor.line)
                                    if (start != null) {
                                        val collapse = event.key == Key.Minus
                                        if (collapse != (start in foldedStarts)) {
                                            foldedStarts = if (collapse) {
                                                foldedStarts + start
                                            } else {
                                                foldedStarts - start
                                            }
                                            session.toggleFold(start)
                                            syncNative(session)
                                        }
                                        true
                                    } else {
                                        false
                                    }
                                }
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
                                event.key == Key.Tab -> {
                                    // Inline suggestion at the caret wins
                                    // over indentation: Tab accepts it.
                                    val ghost = state.decorations.ghostText.firstOrNull {
                                        it.line == state.cursor.line &&
                                            it.col == state.cursor.col &&
                                            it !in dismissedGhosts
                                    }
                                    if (ghost != null) {
                                        dismissedGhosts = dismissedGhosts + ghost
                                        session.insertText(ghost.text)
                                    } else {
                                        session.insertText("    ")
                                    }
                                    syncNative(session); true
                                }
                                event.key == Key.Escape &&
                                    state.decorations.ghostText.any {
                                        it.line == state.cursor.line && it !in dismissedGhosts
                                    } -> {
                                    dismissedGhosts = dismissedGhosts +
                                        state.decorations.ghostText.filter {
                                            it.line == state.cursor.line
                                        }
                                    true
                                }
                                mod && event.key == Key.DirectionLeft -> {
                                    val t = state.document.wordBoundaryBefore(state.cursor)
                                    moveTo(t.line, t.col); true
                                }
                                mod && event.key == Key.DirectionRight -> {
                                    val t = state.document.wordBoundaryAfter(state.cursor)
                                    moveTo(t.line, t.col); true
                                }
                                mod && event.key == Key.MoveHome -> { moveTo(0, 0); true }
                                mod && event.key == Key.MoveEnd -> {
                                    val last = state.document.lines.lastIndex.coerceAtLeast(0)
                                    moveTo(last, state.document.lines.getOrElse(last) { "" }.length); true
                                }
                                event.key == Key.PageUp || event.key == Key.PageDown -> {
                                    val pageLines = if (viewport.height > 0) {
                                        (viewport.height / (lineHeight * density)).toInt()
                                    } else {
                                        20
                                    }
                                    val t = state.document.pageCursor(
                                        state.cursor,
                                        if (event.key == Key.PageDown) 1 else -1,
                                        pageLines,
                                    )
                                    moveTo(t.line, t.col); true
                                }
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
                            if (handled) {
                                session.ensureCursorVisible()
                                bump()
                            }
                            handled
                        }
                        .pointerInput(session, density, lineHeight) {
                            // Mouse hover: diagnostics under the
                            // pointer raise the card anchored to the
                            // hovered row (caret untouched), and
                            // clickable decorations get a hand
                            // cursor. Touch/stylus moves are ignored:
                            // hover is a mouse concept, touch already
                            // has tap-to-caret + the caret card.
                            awaitPointerEventScope {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull()
                                    when {
                                        event.type == PointerEventType.Exit ||
                                            change == null -> {
                                            hoverDiagnosticAt = null
                                            hoverClickable = false
                                            hoverFoldLine = null
                                        }
                                        event.type == PointerEventType.Move &&
                                            change.type == PointerType.Mouse -> {
                                            val model = currentCoreModel
                                            val offset = change.position
                                            val position = model?.positionAt(offset)
                                            val diagnostics = position?.let { (l, c) ->
                                                diagnosticsAt(
                                                    state.decorations.diagnostics, l, c,
                                                )
                                            }.orEmpty()
                                            hoverDiagnosticAt =
                                                if (diagnostics.isEmpty()) null else position
                                            if (diagnostics.isNotEmpty() && model != null) {
                                                val rowHeightPx = lineHeight * density
                                                val anchorY = nearestRowAnchor(
                                                    model, offset.y,
                                                )?.second ?: offset.y
                                                hoverAnchor = Offset(
                                                    offset.x,
                                                    anchorY - rowHeightPx,
                                                )
                                            }
                                            hoverFoldLine = model?.let {
                                                foldMarkerAt(
                                                    it, offset.x, offset.y,
                                                    slopPx = 12f * density,
                                                )?.logicalLine
                                            }
                                            hoverClickable = hoverFoldLine != null ||
                                                (model != null &&
                                                isOverClickableDecoration(
                                                    model,
                                                    state.decorations.codeLens,
                                                    state.decorations.gutterIcons,
                                                    offset.x,
                                                    offset.y,
                                                    lineHeight * density,
                                                ))
                                        }
                                    }
                                }
                            }
                        }
                        .pointerInput(session, density, lineHeight) {
                            // Mouse wheel: forwarded to the core as a
                            // MOUSE_WHEEL gesture in both modes; the
                            // core owns scroll position, clamping and
                            // any fling/scrollbar animation (ticked by
                            // the loop above via the action result).
                            awaitPointerEventScope {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    if (event.type != PointerEventType.Scroll) continue
                                    val change = event.changes.firstOrNull() ?: continue
                                    val delta = change.scrollDelta
                                    if (delta == Offset.Zero) continue
                                    change.consume()
                                    val mods = event.keyboardModifiers
                                    val modifiers =
                                        (if (mods.isShiftPressed) MOD_SHIFT else 0) or
                                            (if (mods.isCtrlPressed) MOD_CTRL else 0) or
                                            (if (mods.isAltPressed) MOD_ALT else 0) or
                                            (if (mods.isMetaPressed) MOD_META else 0)
                                    // Core wheel sign is positive
                                    // up/right; Compose scrollDelta is
                                    // positive down/right.
                                    val result = sendGesture(
                                        session,
                                        GESTURE_MOUSE_WHEEL,
                                        listOf(change.position.x to change.position.y),
                                        modifiers,
                                        wheelDeltaX = -delta.x,
                                        wheelDeltaY = -delta.y,
                                    )
                                    val model = currentCoreModel
                                    val moved = result != null && model != null &&
                                        (result.scrollXAfter != model.scrollX ||
                                            result.scrollYAfter != model.scrollY)
                                    if (!moved && model != null) {
                                        // Core did not move (unhandled, or
                                        // a wheel scale it ignores): scroll
                                        // directly, one line per delta
                                        // unit; the core clamps. Shift
                                        // maps vertical wheel to horizontal.
                                        val linePx = lineHeight * density
                                        val dx = if (mods.isShiftPressed && delta.x == 0f) {
                                            delta.y
                                        } else {
                                            delta.x
                                        }
                                        val dy = if (mods.isShiftPressed && delta.x == 0f) {
                                            0f
                                        } else {
                                            delta.y
                                        }
                                        session.setScroll(
                                            model.scrollX + dx * linePx,
                                            model.scrollY + dy * linePx,
                                        )
                                    }
                                    syncNative(session)
                                }
                            }
                        }
                        .pointerInput(session, density, lineHeight) {
                            // Desktop context menu: secondary-button
                            // press raises it at the pointer.
                            // Right-clicking outside the selection
                            // moves the caret there first; inside it
                            // keeps the selection for Cut/Copy.
                            awaitPointerEventScope {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    if (event.type != PointerEventType.Press ||
                                        !event.buttons.isSecondaryPressed
                                    ) {
                                        continue
                                    }
                                    val change = event.changes.firstOrNull()
                                        ?: continue
                                    if (change.type != PointerType.Mouse) continue
                                    change.consume()
                                    focusRequester.requestFocus()
                                    selectionToolbarVisible = false
                                    val position = currentCoreModel
                                        ?.positionAt(change.position)
                                    val selection = state.selection
                                    val insideSelection = position != null &&
                                        selection != null &&
                                        (position.first > selection.startLine ||
                                            (position.first == selection.startLine &&
                                                position.second >= selection.startCol)) &&
                                        (position.first < selection.endLine ||
                                            (position.first == selection.endLine &&
                                                position.second <= selection.endCol))
                                    if (position != null && !insideSelection) {
                                        session.setCursor(position.first, position.second)
                                        syncNative(session)
                                    }
                                    contextMenuAt = change.position
                                    bump()
                                }
                            }
                        }
                        .pointerInput(session, effectiveEditable, density, lineHeight) {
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
                                onDoubleTap = { offset ->
                                    selectWordAt(offset)
                                    selectionToolbarVisible = state.selection != null
                                },
                                onLongPress = { offset ->
                                    selectWordAt(offset)
                                    // Even with no word under the finger
                                    // the toolbar is the touch path to
                                    // paste/select-all.
                                    selectionToolbarVisible = true
                                },
                            ) { offset ->
                                selectionToolbarVisible = false
                                contextMenuAt = null
                                focusRequester.requestFocus()
                                // Clickable decorations first: a
                                // CodeLens label or gutter icon click
                                // is a host command, not caret
                                // placement. Null callback = display
                                // only, the tap falls through.
                                val model = currentCoreModel
                                val lens = if (model != null && onCodeLensClick != null) {
                                    codeLensAt(
                                        model,
                                        state.decorations.codeLens,
                                        offset.x,
                                        offset.y,
                                        lineHeight * density,
                                        slopPx = 6f * density,
                                    )
                                } else {
                                    null
                                }
                                val gutterIcon =
                                    if (model != null && onGutterIconClick != null) {
                                        gutterIconAt(
                                            model,
                                            state.decorations.gutterIcons,
                                            offset.x,
                                            offset.y,
                                            slopPx = 6f * density,
                                        )
                                    } else {
                                        null
                                    }
                                val marker = currentCoreModel?.let {
                                    foldMarkerAt(it, offset.x, offset.y, slopPx = 12f)
                                }
                                if (lens != null) {
                                    onCodeLensClick?.invoke(lens)
                                } else if (gutterIcon != null) {
                                    onGutterIconClick?.invoke(gutterIcon)
                                } else if (marker != null) {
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
                        .pointerInput(session, effectiveEditable, density, lineHeight) {
                            // Editable: drag selects. Read-only: the same
                            // drag is a scroll gesture, forwarded raw to
                            // the core as TOUCH down/move/up so the core
                            // owns scrolling, fling and scrollbar
                            // animation. Dragging a selection handle
                            // (either mode) adjusts the selection from
                            // the opposite end instead. No two-finger
                            // scroll in editable mode: it would fight
                            // drag-select.
                            var lastDragOffset = Offset.Zero
                            var handleDrag = false
                            fun endDrag(cancelled: Boolean) {
                                val wasHandleDrag = handleDrag
                                handleDrag = false
                                dragAnchor = null
                                dragEdgeDirection = 0
                                magnifierCenter = null
                                if (!effectiveEditable && !wasHandleDrag) {
                                    sendGesture(
                                        session,
                                        if (cancelled) {
                                            GESTURE_TOUCH_CANCEL
                                        } else {
                                            GESTURE_TOUCH_UP
                                        },
                                        listOf(lastDragOffset.x to lastDragOffset.y),
                                    )
                                    syncNative(session)
                                }
                            }
                            detectDragGestures(
                                onDragStart = { offset ->
                                    lastDragOffset = offset
                                    dragPointerOffset = offset
                                    // Handle hit-test against core handle
                                    // geometry, with a finger-sized radius.
                                    val model = currentCoreModel
                                    val selection = state.selection
                                    val radius = 24f * density
                                    fun nearHandle(handleX: Float, handleY: Float, visible: Boolean) =
                                        visible &&
                                            abs(offset.x - handleX) <= radius &&
                                            abs(offset.y - handleY) <= radius
                                    handleDrag = model != null && selection != null &&
                                        (nearHandle(
                                            model.selectionStartHandle.x,
                                            model.selectionStartHandle.y,
                                            model.selectionStartHandle.visible,
                                        ) || nearHandle(
                                            model.selectionEndHandle.x,
                                            model.selectionEndHandle.y,
                                            model.selectionEndHandle.visible,
                                        ))
                                    when {
                                        handleDrag && model != null && selection != null -> {
                                            // Anchor at the end opposite the
                                            // grabbed handle.
                                            val grabbedStart = nearHandle(
                                                model.selectionStartHandle.x,
                                                model.selectionStartHandle.y,
                                                model.selectionStartHandle.visible,
                                            )
                                            dragAnchor = if (grabbedStart) {
                                                selection.endLine to selection.endCol
                                            } else {
                                                selection.startLine to selection.startCol
                                            }
                                            if (effectiveEditable) {
                                                focusRequester.requestFocus()
                                            }
                                        }
                                        effectiveEditable -> {
                                            focusRequester.requestFocus()
                                            currentCoreModel?.positionAt(offset)?.let { (l, c) ->
                                                dragAnchor = l to c
                                                session.setCursor(l, c)
                                                syncNative(session)
                                            }
                                        }
                                        else -> {
                                            sendGesture(
                                                session,
                                                GESTURE_TOUCH_DOWN,
                                                listOf(offset.x to offset.y),
                                            )
                                            syncNative(session)
                                        }
                                    }
                                    bump()
                                },
                                onDrag = { change, _ ->
                                    lastDragOffset = change.position
                                    dragPointerOffset = change.position
                                    if (effectiveEditable || handleDrag) {
                                        // Magnifier only for touch drags;
                                        // mouse drag-select needs none.
                                        magnifierCenter =
                                            if (change.type == PointerType.Touch) {
                                                change.position
                                            } else {
                                                null
                                            }
                                        val linePx = lineHeight * density
                                        dragEdgeDirection = when {
                                            change.position.y < linePx -> -1
                                            viewport.height > 0 &&
                                                change.position.y >
                                                viewport.height - linePx -> 1
                                            else -> 0
                                        }
                                        currentCoreModel?.positionAt(change.position)
                                            ?.let { (l, c) ->
                                                val anchor = dragAnchor
                                                    ?: (state.cursor.line to state.cursor.col)
                                                session.setSelection(
                                                    anchor.first, anchor.second, l, c,
                                                )
                                                syncNative(session)
                                            }
                                    } else {
                                        change.consume()
                                        sendGesture(
                                            session,
                                            GESTURE_TOUCH_MOVE,
                                            listOf(
                                                change.position.x to change.position.y,
                                            ),
                                        )
                                        syncNative(session)
                                    }
                                    bump()
                                },
                                onDragEnd = { endDrag(cancelled = false) },
                                onDragCancel = { endDrag(cancelled = true) },
                            )
                        },
                ) {
                    if (coreModel != null) {
                        drawCoreRenderModel(
                            coreModel, measurer, style, editorTheme,
                            cursorVisible = cursorBlinkOn,
                            gutterGlyphs = gutterGlyphs,
                            emphasizedFoldLine = hoverFoldLine ?: state.cursor.line,
                            showLineNumbers = state.options.lineNumbers,
                            relativeLineNumbers = state.options.relativeLineNumbers,
                            cursorLine = state.cursor.line,
                        )
                        // Magnifier: while a touch drag selects, a
                        // zoomed copy of the same core frame floats
                        // above the finger (below it near the top
                        // edge), so the caret stays visible under it.
                        // Pure Canvas clip/translate/scale over the
                        // core model; no second layout.
                        magnifierCenter?.let { center ->
                            val width = 160f * density
                            val height = 64f * density
                            val left = (center.x - width / 2f)
                                .coerceIn(0f, maxOf(0f, size.width - width))
                            val above = center.y - height - 48f * density
                            val top = if (above >= 0f) above else center.y + 48f * density
                            val path = Path().apply {
                                addRoundRect(
                                    RoundRect(
                                        left, top, left + width, top + height,
                                        CornerRadius(12f * density),
                                    ),
                                )
                            }
                            clipPath(path) {
                                translate(left + width / 2f, top + height / 2f) {
                                    scale(1.5f, 1.5f, Offset.Zero) {
                                        translate(-center.x, -center.y) {
                                            drawCoreRenderModel(
                                                coreModel, measurer, style, editorTheme,
                                                gutterGlyphs = gutterGlyphs,
                                                showLineNumbers = state.options.lineNumbers,
                                                relativeLineNumbers =
                                                    state.options.relativeLineNumbers,
                                                cursorLine = state.cursor.line,
                                            )
                                        }
                                    }
                                }
                            }
                            drawPath(
                                path,
                                editorTheme.gutter,
                                style = Stroke(width = 1f * density),
                            )
                        }
                    } else {
                        drawRect(editorTheme.background)
                    }
                }
                if (completionVisible) {
                    val popupX = coreModel?.let { (it.cursor.x / density).dp } ?: 64.dp
                    val popupY = coreModel?.let {
                        ((it.cursor.y + it.cursor.height) / density).dp
                    } ?: (state.cursor.line * lineHeight + lineHeight).dp
                    Box(Modifier.offset(x = popupX, y = popupY)) {
                        completionPopup(completionItems, completionSelected) { item ->
                            acceptCompletion(item)
                        }
                    }
                }
                if (selectionToolbarVisible) {
                    // Anchored to the selection geometry from the core
                    // frame (handles when visible, cursor otherwise),
                    // above it or below near the top edge, clamped to
                    // the viewport; measured size feeds the next frame.
                    val model = coreModel
                    val start = model?.selectionStartHandle
                    val end = model?.selectionEndHandle
                    val anchorCenterX = when {
                        start != null && end != null && (start.visible || end.visible) ->
                            (start.x + end.x) / 2f
                        model != null -> model.cursor.x
                        else -> viewport.width / 2f
                    }
                    val selectionTop = when {
                        start != null && end != null && (start.visible || end.visible) ->
                            minOf(start.y - start.height, end.y - end.height)
                        model != null -> model.cursor.y
                        else -> 0f
                    }
                    val selectionBottom = when {
                        start != null && end != null && (start.visible || end.visible) ->
                            maxOf(start.y, end.y)
                        model != null -> model.cursor.y + model.cursor.height
                        else -> 0f
                    }
                    val toolbarOffset = selectionToolbarOffset(
                        anchorCenterX = anchorCenterX,
                        selectionTop = selectionTop,
                        selectionBottom = selectionBottom,
                        toolbarWidth = if (selectionToolbarSize.width > 0) {
                            selectionToolbarSize.width.toFloat()
                        } else {
                            320f * density
                        },
                        toolbarHeight = if (selectionToolbarSize.height > 0) {
                            selectionToolbarSize.height.toFloat()
                        } else {
                            48f * density
                        },
                        viewportWidth = viewport.width.toFloat(),
                        viewportHeight = viewport.height.toFloat(),
                        gap = 8f * density,
                        margin = 8f * density,
                    )
                    SweetEditorSelectionToolbar(
                        actions = selectionToolbarActions(
                            hasSelection = state.selectedText().isNotEmpty(),
                            editable = effectiveEditable,
                            clipboardHasText = !clipboard.read().isNullOrEmpty(),
                        ),
                        onAction = { runSelectionToolbarAction(it) },
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .offset {
                                IntOffset(
                                    toolbarOffset.x.toInt(),
                                    toolbarOffset.y.toInt(),
                                )
                            }
                            .onSizeChanged { selectionToolbarSize = it },
                    )
                }
                contextMenuAt?.let { anchor ->
                    val builtIns = contextMenuActions(
                        hasSelection = state.selectedText().isNotEmpty(),
                        editable = effectiveEditable,
                        clipboardHasText = !clipboard.read().isNullOrEmpty(),
                    ).map { (action, enabled) ->
                        EditorContextMenuItem(
                            label = contextMenuLabel(action),
                            enabled = enabled,
                        ) { runSelectionToolbarAction(action) }
                    }
                    val hostItems = contextMenuItems.mapIndexed { index, item ->
                        if (index == 0) item.copy(dividerBefore = true) else item
                    }
                    Box(
                        Modifier
                            .align(Alignment.TopStart)
                            .offset {
                                IntOffset(anchor.x.toInt(), anchor.y.toInt())
                            },
                    ) {
                        contextMenu(builtIns + hostItems) { contextMenuAt = null }
                    }
                }
                if (diagnosticCardVisible) {
                    // Anchored to the caret line from the core frame,
                    // below it or above near the bottom edge, clamped
                    // to the viewport; measured size feeds next frame.
                    val model = coreModel
                    val cardOffset = diagnosticCardOffset(
                        anchorX = if (hoverCardVisible) {
                            hoverAnchor.x
                        } else {
                            model?.cursor?.x ?: viewport.width / 2f
                        },
                        lineTop = if (hoverCardVisible) {
                            hoverAnchor.y
                        } else {
                            model?.cursor?.y ?: 0f
                        },
                        lineBottom = if (hoverCardVisible) {
                            hoverAnchor.y + lineHeight * density
                        } else {
                            model?.let { it.cursor.y + it.cursor.height } ?: 0f
                        },
                        cardWidth = if (diagnosticCardSize.width > 0) {
                            diagnosticCardSize.width.toFloat()
                        } else {
                            320f * density
                        },
                        cardHeight = if (diagnosticCardSize.height > 0) {
                            diagnosticCardSize.height.toFloat()
                        } else {
                            120f * density
                        },
                        viewportWidth = viewport.width.toFloat(),
                        viewportHeight = viewport.height.toFloat(),
                        gap = 8f * density,
                        margin = 8f * density,
                    )
                    Box(
                        Modifier
                            .align(Alignment.TopStart)
                            .offset {
                                IntOffset(cardOffset.x.toInt(), cardOffset.y.toInt())
                            }
                            .onSizeChanged { diagnosticCardSize = it },
                    ) {
                        diagnosticCard(
                            shownDiagnostics,
                            { navigateDiagnostic(forward = false) },
                            { navigateDiagnostic(forward = true) },
                            {
                                diagnosticDismissedAt =
                                    state.cursor.line to state.cursor.col
                                hoverDismissedAt = hoverDiagnosticAt
                            },
                        )
                    }
                }
                if (outlineSymbols.isNotEmpty()) {
                    SweetEditorStickyScroll(
                        symbols = outlineSymbols,
                        firstVisibleLine = coreModel?.lines?.firstOrNull()?.logicalLine ?: 0,
                        theme = editorTheme,
                        maxRows = stickyScrollMaxRows,
                        fontSizeSp = fontSizeSp - 1f,
                        modifier = Modifier.align(Alignment.TopStart).fillMaxWidth(),
                        onPick = { symbol ->
                            state.requestGoto(symbol.line, symbol.column)
                            onOutlineSymbolClick?.invoke(symbol)
                            bump()
                        },
                    )
                }
                if (searchVisible) {
                    SweetEditorSearchBar(
                        query = searchQuery,
                        onQueryChange = { query ->
                            searchQuery = query
                            runSearch(query)
                        },
                        matchCount = coreSearchState?.matchCount ?: 0,
                        currentMatchIndex = coreSearchState?.currentIndex ?: -1,
                        onPrevious = {
                            session.findPreviousSearchMatch()
                            session.ensureCursorVisible()
                            syncNative(session)
                            refreshSearchState()
                        },
                        onNext = {
                            session.findNextSearchMatch()
                            session.ensureCursorVisible()
                            syncNative(session)
                            refreshSearchState()
                        },
                        onClose = { closeSearch() },
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp)
                            .widthIn(max = 520.dp),
                        replaceText = if (effectiveEditable) replaceText else null,
                        onReplaceTextChange = if (effectiveEditable) {
                            { replaceText = it }
                        } else {
                            null
                        },
                        onReplace = if (effectiveEditable) {
                            {
                                session.replaceCurrentSearchMatch(replaceText)
                                syncNative(session)
                                refreshSearchState()
                            }
                        } else {
                            null
                        },
                        onReplaceAll = if (effectiveEditable) {
                            {
                                session.replaceAllSearchMatches(replaceText)
                                syncNative(session)
                                refreshSearchState()
                            }
                        } else {
                            null
                        },
                    )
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

/**
 * Legacy default completion popup, kept for source compatibility.
 * The view's default slot is now the Material 3 [CompletionPopup]
 * with keyboard selection; [theme] is ignored because the popup
 * follows `MaterialTheme`.
 */
@Composable
public fun DefaultCompletionPopup(
    items: List<CompletionItem>,
    theme: SweetEditorTheme,
    onPick: (CompletionItem) -> Unit,
) {
    CompletionPopup(items, selectedIndex = 0, onSelect = onPick)
}

// Core gesture event types (gesture.h ordinals, see docs/CORE_API.md
// 2.7): touch 1/3/5/6, mouse wheel 10. Modifier bitmask SHIFT=1
// CTRL=2 ALT=4 META=8.
internal const val GESTURE_TOUCH_DOWN: Int = 1
internal const val GESTURE_TOUCH_MOVE: Int = 3
internal const val GESTURE_TOUCH_UP: Int = 5
internal const val GESTURE_TOUCH_CANCEL: Int = 6
internal const val GESTURE_MOUSE_WHEEL: Int = 10
internal const val MOD_SHIFT: Int = 1
internal const val MOD_CTRL: Int = 2
internal const val MOD_ALT: Int = 4
internal const val MOD_META: Int = 8

// Core IME ordinals: command kinds per InteractionProtocol
// (1=BEGIN_COMPOSITION, 2=UPDATE_COMPOSITION, 3=COMMIT_TEXT,
// 4=FINISH_COMPOSITION). The COMMAND mutation-model ordinal is not
// documented in the landed session API yet; 0 is assumed and is the
// one value the coordinator must confirm against the core.
internal const val IME_MODEL_COMMAND: Int = 0
internal const val IME_CMD_COMPOSITION_BEGIN: Int = 1
internal const val IME_CMD_COMPOSITION_UPDATE: Int = 2
internal const val IME_CMD_COMPOSITION_COMMIT: Int = 3
internal const val IME_CMD_COMPOSITION_FINISH: Int = 4

/** Composition-state transition between two text-field values. */
internal enum class ImeCompositionTransition {
    NONE,
    BEGIN,
    UPDATE,
    COMMIT,
    FINISH,
}

/**
 * Maps a composition change to the transition to forward to the core
 * IME session. [textChanged] distinguishes commit (composition ended
 * and its text landed in the document through the diff insert) from
 * finish/cancel (composition ended, document untouched). Plain typing
 * with no composition on either side is [ImeCompositionTransition.NONE]:
 * the diff insert already carried it.
 */
internal fun imeCompositionTransition(
    prevRange: TextRange?,
    prevText: String,
    nextRange: TextRange?,
    nextText: String,
    textChanged: Boolean,
): ImeCompositionTransition = when {
    prevRange == null && nextRange != null -> ImeCompositionTransition.BEGIN
    prevRange != null && nextRange != null ->
        if (prevRange != nextRange || prevText != nextText) {
            ImeCompositionTransition.UPDATE
        } else {
            ImeCompositionTransition.NONE
        }
    prevRange != null && nextRange == null ->
        if (textChanged) {
            ImeCompositionTransition.COMMIT
        } else {
            ImeCompositionTransition.FINISH
        }
    else -> ImeCompositionTransition.NONE
}

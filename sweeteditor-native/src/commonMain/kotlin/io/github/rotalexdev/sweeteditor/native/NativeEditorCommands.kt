package io.github.rotalexdev.sweeteditor.native

/**
 * Typed convenience surface over the [NativeEditorSession] dispatch
 * primitives (`editorCommand` and friends), one function per core C
 * entry point that the session interface does not already expose as
 * a member. Command functions return the core `EditorActionResult`
 * CoreProtocol payload (null when the session is closed or the core
 * rejects the call); hosts that only need the side effect may ignore
 * it, hosts driving animation/redraw should decode its flags.
 * Lines and columns are 0-based, columns are UTF-16 code units.
 */

// --- Integer commands -------------------------------------------------------

/** Scrolls [line] into view; [behavior] 0=GOTO_TOP, 1=GOTO_CENTER, 2=GOTO_BOTTOM. */
public fun NativeEditorSession.scrollToLine(line: Int, behavior: Int = 0): ByteArray? =
    editorCommand(EditorCommandKind.SCROLL_TO_LINE, line, behavior)

/** Moves the cursor to ([line], [column]) and scrolls it into view. */
public fun NativeEditorSession.gotoPosition(line: Int, column: Int): ByteArray? =
    editorCommand(EditorCommandKind.GOTO_POSITION, line, column)

/** Scrolls just enough to keep the cursor visible. */
public fun NativeEditorSession.ensureCursorVisible(): ByteArray? =
    editorCommand(EditorCommandKind.ENSURE_CURSOR_VISIBLE)

/**
 * Advances core-managed animations (fling, edge scroll, transient
 * scrollbar). Schedule the next call from the result's
 * `animation_flags` / `next_animation_delay_ms`; stop when flags
 * reach zero.
 */
public fun NativeEditorSession.tickAnimations(): ByteArray? =
    editorCommand(EditorCommandKind.TICK_ANIMATIONS)

/** Recomputes pointer presentation after modifier keys change (SHIFT=1, CTRL=2, ALT=4, META=8). */
public fun NativeEditorSession.updatePointerModifiers(modifiers: Int): ByteArray? =
    editorCommand(EditorCommandKind.UPDATE_POINTER_MODIFIERS, modifiers)

/** Folds the region containing [line]. */
public fun NativeEditorSession.foldAt(line: Int): ByteArray? =
    editorCommand(EditorCommandKind.FOLD_AT, line)

/** Unfolds the region containing [line]. */
public fun NativeEditorSession.unfoldAt(line: Int): ByteArray? =
    editorCommand(EditorCommandKind.UNFOLD_AT, line)

/** Folds every fold region. */
public fun NativeEditorSession.foldAll(): ByteArray? =
    editorCommand(EditorCommandKind.FOLD_ALL)

/** Unfolds every fold region. */
public fun NativeEditorSession.unfoldAll(): ByteArray? =
    editorCommand(EditorCommandKind.UNFOLD_ALL)

/** Moves the current line (or selected lines) up by one. */
public fun NativeEditorSession.moveLineUp(): ByteArray? =
    editorCommand(EditorCommandKind.MOVE_LINE_UP)

/** Moves the current line (or selected lines) down by one. */
public fun NativeEditorSession.moveLineDown(): ByteArray? =
    editorCommand(EditorCommandKind.MOVE_LINE_DOWN)

/** Copies the current line (or selected lines) upward. */
public fun NativeEditorSession.copyLineUp(): ByteArray? =
    editorCommand(EditorCommandKind.COPY_LINE_UP)

/** Copies the current line (or selected lines) downward. */
public fun NativeEditorSession.copyLineDown(): ByteArray? =
    editorCommand(EditorCommandKind.COPY_LINE_DOWN)

/** Deletes the current line (or all selected lines). */
public fun NativeEditorSession.deleteLine(): ByteArray? =
    editorCommand(EditorCommandKind.DELETE_LINE)

/** Inserts an empty line above the current line. */
public fun NativeEditorSession.insertLineAbove(): ByteArray? =
    editorCommand(EditorCommandKind.INSERT_LINE_ABOVE)

/** Inserts an empty line below the current line. */
public fun NativeEditorSession.insertLineBelow(): ByteArray? =
    editorCommand(EditorCommandKind.INSERT_LINE_BELOW)

/** Moves the cursor to the line start, optionally extending the selection. */
public fun NativeEditorSession.moveCursorToLineStart(extendSelection: Boolean = false): ByteArray? =
    editorCommand(
        EditorCommandKind.MOVE_CURSOR_TO_LINE_START,
        if (extendSelection) 1 else 0,
    )

/** Moves the cursor to the line end, optionally extending the selection. */
public fun NativeEditorSession.moveCursorToLineEnd(extendSelection: Boolean = false): ByteArray? =
    editorCommand(
        EditorCommandKind.MOVE_CURSOR_TO_LINE_END,
        if (extendSelection) 1 else 0,
    )

/** Clears all highlight spans in every layer. */
public fun NativeEditorSession.clearHighlights(): ByteArray? =
    editorCommand(EditorCommandKind.CLEAR_HIGHLIGHTS)

/** Clears all document-highlight ranges. */
public fun NativeEditorSession.clearDocumentHighlights(): ByteArray? =
    editorCommand(EditorCommandKind.CLEAR_DOCUMENT_HIGHLIGHTS)

/** Clears indent, bracket, flow and separator guides. */
public fun NativeEditorSession.clearGuides(): ByteArray? =
    editorCommand(EditorCommandKind.CLEAR_GUIDES)

/** Clears the externally set bracket match, restoring the built-in scan. */
public fun NativeEditorSession.clearMatchedBrackets(): ByteArray? =
    editorCommand(EditorCommandKind.CLEAR_MATCHED_BRACKETS)

/** Clears style spans on [line] in [layer] (0=SYNTAX, 1=SEMANTIC, 2=OVERLAY). */
public fun NativeEditorSession.clearLineSpans(line: Int, layer: Int): ByteArray? =
    editorCommand(EditorCommandKind.CLEAR_LINE_SPANS, line, layer)

/** Clears all highlight spans in [layer] (0=SYNTAX, 1=SEMANTIC, 2=OVERLAY). */
public fun NativeEditorSession.clearHighlightsLayer(layer: Int): ByteArray? =
    editorCommand(EditorCommandKind.CLEAR_HIGHLIGHTS_LAYER, layer)

/** Notifies the core that font metrics changed (call after font/scale changes). */
public fun NativeEditorSession.onFontMetricsChanged(): ByteArray? =
    editorCommand(EditorCommandKind.ON_FONT_METRICS_CHANGED)

/** Linked editing: jumps to the next tab stop. */
public fun NativeEditorSession.linkedEditingNext(): ByteArray? =
    editorCommand(EditorCommandKind.LINKED_EDITING_NEXT)

/** Linked editing: jumps to the previous tab stop. */
public fun NativeEditorSession.linkedEditingPrev(): ByteArray? =
    editorCommand(EditorCommandKind.LINKED_EDITING_PREV)

/** Cancels linked editing mode. */
public fun NativeEditorSession.cancelLinkedEditing(): ByteArray? =
    editorCommand(EditorCommandKind.CANCEL_LINKED_EDITING)

/** Deletes the text in the given range as one edit. */
public fun NativeEditorSession.deleteTextRange(
    startLine: Int,
    startColumn: Int,
    endLine: Int,
    endColumn: Int,
): ByteArray? = editorCommand(
    EditorCommandKind.DELETE_TEXT,
    startLine,
    startColumn,
    endLine,
    endColumn,
)

/** Overrides the built-in bracket match with an exact open/close pair. */
public fun NativeEditorSession.setMatchedBrackets(
    openLine: Int,
    openColumn: Int,
    closeLine: Int,
    closeColumn: Int,
): ByteArray? = editorCommand(
    EditorCommandKind.SET_MATCHED_BRACKETS,
    openLine,
    openColumn,
    closeLine,
    closeColumn,
)

// --- Float commands ---------------------------------------------------------

/** Sets the scroll offset (clamped to the valid range by the core). */
public fun NativeEditorSession.setScroll(scrollX: Float, scrollY: Float): ByteArray? =
    editorFloatCommand(EditorFloatCommandKind.SET_SCROLL, scrollX, scrollY)

/** Sets the editor scale factor (1.0 = 100%). */
public fun NativeEditorSession.setScale(scale: Float): ByteArray? =
    editorFloatCommand(EditorFloatCommandKind.SET_SCALE, scale)

/** Sets line spacing: `lineHeight = fontHeight * multiplier + addPx`. */
public fun NativeEditorSession.setLineSpacing(addPx: Float, multiplier: Float): ByteArray? =
    editorFloatCommand(EditorFloatCommandKind.SET_LINE_SPACING, addPx, multiplier)

/** Sets extra horizontal padding between the gutter split and text start. */
public fun NativeEditorSession.setContentStartPadding(paddingPx: Float): ByteArray? =
    editorFloatCommand(EditorFloatCommandKind.SET_CONTENT_START_PADDING, paddingPx)

// --- Payload commands -------------------------------------------------------
// Payload layouts are the core CoreProtocol encodings named in
// EditorPayloadCommandKind; encoders for the decoration families
// live in sweeteditor-core, the rest are host-encoded for now.

/** Forwards one `GestureEvent` payload to the core. */
public fun NativeEditorSession.handleGestureEvent(payload: ByteArray): ByteArray? =
    editorPayloadCommand(EditorPayloadCommandKind.HANDLE_GESTURE_EVENT, payload)

/** Replaces the custom key map (`SetKeyMapPayload`). */
public fun NativeEditorSession.setKeymap(payload: ByteArray): ByteArray? =
    editorPayloadCommand(EditorPayloadCommandKind.SET_KEYMAP, payload)

/** Applies multiple text edits as one undoable operation (`ApplyTextEditsPayload`). */
public fun NativeEditorSession.applyTextEdits(payload: ByteArray): ByteArray? =
    editorPayloadCommand(EditorPayloadCommandKind.APPLY_TEXT_EDITS, payload)

/** Starts linked editing with tab-stop groups (`StartLinkedEditingPayload`). */
public fun NativeEditorSession.startLinkedEditing(payload: ByteArray): ByteArray? =
    editorPayloadCommand(EditorPayloadCommandKind.START_LINKED_EDITING, payload)

/** Applies one IME command batch payload. */
public fun NativeEditorSession.imeApplyCommands(payload: ByteArray): ByteArray? =
    editorPayloadCommand(EditorPayloadCommandKind.IME_APPLY_COMMANDS, payload)

/** Applies one IME text-update batch payload. */
public fun NativeEditorSession.imeApplyTextUpdates(payload: ByteArray): ByteArray? =
    editorPayloadCommand(EditorPayloadCommandKind.IME_APPLY_TEXT_UPDATES, payload)

/** Sets selection-handle hit-test configuration (`HandleConfig` payload). */
public fun NativeEditorSession.setHandleConfig(payload: ByteArray): ByteArray? =
    editorPayloadCommand(EditorPayloadCommandKind.SET_HANDLE_CONFIG, payload)

/** Sets range-effect styles (`EditorRangeEffectStyles` payload). */
public fun NativeEditorSession.setRangeEffectStyles(payload: ByteArray): ByteArray? =
    editorPayloadCommand(EditorPayloadCommandKind.SET_RANGE_EFFECT_STYLES, payload)

/** Replaces the indent-guide list (`SetIndentGuidesPayload`). */
public fun NativeEditorSession.setIndentGuides(payload: ByteArray): ByteArray? =
    editorPayloadCommand(EditorPayloadCommandKind.SET_INDENT_GUIDES, payload)

/** Replaces the bracket-guide list (`SetBracketGuidesPayload`). */
public fun NativeEditorSession.setBracketGuides(payload: ByteArray): ByteArray? =
    editorPayloadCommand(EditorPayloadCommandKind.SET_BRACKET_GUIDES, payload)

/** Replaces the control-flow guide list (`SetFlowGuidesPayload`). */
public fun NativeEditorSession.setFlowGuides(payload: ByteArray): ByteArray? =
    editorPayloadCommand(EditorPayloadCommandKind.SET_FLOW_GUIDES, payload)

/** Replaces the separator-guide list (`SetSeparatorGuidesPayload`). */
public fun NativeEditorSession.setSeparatorGuides(payload: ByteArray): ByteArray? =
    editorPayloadCommand(EditorPayloadCommandKind.SET_SEPARATOR_GUIDES, payload)

/** Sets document highlights for multiple lines (`SetBatchLineDocumentHighlightsPayload`). */
public fun NativeEditorSession.setBatchDocumentHighlights(payload: ByteArray): ByteArray? =
    editorPayloadCommand(EditorPayloadCommandKind.SET_BATCH_DOCUMENT_HIGHLIGHTS, payload)

/** Sets document highlights for one line (`SetLineDocumentHighlightsPayload`). */
public fun NativeEditorSession.setLineDocumentHighlights(payload: ByteArray): ByteArray? =
    editorPayloadCommand(EditorPayloadCommandKind.SET_LINE_DOCUMENT_HIGHLIGHTS, payload)

/** Sets style spans for one line (`SetLineSpansPayload`, layer in payload). */
public fun NativeEditorSession.setLineSpans(payload: ByteArray): ByteArray? =
    editorPayloadCommand(EditorPayloadCommandKind.SET_LINE_SPANS, payload)

/** Sets inlay hints for one line (`SetLineInlayHintsPayload`). */
public fun NativeEditorSession.setLineInlayHints(payload: ByteArray): ByteArray? =
    editorPayloadCommand(EditorPayloadCommandKind.SET_LINE_INLAY_HINTS, payload)

/** Sets phantom texts for one line (`SetLinePhantomTextsPayload`). */
public fun NativeEditorSession.setLinePhantomTexts(payload: ByteArray): ByteArray? =
    editorPayloadCommand(EditorPayloadCommandKind.SET_LINE_PHANTOM_TEXTS, payload)

/** Sets gutter icons for one line (`SetLineGutterIconsPayload`). */
public fun NativeEditorSession.setLineGutterIcons(payload: ByteArray): ByteArray? =
    editorPayloadCommand(EditorPayloadCommandKind.SET_LINE_GUTTER_ICONS, payload)

/** Sets CodeLens items for one line (`SetLineCodeLensPayload`). */
public fun NativeEditorSession.setLineCodeLens(payload: ByteArray): ByteArray? =
    editorPayloadCommand(EditorPayloadCommandKind.SET_LINE_CODELENS, payload)

/** Sets link ranges for one line (`SetLineLinksPayload`). */
public fun NativeEditorSession.setLineLinks(payload: ByteArray): ByteArray? =
    editorPayloadCommand(EditorPayloadCommandKind.SET_LINE_LINKS, payload)

/** Sets diagnostics for one line (`SetLineDiagnosticsPayload`). */
public fun NativeEditorSession.setLineDiagnostics(payload: ByteArray): ByteArray? =
    editorPayloadCommand(EditorPayloadCommandKind.SET_LINE_DIAGNOSTICS, payload)

/** Registers text styles in bulk (`RegisterBatchTextStylesPayload`). */
public fun NativeEditorSession.registerBatchTextStyles(payload: ByteArray): ByteArray? =
    editorPayloadCommand(EditorPayloadCommandKind.REGISTER_BATCH_TEXT_STYLES, payload)

/**
 * Encodes bracket/auto-closing pairs for the pair payload commands:
 * little-endian `u32 count`, then [opens] as `count` u32 UTF-32 code
 * points, then [closes] likewise. The core C API takes parallel
 * UTF-32 arrays instead of a CoreProtocol payload, so each platform
 * shim decodes these bytes back into arrays; a malformed payload
 * (truncated, or count beyond the byte length) is a no-op returning
 * null. [opens] and [closes] must have the same size.
 */
public fun encodeCodePointPairsPayload(opens: IntArray, closes: IntArray): ByteArray {
    require(opens.size == closes.size) {
        "opens (${opens.size}) and closes (${closes.size}) must have the same size"
    }
    val out = ByteArray(4 + 8 * opens.size)
    fun u32(offset: Int, value: Int) {
        for (i in 0 until 4) out[offset + i] = (value ushr (8 * i)).toByte()
    }
    u32(0, opens.size)
    opens.forEachIndexed { index, codePoint -> u32(4 + 4 * index, codePoint) }
    closes.forEachIndexed { index, codePoint ->
        u32(4 + 4 * opens.size + 4 * index, codePoint)
    }
    return out
}

/**
 * Decodes [encodeCodePointPairsPayload] bytes for the iOS/web shims
 * (the JNI shim decodes in C++). Null/empty means an empty pair
 * list; malformed bytes return null so the caller can no-op.
 */
internal fun decodeCodePointPairsPayload(
    payload: ByteArray?,
): Pair<IntArray, IntArray>? {
    if (payload == null || payload.isEmpty()) return IntArray(0) to IntArray(0)
    if (payload.size < 4) return null
    fun u32(offset: Int): Int {
        var value = 0
        for (i in 0 until 4) {
            value = value or ((payload[offset + i].toInt() and 0xFF) shl (8 * i))
        }
        return value
    }
    val count = u32(0)
    if (count < 0 || payload.size < 4 + 8 * count) return null
    val opens = IntArray(count) { u32(4 + 4 * it) }
    val closes = IntArray(count) { u32(4 + 4 * count + 4 * it) }
    return opens to closes
}

/** Replaces the bracket-pair list from [encodeCodePointPairsPayload] bytes. */
public fun NativeEditorSession.setBracketPairs(payload: ByteArray?): ByteArray? =
    editorPayloadCommand(EditorPayloadCommandKind.SET_BRACKET_PAIRS, payload)

/** Replaces the bracket-pair list; code points pair up by index. */
public fun NativeEditorSession.setBracketPairs(opens: IntArray, closes: IntArray): ByteArray? =
    setBracketPairs(encodeCodePointPairsPayload(opens, closes))

/** Replaces the auto-closing pair list from [encodeCodePointPairsPayload] bytes; empty disables. */
public fun NativeEditorSession.setAutoClosingPairs(payload: ByteArray?): ByteArray? =
    editorPayloadCommand(EditorPayloadCommandKind.SET_AUTO_CLOSING_PAIRS, payload)

/** Replaces the auto-closing pair list; empty arrays disable auto-closing. */
public fun NativeEditorSession.setAutoClosingPairs(
    opens: IntArray,
    closes: IntArray,
): ByteArray? = setAutoClosingPairs(encodeCodePointPairsPayload(opens, closes))

// --- Text commands ----------------------------------------------------------

/** Replaces the given range with [text] as one edit. */
public fun NativeEditorSession.replaceText(
    startLine: Int,
    startColumn: Int,
    endLine: Int,
    endColumn: Int,
    text: String,
): ByteArray? = editorTextCommand(
    EditorTextCommandKind.REPLACE_TEXT,
    text,
    startLine,
    startColumn,
    endLine,
    endColumn,
)

/** Inserts a VSCode snippet template and enters linked editing mode. */
public fun NativeEditorSession.insertSnippet(snippetTemplate: String): ByteArray? =
    editorTextCommand(EditorTextCommandKind.INSERT_SNIPPET, snippetTemplate)

/** Computes a line-level diff against [originalText] and shows it. */
public fun NativeEditorSession.computeDiff(originalText: String): ByteArray? =
    editorTextCommand(EditorTextCommandKind.COMPUTE_DIFF, originalText)

/**
 * Forwards one keyboard event to the core's default key mapping.
 * [text] is the input text for character keys, null for special
 * keys; [modifiers] is SHIFT=1, CTRL=2, ALT=4, META=8.
 */
public fun NativeEditorSession.handleKeyEvent(
    keyCode: Int,
    text: String?,
    modifiers: Int,
): ByteArray? = editorTextCommand(EditorTextCommandKind.HANDLE_KEY_EVENT, text, keyCode, modifiers)

// --- Queries ----------------------------------------------------------------

/** True when an undo step is available. */
public fun NativeEditorSession.canUndo(): Boolean =
    editorQueryInt(EditorQueryKind.CAN_UNDO) != 0

/** True when a redo step is available. */
public fun NativeEditorSession.canRedo(): Boolean =
    editorQueryInt(EditorQueryKind.CAN_REDO) != 0

/** True when the session is read-only. */
public fun NativeEditorSession.isReadOnly(): Boolean =
    editorQueryInt(EditorQueryKind.IS_READ_ONLY) != 0

/** Current auto-indent mode: 0=NONE, 1=KEEP_INDENT. */
public fun NativeEditorSession.autoIndentMode(): Int =
    editorQueryInt(EditorQueryKind.AUTO_INDENT_MODE)

/** True when [line] is visible (not hidden by folding). */
public fun NativeEditorSession.isLineVisible(line: Int): Boolean =
    editorQueryInt(EditorQueryKind.IS_LINE_VISIBLE, line) != 0

/** True when linked editing mode is active. */
public fun NativeEditorSession.isInLinkedEditing(): Boolean =
    editorQueryInt(EditorQueryKind.IS_IN_LINKED_EDITING) != 0

/** Total document line count (0 when closed). */
public fun NativeEditorSession.documentLineCount(): Int =
    editorQueryInt(EditorQueryKind.DOCUMENT_LINE_COUNT)

/** Selected text, empty when there is no selection, null when closed. */
public fun NativeEditorSession.selectedText(): String? =
    editorQueryText(EditorQueryKind.SELECTED_TEXT)

/** Word at the cursor, empty when not on a word, null when closed. */
public fun NativeEditorSession.wordAtCursor(): String? =
    editorQueryText(EditorQueryKind.WORD_AT_CURSOR)

/** Link target at ([line], [column]), empty when no link matches, null when closed. */
public fun NativeEditorSession.linkTargetAt(line: Int, column: Int): String? =
    editorQueryText(EditorQueryKind.LINK_TARGET_AT, line, column)

/** Text of document [line], null when closed. */
public fun NativeEditorSession.documentLineText(line: Int): String? =
    editorQueryText(EditorQueryKind.DOCUMENT_LINE_TEXT, line)

/** Raw `LayoutMetrics` CoreProtocol payload, or null when closed. */
public fun NativeEditorSession.layoutMetricsPayload(): ByteArray? =
    editorQueryPayload(EditorQueryKind.LAYOUT_METRICS)

/** Raw `ScrollMetrics` CoreProtocol payload, or null when closed. */
public fun NativeEditorSession.scrollMetricsPayload(): ByteArray? =
    editorQueryPayload(EditorQueryKind.SCROLL_METRICS)

/**
 * Begins an IME session with the given mutation model and returns
 * the `ImeState` payload (session id inside), or null when closed.
 */
public fun NativeEditorSession.imeBeginSession(mutationModel: Int): ByteArray? =
    editorQueryPayload(EditorQueryKind.IME_BEGIN_SESSION, mutationModel.toLong())

/** Ends the IME session [sessionId] with Finish semantics; returns its payload. */
public fun NativeEditorSession.imeEndSession(sessionId: Long): ByteArray? =
    editorQueryPayload(EditorQueryKind.IME_END_SESSION, sessionId)

/** Current `ImeState` payload for [sessionId], or null when closed. */
public fun NativeEditorSession.imeStatePayload(sessionId: Long): ByteArray? =
    editorQueryPayload(EditorQueryKind.IME_STATE, sessionId)

/** Reads a UTF-16 slice from an IME text [source]; returns the context payload. */
public fun NativeEditorSession.imeContextPayload(
    sessionId: Long,
    source: Int,
    startUtf16: Long,
    lengthUtf16: Long,
): ByteArray? = editorQueryPayload(
    EditorQueryKind.IME_CONTEXT,
    sessionId,
    source.toLong(),
    startUtf16,
    lengthUtf16,
)

/** `[firstVisibleLine, lastVisibleLine]` from the last layout pass, or null when closed. */
public fun NativeEditorSession.visibleLineRange(): IntArray? =
    editorQueryInts(EditorQueryKind.VISIBLE_LINE_RANGE)

/** `[startLine, startColumn, endLine, endColumn]` of the word at the cursor. */
public fun NativeEditorSession.wordRangeAtCursor(): IntArray? =
    editorQueryInts(EditorQueryKind.WORD_RANGE_AT_CURSOR)

/** `[x, y, height]` cursor rect in viewport coordinates, or null when closed. */
public fun NativeEditorSession.cursorRect(): FloatArray? =
    editorQueryFloats(EditorQueryKind.CURSOR_RECT)

/** `[x, y, height]` rect of ([line], [column]) in viewport coordinates. */
public fun NativeEditorSession.positionRect(line: Int, column: Int): FloatArray? =
    editorQueryFloats(EditorQueryKind.POSITION_RECT, line, column)

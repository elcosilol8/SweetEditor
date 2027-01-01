package io.github.rotalexdev.sweeteditor.core

/**
 * Wire codecs for the native core's interaction payloads: gestures, the
 * unified action result, scroll/layout metrics, IME, keymap, text edits,
 * linked editing, handle/range-effect configuration, document
 * highlights, guides, single-line decorations, batch text styles, and
 * bracket/auto-closing character pairs.
 *
 * Same CoreProtocol rules as [decodeCoreRenderModel]: little-endian, no
 * padding, booleans and enums as `i32` unless a field is documented as
 * `u8`/`u16`, list and string lengths as `u32`, `u64`/`i64` as eight
 * bytes, floats as raw `f32` bits, strings as UTF-8. Enum-valued fields
 * stay raw [Int] ordinals (documented per type) so new core values
 * never break decoding, and decoders require exact consumption so
 * protocol drift fails loudly instead of misaligning fields.
 *
 * The reader/writer below duplicate the file-private ones in
 * `CoreProtocol.kt` because this lane only adds files; merging them
 * into shared internal helpers is a safe follow-up refactor.
 */

/** One viewport-space point; the core's `PointF`. */
public data class CorePoint(
    public val x: Float,
    public val y: Float,
)

/** One 0-based document position; [column] is a UTF-16 code-unit offset. */
public data class CoreTextPosition(
    public val line: Int,
    public val column: Int,
)

/** One document range between two [CoreTextPosition]s. */
public data class CoreTextRange(
    public val start: CoreTextPosition,
    public val end: CoreTextPosition,
)

/**
 * Encodes a `GestureEvent` payload for `editor_handle_gesture_event`.
 *
 * [type] is the core's `EventType` ordinal: 0=UNDEFINED, touch
 * 1=TOUCH_DOWN, 2=TOUCH_POINTER_DOWN, 3=TOUCH_MOVE, 4=TOUCH_POINTER_UP,
 * 5=TOUCH_UP, 6=TOUCH_CANCEL, mouse 7=MOUSE_DOWN, 8=MOUSE_MOVE,
 * 9=MOUSE_UP, 10=MOUSE_WHEEL, 11=MOUSE_RIGHT_DOWN, platform passthrough
 * 12=DIRECT_SCALE, 13=DIRECT_SCROLL, 14=DIRECT_GESTURE_BEGIN,
 * 15=DIRECT_GESTURE_END. [modifiers] is the SHIFT=1, CTRL=2, ALT=4,
 * META=8 bitmask. Wheel deltas are positive up/right; [directScale] is
 * the scale factor for DIRECT_SCALE and 1 otherwise.
 */
public fun encodeGestureEvent(
    type: Int,
    points: List<CorePoint>,
    modifiers: Int = 0,
    wheelX: Float = 0f,
    wheelY: Float = 0f,
    directScale: Float = 1f,
): ByteArray {
    val writer = InteractionWriter()
    writer.i32(type)
    writer.u32(points.size)
    for (point in points) {
        writer.f32(point.x)
        writer.f32(point.y)
    }
    writer.i32(modifiers)
    writer.f32(wheelX)
    writer.f32(wheelY)
    writer.f32(directScale)
    return writer.toByteArray()
}

/** One applied text change: [range] in pre-edit coordinates, replaced by [newText]. */
public data class CoreTextChange(
    public val range: CoreTextRange,
    public val newText: String,
)

/**
 * What a tap/long-press landed on. [type] is the core's `HitTargetType`
 * ordinal: 0=NONE, 1=INLAY_HINT_TEXT, 2=INLAY_HINT_ICON,
 * 3=INLAY_HINT_COLOR, 4=CODELENS, 5=LINK, 6=GUTTER_ICON,
 * 7=FOLD_GUTTER, 8=FOLD_PLACEHOLDER. [iconId] carries the icon id (or
 * the CodeLens command id); [colorValue] is ARGB for inlay color blocks.
 */
public data class CoreHitTarget(
    public val type: Int,
    public val line: Int,
    public val column: Int,
    public val iconId: Int,
    public val colorValue: Int,
)

/**
 * Decoded `EditorActionResult`, the return payload of (almost) every
 * state-changing core call.
 *
 * Ordinals: [source] 0=NONE, 1=SETUP, 2=PROGRAMMATIC, 3=KEYBOARD,
 * 4=IME, 5=GESTURE, 6=ANIMATION, 7=DECORATION, 8=FOLDING, 9=SEARCH,
 * 10=LINKED_EDITING, 11=DIFF; [textChangeKind] 0=NONE, 1=INSERTION,
 * 2=REPLACEMENT, 3=DELETION, 4=MOVE, 5=UNDO, 6=REDO, 7=MIXED;
 * pointer cursors 0=DEFAULT, 1=TEXT, 2=HAND; [imeHostAction] 0=NONE,
 * 1=CLOSE_SESSION, 2=RESTART_SESSION, 3=SYNC_EDITING_STATE;
 * [gestureType] 0=UNDEFINED, 1=TAP, 2=DOUBLE_TAP, 3=LONG_PRESS,
 * 4=SCALE, 5=SCROLL, 6=FAST_SCROLL, 7=DRAG_SELECT, 8=CONTEXT_MENU;
 * [gestureEventType] as in [encodeGestureEvent]. [animationFlags] is a
 * bit set (1=EDGE_SCROLL, 2=FLING, 4=TRANSIENT_SCROLLBAR): while it is
 * nonzero the host must keep ticking animations, after
 * [nextAnimationDelayMs] (0 = next display frame). [interactionFlags]
 * is a bit set (1=PRIMARY_POINTER, 2=SELECTION_DRAG,
 * 4=VIEWPORT_GESTURE). [modifiers] is the SHIFT/CTRL/ALT/META bitmask
 * and [command] the resolved keymap command id (0 = none).
 */
public data class CoreEditorActionResult(
    public val handled: Boolean,
    public val needsRedraw: Boolean,
    public val source: Int,
    public val textChangeKind: Int,
    public val cursorChanged: Boolean,
    public val selectionChanged: Boolean,
    public val scrollChanged: Boolean,
    public val scaleChanged: Boolean,
    public val pointerCursorChanged: Boolean,
    public val compositionChanged: Boolean,
    public val decorationChanged: Boolean,
    public val animationFlags: Int,
    public val nextAnimationDelayMs: Int,
    public val interactionFlags: Int,
    public val textChanges: List<CoreTextChange>,
    public val cursorBefore: CoreTextPosition,
    public val cursorAfter: CoreTextPosition,
    public val hasSelectionBefore: Boolean,
    public val hasSelectionAfter: Boolean,
    public val selectionBefore: CoreTextRange,
    public val selectionAfter: CoreTextRange,
    public val scrollXBefore: Float,
    public val scrollYBefore: Float,
    public val scrollXAfter: Float,
    public val scrollYAfter: Float,
    public val scaleBefore: Float,
    public val scaleAfter: Float,
    public val pointerCursorBefore: Int,
    public val pointerCursorAfter: Int,
    public val imeHostAction: Int,
    public val imeState: CoreImeState,
    public val gestureType: Int,
    public val gestureEventType: Int,
    public val tapPoint: CorePoint,
    public val hitTarget: CoreHitTarget,
    public val modifiers: Int,
    public val command: Int,
)

/** Decodes one `EditorActionResult` payload; exact consumption required. */
public fun decodeEditorActionResult(bytes: ByteArray): CoreEditorActionResult {
    val reader = InteractionReader(bytes)
    val result = CoreEditorActionResult(
        handled = reader.bool(),
        needsRedraw = reader.bool(),
        source = reader.i32(),
        textChangeKind = reader.i32(),
        cursorChanged = reader.bool(),
        selectionChanged = reader.bool(),
        scrollChanged = reader.bool(),
        scaleChanged = reader.bool(),
        pointerCursorChanged = reader.bool(),
        compositionChanged = reader.bool(),
        decorationChanged = reader.bool(),
        animationFlags = reader.i32(),
        nextAnimationDelayMs = reader.i32(),
        interactionFlags = reader.i32(),
        textChanges = reader.list { CoreTextChange(textRange(), string()) },
        cursorBefore = reader.textPosition(),
        cursorAfter = reader.textPosition(),
        hasSelectionBefore = reader.bool(),
        hasSelectionAfter = reader.bool(),
        selectionBefore = reader.textRange(),
        selectionAfter = reader.textRange(),
        scrollXBefore = reader.f32(),
        scrollYBefore = reader.f32(),
        scrollXAfter = reader.f32(),
        scrollYAfter = reader.f32(),
        scaleBefore = reader.f32(),
        scaleAfter = reader.f32(),
        pointerCursorBefore = reader.i32(),
        pointerCursorAfter = reader.i32(),
        imeHostAction = reader.i32(),
        imeState = reader.imeState(),
        gestureType = reader.i32(),
        gestureEventType = reader.i32(),
        tapPoint = CorePoint(reader.f32(), reader.f32()),
        hitTarget = CoreHitTarget(
            type = reader.i32(),
            line = reader.i32(),
            column = reader.i32(),
            iconId = reader.i32(),
            colorValue = reader.i32(),
        ),
        modifiers = reader.i32(),
        command = reader.i32(),
    )
    reader.requireExhausted("EditorActionResult")
    return result
}

/**
 * Decoded `ScrollMetrics`: everything a host scrollbar needs without
 * re-deriving layout. Sizes are viewport-space pixels.
 */
public data class CoreScrollMetrics(
    public val scale: Float,
    public val scrollX: Float,
    public val scrollY: Float,
    public val maxScrollX: Float,
    public val maxScrollY: Float,
    public val contentWidth: Float,
    public val contentHeight: Float,
    public val viewportWidth: Float,
    public val viewportHeight: Float,
    public val textAreaX: Float,
    public val textAreaWidth: Float,
    public val canScrollX: Boolean,
    public val canScrollY: Boolean,
)

/** Decodes one `ScrollMetrics` payload; exact consumption required. */
public fun decodeScrollMetrics(bytes: ByteArray): CoreScrollMetrics {
    val reader = InteractionReader(bytes)
    val metrics = CoreScrollMetrics(
        scale = reader.f32(),
        scrollX = reader.f32(),
        scrollY = reader.f32(),
        maxScrollX = reader.f32(),
        maxScrollY = reader.f32(),
        contentWidth = reader.f32(),
        contentHeight = reader.f32(),
        viewportWidth = reader.f32(),
        viewportHeight = reader.f32(),
        textAreaX = reader.f32(),
        textAreaWidth = reader.f32(),
        canScrollX = reader.bool(),
        canScrollY = reader.bool(),
    )
    reader.requireExhausted("ScrollMetrics")
    return metrics
}

/**
 * Decoded `LayoutMetrics`: resolved font/gutter geometry, so hosts can
 * place overlays (completion popups, handles) without duplicating the
 * core's gutter math. [foldArrowMode] is 0=AUTO, 1=ALWAYS, 2=HIDDEN.
 */
public data class CoreLayoutMetrics(
    public val fontHeight: Float,
    public val fontAscent: Float,
    public val lineSpacingAdd: Float,
    public val lineSpacingMult: Float,
    public val lineNumberMargin: Float,
    public val lineNumberWidth: Float,
    public val contentStartPadding: Float,
    public val maxGutterIcons: Int,
    public val inlayHintPadding: Float,
    public val inlayHintMargin: Float,
    public val foldArrowMode: Int,
    public val hasFoldRegions: Boolean,
    public val gutterSticky: Boolean,
    public val gutterVisible: Boolean,
)

/** Decodes one `LayoutMetrics` payload; exact consumption required. */
public fun decodeLayoutMetrics(bytes: ByteArray): CoreLayoutMetrics {
    val reader = InteractionReader(bytes)
    val metrics = CoreLayoutMetrics(
        fontHeight = reader.f32(),
        fontAscent = reader.f32(),
        lineSpacingAdd = reader.f32(),
        lineSpacingMult = reader.f32(),
        lineNumberMargin = reader.f32(),
        lineNumberWidth = reader.f32(),
        contentStartPadding = reader.f32(),
        maxGutterIcons = reader.i32(),
        inlayHintPadding = reader.f32(),
        inlayHintMargin = reader.f32(),
        foldArrowMode = reader.i32(),
        hasFoldRegions = reader.bool(),
        gutterSticky = reader.bool(),
        gutterVisible = reader.bool(),
    )
    reader.requireExhausted("LayoutMetrics")
    return metrics
}

/**
 * One IME offset range in UTF-16 code units. [coordinateSpace] is
 * 0=DOCUMENT, 1=EDITING_BUFFER, 2=CONTEXT_SLICE, 3=COMPOSITION;
 * -1/-1 means "no range" (the core default).
 */
public data class CoreImeOffsetRange(
    public val coordinateSpace: Int = 0,
    public val startUtf16: Long = -1,
    public val endUtf16: Long = -1,
)

/**
 * One IME selection in UTF-16 code units. [coordinateSpace] as in
 * [CoreImeOffsetRange]; [affinity] is 0=DOWNSTREAM, 1=UPSTREAM (which
 * side of a soft-wrap boundary the caret renders on).
 */
public data class CoreImeSelection(
    public val coordinateSpace: Int = 0,
    public val anchorUtf16: Long = -1,
    public val activeUtf16: Long = -1,
    public val affinity: Int = 0,
)

/**
 * One IME command. [kind] is 0=SET_SELECTION, 1=BEGIN_COMPOSITION,
 * 2=UPDATE_COMPOSITION, 3=COMMIT_TEXT, 4=FINISH_COMPOSITION,
 * 5=CANCEL_COMPOSITION, 6=DELETE_SURROUNDING. [deleteBefore] and
 * [deleteAfter] count in [textUnit] units (0=UTF16_CODE_UNIT,
 * 1=UNICODE_CODE_POINT) for DELETE_SURROUNDING.
 */
public data class CoreImeCommand(
    public val kind: Int = 0,
    public val targetRange: CoreImeOffsetRange = CoreImeOffsetRange(),
    public val selectionAfter: CoreImeSelection = CoreImeSelection(),
    public val text: String = "",
    public val deleteBefore: Long = 0,
    public val deleteAfter: Long = 0,
    public val textUnit: Int = 0,
)

/**
 * Encodes an `ImeCommandBatch` (`u64 session_id`, `List<ImeCommand>`)
 * for `editor_ime_apply_commands`. The session id must be the one
 * issued when the session began, or the core answers SESSION_MISMATCH
 * instead of applying anything.
 */
public fun encodeImeCommandBatch(sessionId: Long, commands: List<CoreImeCommand>): ByteArray {
    val writer = InteractionWriter()
    writer.i64(sessionId)
    writer.u32(commands.size)
    for (command in commands) {
        require(command.deleteBefore >= 0 && command.deleteAfter >= 0) {
            "IME delete counts must be non-negative: $command"
        }
        writer.i32(command.kind)
        writer.imeOffsetRange(command.targetRange)
        writer.imeSelection(command.selectionAfter)
        writer.string(command.text)
        writer.i64(command.deleteBefore)
        writer.i64(command.deleteAfter)
        writer.i32(command.textUnit)
    }
    return writer.toByteArray()
}

/**
 * One IME text-update step: the [patchRange] of [oldText] is replaced
 * by [replacementText], landing on [selectionAfter]/[compositionAfter].
 * Carrying [oldText] lets the core verify the host and core agree on
 * the pre-edit text instead of patching blind.
 */
public data class CoreImeTextUpdateStep(
    public val oldText: String = "",
    public val patchRange: CoreImeOffsetRange = CoreImeOffsetRange(),
    public val replacementText: String = "",
    public val selectionAfter: CoreImeSelection = CoreImeSelection(),
    public val compositionAfter: CoreImeOffsetRange = CoreImeOffsetRange(),
)

/**
 * Encodes an `ImeTextUpdateBatch` (`u64 session_id`,
 * `u64 expected_state_revision`, `List<ImeTextUpdateStep>`) for
 * `editor_ime_apply_text_updates`. [expectedStateRevision] is the
 * revision from the last [CoreImeState] the host saw; a stale revision
 * is rejected rather than applied to diverged text.
 */
public fun encodeImeTextUpdateBatch(
    sessionId: Long,
    expectedStateRevision: Long,
    steps: List<CoreImeTextUpdateStep>,
): ByteArray {
    val writer = InteractionWriter()
    writer.i64(sessionId)
    writer.i64(expectedStateRevision)
    writer.u32(steps.size)
    for (step in steps) {
        writer.string(step.oldText)
        writer.imeOffsetRange(step.patchRange)
        writer.string(step.replacementText)
        writer.imeSelection(step.selectionAfter)
        writer.imeOffsetRange(step.compositionAfter)
    }
    return writer.toByteArray()
}

/**
 * Decoded `ImeState`. [resultCode] is 0=OK, 1=SESSION_MISMATCH,
 * 2=REJECTED, 3=READ_ONLY. [stateRevision] is echoed back as the
 * expected revision of the next text-update batch.
 */
public data class CoreImeState(
    public val resultCode: Int,
    public val sessionId: Long,
    public val stateRevision: Long,
    public val selection: CoreImeSelection,
    public val compositionRange: CoreImeOffsetRange,
)

/** Decodes one `ImeState` payload; exact consumption required. */
public fun decodeImeState(bytes: ByteArray): CoreImeState {
    val reader = InteractionReader(bytes)
    val state = reader.imeState()
    reader.requireExhausted("ImeState")
    return state
}

/**
 * Decoded `ImeTextContext`: a slice of IME-visible text starting at
 * [sliceStartUtf16] within a text of [totalLengthUtf16] UTF-16 units,
 * with the selection/composition that apply inside it. [resultCode]
 * as in [CoreImeState].
 */
public data class CoreImeTextContext(
    public val resultCode: Int,
    public val sliceStartUtf16: Long,
    public val totalLengthUtf16: Long,
    public val text: String,
    public val selection: CoreImeSelection,
    public val compositionRange: CoreImeOffsetRange,
)

/** Decodes one `ImeTextContext` payload; exact consumption required. */
public fun decodeImeTextContext(bytes: ByteArray): CoreImeTextContext {
    val reader = InteractionReader(bytes)
    val context = CoreImeTextContext(
        resultCode = reader.i32(),
        sliceStartUtf16 = reader.i64(),
        totalLengthUtf16 = reader.i64(),
        text = reader.string(),
        selection = reader.imeSelection(),
        compositionRange = reader.imeOffsetRange(),
    )
    reader.requireExhausted("ImeTextContext")
    return context
}

/**
 * One key chord: [modifiers] is the SHIFT=1, CTRL=2, ALT=4, META=8
 * bitmask (wire `u8`) and [keyCode] the core's `KeyCode` value (wire
 * `u16`; 0=NONE, letters use their ASCII codes, e.g. A=65). A chord
 * with [keyCode] 0 is empty.
 */
public data class CoreKeyChord(
    public val modifiers: Int = 0,
    public val keyCode: Int = 0,
)

/**
 * One key binding: [first] (plus [second] for two-chord sequences;
 * empty [second] means single-chord) resolves to [command], a core
 * built-in command id (0=NONE, 1=CURSOR_LEFT, …) or a host-defined id
 * above the built-in range, which comes back in
 * [CoreEditorActionResult.command].
 */
public data class CoreKeyBinding(
    public val first: CoreKeyChord,
    public val second: CoreKeyChord = CoreKeyChord(),
    public val command: Int,
)

/**
 * Encodes a `SetKeyMapPayload` (`List<KeyBinding>`, each
 * `KeyChord first, KeyChord second, u32 command`; a chord is
 * `u8 modifiers, u16 key_code`) for `editor_set_keymap`. An empty list
 * clears custom bindings. Widths are validated here because a
 * truncated modifier/key code would silently bind the wrong key.
 */
public fun encodeKeymap(bindings: List<CoreKeyBinding>): ByteArray {
    val writer = InteractionWriter()
    writer.u32(bindings.size)
    for (binding in bindings) {
        require(binding.first.keyCode != 0) { "Key binding first chord must not be empty: $binding" }
        require(binding.command >= 0) { "Key binding command must be non-negative: $binding" }
        writer.keyChord(binding.first)
        writer.keyChord(binding.second)
        writer.u32(binding.command)
    }
    return writer.toByteArray()
}

/** One atomic text edit: replace [range] with [newText] (empty deletes). */
public data class CoreTextEdit(
    public val range: CoreTextRange,
    public val newText: String,
)

/**
 * Encodes an `ApplyTextEditsPayload` (`List<TextEdit>`) for
 * `editor_apply_text_edits`: all edits apply as one undoable
 * operation, and the first edit determines the final cursor position,
 * so order is significant and preserved.
 */
public fun encodeTextEdits(edits: List<CoreTextEdit>): ByteArray {
    val writer = InteractionWriter()
    writer.u32(edits.size)
    for (edit in edits) {
        writer.textRange(edit.range)
        writer.string(edit.newText)
    }
    return writer.toByteArray()
}

/**
 * One linked-editing tab-stop group: every range in [ranges] is edited
 * together. [index] decides Tab order (0 = final cursor position,
 * 1+ = edit order); [defaultText] is the placeholder the ranges start
 * with.
 */
public data class CoreTabStopGroup(
    public val index: Int,
    public val ranges: List<CoreTextRange>,
    public val defaultText: String = "",
)

/**
 * Encodes a `StartLinkedEditingPayload` (`List<TabStopGroup>`, each
 * `u32 index, List<TextRange> ranges, U8String default_text`) for
 * `editor_start_linked_editing`.
 */
public fun encodeStartLinkedEditing(groups: List<CoreTabStopGroup>): ByteArray {
    val writer = InteractionWriter()
    writer.u32(groups.size)
    for (group in groups) {
        require(group.index >= 0) { "Tab stop index must be non-negative: $group" }
        writer.u32(group.index)
        writer.u32(group.ranges.size)
        for (range in group.ranges) writer.textRange(range)
        writer.string(group.defaultText)
    }
    return writer.toByteArray()
}

/**
 * Selection-handle hit area relative to the cursor bottom anchor. Only
 * hit geometry crosses to the core; drawing the handle stays host-side.
 */
public data class CoreHandleHitArea(
    public val left: Float,
    public val top: Float,
    public val right: Float,
    public val bottom: Float,
)

/** Start/end selection-handle hit areas; core defaults are mirrored in [Default]. */
public data class CoreHandleConfig(
    public val startHitArea: CoreHandleHitArea,
    public val endHitArea: CoreHandleHitArea,
) {
    public companion object {
        /** The core's built-in handle hit areas. */
        public val Default: CoreHandleConfig = CoreHandleConfig(
            startHitArea = CoreHandleHitArea(-32.1f, -8.0f, 8.0f, 32.1f),
            endHitArea = CoreHandleHitArea(-8.0f, -8.0f, 32.1f, 32.1f),
        )
    }
}

/** Encodes a `HandleConfig` payload (two `HandleHitArea`s) for `editor_set_handle_config`. */
public fun encodeHandleConfig(config: CoreHandleConfig): ByteArray {
    val writer = InteractionWriter()
    for (area in listOf(config.startHitArea, config.endHitArea)) {
        writer.f32(area.left)
        writer.f32(area.top)
        writer.f32(area.right)
        writer.f32(area.bottom)
    }
    return writer.toByteArray()
}

/**
 * One range-effect style. Colors are ARGB (`0` = transparent/none);
 * [underlineStyle] is 0=NONE, 1=SOLID, 2=DASHED, 3=WAVY.
 */
public data class CoreRangeEffectStyle(
    public val foregroundColor: Int = 0,
    public val backgroundColor: Int = 0,
    public val borderColor: Int = 0,
    public val underlineColor: Int = 0,
    public val underlineStyle: Int = 0,
)

/**
 * The 14 range-effect styles the core resolves into the render model,
 * in wire order. Every slot defaults to the empty style so hosts set
 * only the effects their theme defines.
 */
public data class CoreEditorRangeEffectStyles(
    public val selection: CoreRangeEffectStyle = CoreRangeEffectStyle(),
    public val searchMatch: CoreRangeEffectStyle = CoreRangeEffectStyle(),
    public val searchCurrent: CoreRangeEffectStyle = CoreRangeEffectStyle(),
    public val documentHighlightText: CoreRangeEffectStyle = CoreRangeEffectStyle(),
    public val documentHighlightRead: CoreRangeEffectStyle = CoreRangeEffectStyle(),
    public val documentHighlightWrite: CoreRangeEffectStyle = CoreRangeEffectStyle(),
    public val linkedEditingActive: CoreRangeEffectStyle = CoreRangeEffectStyle(),
    public val linkedEditingInactive: CoreRangeEffectStyle = CoreRangeEffectStyle(),
    public val imeComposition: CoreRangeEffectStyle = CoreRangeEffectStyle(),
    public val bracketMatch: CoreRangeEffectStyle = CoreRangeEffectStyle(),
    public val diagnosticError: CoreRangeEffectStyle = CoreRangeEffectStyle(),
    public val diagnosticWarning: CoreRangeEffectStyle = CoreRangeEffectStyle(),
    public val diagnosticInfo: CoreRangeEffectStyle = CoreRangeEffectStyle(),
    public val diagnosticHint: CoreRangeEffectStyle = CoreRangeEffectStyle(),
)

/**
 * Encodes an `EditorRangeEffectStyles` payload (14 `RangeEffectStyle`s
 * in [CoreEditorRangeEffectStyles] field order) for
 * `editor_set_editor_range_effect_styles`, so the render model carries
 * final colors and the renderer stays a dumb painter.
 */
public fun encodeRangeEffectStyles(styles: CoreEditorRangeEffectStyles): ByteArray {
    val writer = InteractionWriter()
    val ordered = listOf(
        styles.selection,
        styles.searchMatch,
        styles.searchCurrent,
        styles.documentHighlightText,
        styles.documentHighlightRead,
        styles.documentHighlightWrite,
        styles.linkedEditingActive,
        styles.linkedEditingInactive,
        styles.imeComposition,
        styles.bracketMatch,
        styles.diagnosticError,
        styles.diagnosticWarning,
        styles.diagnosticInfo,
        styles.diagnosticHint,
    )
    for (style in ordered) {
        writer.i32(style.foregroundColor)
        writer.i32(style.backgroundColor)
        writer.i32(style.borderColor)
        writer.i32(style.underlineColor)
        writer.i32(style.underlineStyle)
    }
    return writer.toByteArray()
}

/**
 * One document highlight (symbol occurrence) on [line], columns
 * [start]..[end] in UTF-16 units. [kind] is 0=TEXT, 1=READ, 2=WRITE,
 * matching language-server document highlights.
 */
public data class CoreDocumentHighlight(
    public val line: Int,
    public val start: Int,
    public val end: Int,
    public val kind: Int = 0,
)

/**
 * Encodes a `SetBatchLineDocumentHighlightsPayload`, grouping by line
 * in first-seen order like the other batch decoration encoders.
 * Setting a line replaces that line's previous highlights.
 */
public fun encodeBatchDocumentHighlights(highlights: List<CoreDocumentHighlight>): ByteArray {
    val writer = InteractionWriter()
    writer.batchByLine(highlights, { it.line }) { highlight ->
        documentHighlight(highlight)
    }
    return writer.toByteArray()
}

/**
 * Encodes a `SetLineDocumentHighlightsPayload` (`u32 line`,
 * `List<DocumentHighlight>`) for one [line]; every highlight must
 * belong to that line so a grouping mistake fails here, not silently
 * in the core.
 */
public fun encodeLineDocumentHighlights(
    line: Int,
    highlights: List<CoreDocumentHighlight>,
): ByteArray {
    val writer = InteractionWriter()
    writer.lineHeader(line)
    writer.u32(highlights.size)
    for (highlight in highlights) {
        require(highlight.line == line) {
            "Document highlight line ${highlight.line} does not match payload line $line: $highlight"
        }
        writer.documentHighlight(highlight)
    }
    return writer.toByteArray()
}

/** One indent guide: a vertical line from [start] to [end]. */
public data class CoreIndentGuide(
    public val start: CoreTextPosition,
    public val end: CoreTextPosition,
)

/** Encodes a `SetIndentGuidesPayload` (`List<IndentGuide>`) for `editor_set_indent_guides`. */
public fun encodeIndentGuides(guides: List<CoreIndentGuide>): ByteArray {
    val writer = InteractionWriter()
    writer.u32(guides.size)
    for (guide in guides) {
        writer.textPosition(guide.start)
        writer.textPosition(guide.end)
    }
    return writer.toByteArray()
}

/**
 * One bracket branch guide (switch-case / if-else tree links): a trunk
 * from [parent] to [end] with a horizontal branch to each of
 * [children].
 */
public data class CoreBracketGuide(
    public val parent: CoreTextPosition,
    public val end: CoreTextPosition,
    public val children: List<CoreTextPosition> = emptyList(),
)

/**
 * Encodes a `SetBracketGuidesPayload` (`List<BracketGuide>`, each
 * `TextPosition parent, TextPosition end, List<TextPosition> children`)
 * for `editor_set_bracket_guides`.
 */
public fun encodeBracketGuides(guides: List<CoreBracketGuide>): ByteArray {
    val writer = InteractionWriter()
    writer.u32(guides.size)
    for (guide in guides) {
        writer.textPosition(guide.parent)
        writer.textPosition(guide.end)
        writer.u32(guide.children.size)
        for (child in guide.children) writer.textPosition(child)
    }
    return writer.toByteArray()
}

/** One control-flow guide: a back-arrow from loop tail [end] to loop head [start]. */
public data class CoreFlowGuide(
    public val start: CoreTextPosition,
    public val end: CoreTextPosition,
)

/** Encodes a `SetFlowGuidesPayload` (`List<FlowGuide>`) for `editor_set_flow_guides`. */
public fun encodeFlowGuides(guides: List<CoreFlowGuide>): ByteArray {
    val writer = InteractionWriter()
    writer.u32(guides.size)
    for (guide in guides) {
        writer.textPosition(guide.start)
        writer.textPosition(guide.end)
    }
    return writer.toByteArray()
}

/**
 * One horizontal separator guide on [line]. [style] is 0=SINGLE,
 * 1=DOUBLE; [count] is the symbol count and [textEndColumn] where the
 * comment text ends and the separator starts drawing.
 */
public data class CoreSeparatorGuide(
    public val line: Int,
    public val style: Int = 0,
    public val count: Int,
    public val textEndColumn: Int,
)

/**
 * Encodes a `SetSeparatorGuidesPayload` (`List<SeparatorGuide>`, each
 * `i32 line, enum_i32 style, i32 count, u32 text_end_column`) for
 * `editor_set_separator_guides`.
 */
public fun encodeSeparatorGuides(guides: List<CoreSeparatorGuide>): ByteArray {
    val writer = InteractionWriter()
    writer.u32(guides.size)
    for (guide in guides) {
        require(guide.line >= 0 && guide.count >= 0 && guide.textEndColumn >= 0) {
            "Invalid separator guide: $guide"
        }
        writer.i32(guide.line)
        writer.i32(guide.style)
        writer.i32(guide.count)
        writer.u32(guide.textEndColumn)
    }
    return writer.toByteArray()
}

/**
 * Encodes a `SetLineSpansPayload` (`u32 line`, `enum_i32 layer`,
 * `List<StyleSpan>`) for one [line] on [layer], reusing the batch
 * item layout of [encodeBatchLayerSpans]. Every span must belong to
 * that line and layer. Setting replaces the line+layer's spans, so an
 * empty list clears them.
 */
public fun encodeLineSpans(line: Int, layer: SpanLayer, spans: List<LayerSpan>): ByteArray {
    val writer = InteractionWriter()
    writer.lineHeader(line)
    writer.i32(layer.ordinal)
    writer.u32(spans.size)
    for (span in spans) {
        require(span.line == line && span.layer == layer) {
            "Layer span does not match payload line $line / layer $layer: $span"
        }
        require(span.start >= 0 && span.end >= span.start && span.styleId >= 0) {
            "Invalid layer span: $span"
        }
        writer.u32(span.start)
        writer.u32(span.end - span.start)
        writer.u32(span.styleId)
    }
    return writer.toByteArray()
}

/**
 * Encodes a `SetLineInlayHintsPayload` for one [line], reusing the
 * batch item layout of [encodeBatchInlayHints] (including its
 * ICON-kind mapping). An empty list clears the line's hints.
 */
public fun encodeLineInlayHints(line: Int, hints: List<InlayHint>): ByteArray {
    val writer = InteractionWriter()
    writer.lineHeader(line)
    writer.u32(hints.size)
    for (hint in hints) {
        require(hint.line == line) {
            "Inlay hint line ${hint.line} does not match payload line $line: $hint"
        }
        writer.inlayHint(hint)
    }
    return writer.toByteArray()
}

/**
 * Encodes a `SetLinePhantomTextsPayload` for one [line], reusing the
 * batch item layout of [encodeBatchGhostText]. An empty list clears
 * the line's ghost text.
 */
public fun encodeLineGhostText(line: Int, ghosts: List<GhostText>): ByteArray {
    val writer = InteractionWriter()
    writer.lineHeader(line)
    writer.u32(ghosts.size)
    for (ghost in ghosts) {
        require(ghost.line == line) {
            "Ghost text line ${ghost.line} does not match payload line $line: $ghost"
        }
        require(ghost.col >= 0) { "Invalid ghost text: $ghost" }
        writer.u32(ghost.col)
        writer.string(ghost.text)
    }
    return writer.toByteArray()
}

/**
 * Encodes a `SetLineGutterIconsPayload` for one [line], reusing the
 * batch item layout of [encodeBatchGutterIcons]. An empty list clears
 * the line's icons.
 */
public fun encodeLineGutterIcons(line: Int, icons: List<GutterIcon>): ByteArray {
    val writer = InteractionWriter()
    writer.lineHeader(line)
    writer.u32(icons.size)
    for (icon in icons) {
        require(icon.line == line) {
            "Gutter icon line ${icon.line} does not match payload line $line: $icon"
        }
        writer.i32(icon.iconId)
    }
    return writer.toByteArray()
}

/**
 * Encodes a `SetLineCodeLensPayload` for one [line], reusing the batch
 * item layout of [encodeBatchCodeLens]: anchor column 0 and host
 * command-id strings mapped to stable indexes in first-seen order
 * within this payload. An empty list clears the line's items.
 */
public fun encodeLineCodeLens(line: Int, items: List<CodeLens>): ByteArray {
    val commandIds = LinkedHashMap<String, Int>()
    val writer = InteractionWriter()
    writer.lineHeader(line)
    writer.u32(items.size)
    for (item in items) {
        require(item.line == line) {
            "Code lens line ${item.line} does not match payload line $line: $item"
        }
        writer.i32(0)
        writer.i32(commandIds.getOrPut(item.commandId) { commandIds.size })
        writer.string(item.title)
    }
    return writer.toByteArray()
}

/**
 * Encodes a `SetLineLinksPayload` for one [line], reusing the batch
 * item layout of [encodeBatchLinks]. An empty list clears the line's
 * links.
 */
public fun encodeLineLinks(line: Int, links: List<EditorLink>): ByteArray {
    val writer = InteractionWriter()
    writer.lineHeader(line)
    writer.u32(links.size)
    for (link in links) {
        require(link.line == line) {
            "Editor link line ${link.line} does not match payload line $line: $link"
        }
        require(link.start >= 0 && link.end >= link.start) { "Invalid editor link: $link" }
        writer.u32(link.start)
        writer.u32(link.end - link.start)
        writer.string(link.target)
    }
    return writer.toByteArray()
}

/**
 * Encodes a `SetLineDiagnosticsPayload` for one [line], reusing the
 * batch item layout of [encodeBatchDiagnostics]. An empty list clears
 * the line's diagnostics.
 */
public fun encodeLineDiagnostics(line: Int, diagnostics: List<Diagnostic>): ByteArray {
    val writer = InteractionWriter()
    writer.lineHeader(line)
    writer.u32(diagnostics.size)
    for (diagnostic in diagnostics) {
        require(diagnostic.line == line) {
            "Diagnostic line ${diagnostic.line} does not match payload line $line: $diagnostic"
        }
        require(diagnostic.start >= 0 && diagnostic.end >= diagnostic.start) {
            "Invalid diagnostic: $diagnostic"
        }
        writer.u32(diagnostic.start)
        writer.u32(diagnostic.end - diagnostic.start)
        writer.i32(diagnostic.severity.ordinal)
    }
    return writer.toByteArray()
}

/**
 * One text-style registration: [styleId] resolves to ARGB
 * [color]/[backgroundColor] (background `0` = transparent) and
 * [fontStyle] bit flags (1=BOLD, 2=ITALIC, 4=STRIKETHROUGH).
 */
public data class CoreBatchTextStyle(
    public val styleId: Int,
    public val color: Int,
    public val backgroundColor: Int = 0,
    public val fontStyle: Int = 0,
)

/**
 * Encodes a `RegisterBatchTextStylesPayload` (`u32 entry_count`, then
 * per entry `u32 style_id, TextStyle style`) for
 * `editor_register_batch_text_styles`. Order is preserved; registering
 * an id again replaces its style, so duplicates are allowed and the
 * last one wins in the core.
 */
public fun encodeBatchTextStyles(styles: List<CoreBatchTextStyle>): ByteArray {
    val writer = InteractionWriter()
    writer.u32(styles.size)
    for (style in styles) {
        require(style.styleId >= 0) { "Style id must be non-negative: $style" }
        writer.u32(style.styleId)
        writer.i32(style.color)
        writer.i32(style.backgroundColor)
        writer.i32(style.fontStyle)
    }
    return writer.toByteArray()
}

/** One bracket/auto-closing pair as Unicode code points, e.g. `'('`/`')'`. */
public data class CoreCharPair(
    public val openCodePoint: Int,
    public val closeCodePoint: Int,
)

/**
 * Encodes bracket/auto-closing [pairs] as little-endian `u32` count,
 * then every open code point, then every close code point — the
 * payload shape the native session shims decode into the two raw
 * `uint32_t` arrays the C API takes (`editor_set_bracket_pairs` /
 * `editor_set_auto_closing_pairs`). An empty list encodes to a zero
 * count, which disables auto-closing.
 */
public fun encodeCharPairs(pairs: List<CoreCharPair>): ByteArray {
    val writer = InteractionWriter()
    writer.u32(pairs.size)
    for (pair in pairs) {
        require(pair.openCodePoint in 1..0x10FFFF && pair.openCodePoint !in 0xD800..0xDFFF) {
            "Char pair code point must be a non-zero Unicode scalar value: $pair"
        }
        writer.u32(pair.openCodePoint)
    }
    for (pair in pairs) {
        require(pair.closeCodePoint in 1..0x10FFFF && pair.closeCodePoint !in 0xD800..0xDFFF) {
            "Char pair code point must be a non-zero Unicode scalar value: $pair"
        }
        writer.u32(pair.closeCodePoint)
    }
    return writer.toByteArray()
}

private class InteractionReader(private val bytes: ByteArray) {
    private var pos: Int = 0

    val remaining: Int get() = bytes.size - pos

    fun requireExhausted(payloadName: String) {
        require(remaining == 0) { "$payloadName payload has $remaining trailing byte(s)" }
    }

    fun i32(): Int {
        require(remaining >= 4) { "Truncated interaction payload at offset $pos" }
        val value = (bytes[pos].toInt() and 0xFF) or
            ((bytes[pos + 1].toInt() and 0xFF) shl 8) or
            ((bytes[pos + 2].toInt() and 0xFF) shl 16) or
            ((bytes[pos + 3].toInt() and 0xFF) shl 24)
        pos += 4
        return value
    }

    fun f32(): Float = Float.fromBits(i32())

    fun i64(): Long {
        val low = i32().toLong() and 0xFFFFFFFFL
        val high = i32().toLong()
        return (high shl 32) or low
    }

    fun bool(): Boolean = i32() != 0

    fun string(): String {
        val length = i32()
        require(length >= 0 && length <= remaining) {
            "Invalid string length $length at offset ${pos - 4}"
        }
        val text = bytes.decodeToString(pos, pos + length)
        pos += length
        return text
    }

    fun <T> list(readItem: InteractionReader.() -> T): List<T> {
        val count = i32()
        // Every item occupies at least one byte on the wire, so a larger
        // count than the remaining payload can only be corruption.
        require(count >= 0 && count <= remaining) {
            "Invalid list count $count at offset ${pos - 4}"
        }
        return List(count) { readItem() }
    }

    fun textPosition(): CoreTextPosition = CoreTextPosition(i32(), i32())

    fun textRange(): CoreTextRange = CoreTextRange(textPosition(), textPosition())

    fun imeOffsetRange(): CoreImeOffsetRange = CoreImeOffsetRange(
        coordinateSpace = i32(),
        startUtf16 = i64(),
        endUtf16 = i64(),
    )

    fun imeSelection(): CoreImeSelection = CoreImeSelection(
        coordinateSpace = i32(),
        anchorUtf16 = i64(),
        activeUtf16 = i64(),
        affinity = i32(),
    )

    fun imeState(): CoreImeState = CoreImeState(
        resultCode = i32(),
        sessionId = i64(),
        stateRevision = i64(),
        selection = imeSelection(),
        compositionRange = imeOffsetRange(),
    )
}

private class InteractionWriter {
    private var buffer: ByteArray = ByteArray(64)
    private var size: Int = 0

    fun u8(value: Int) {
        ensure(1)
        buffer[size++] = value.toByte()
    }

    fun u16(value: Int) {
        ensure(2)
        buffer[size++] = value.toByte()
        buffer[size++] = (value ushr 8).toByte()
    }

    fun u32(value: Int) {
        ensure(4)
        buffer[size++] = value.toByte()
        buffer[size++] = (value ushr 8).toByte()
        buffer[size++] = (value ushr 16).toByte()
        buffer[size++] = (value ushr 24).toByte()
    }

    fun i32(value: Int): Unit = u32(value)

    fun i64(value: Long) {
        u32(value.toInt())
        u32((value ushr 32).toInt())
    }

    fun f32(value: Float): Unit = i32(value.toRawBits())

    /** `U8String`: u32 byte length + UTF-8 bytes. */
    fun string(text: String) {
        val utf8 = text.encodeToByteArray()
        u32(utf8.size)
        ensure(utf8.size)
        utf8.copyInto(buffer, size)
        size += utf8.size
    }

    /** Validates and writes one `TextPosition` (`i32 line, i32 column`). */
    fun textPosition(position: CoreTextPosition) {
        require(position.line >= 0 && position.column >= 0) {
            "Text position must be non-negative: $position"
        }
        i32(position.line)
        i32(position.column)
    }

    /** Validates and writes one `TextRange` (start, then end). */
    fun textRange(range: CoreTextRange) {
        require(
            range.end.line > range.start.line ||
                (range.end.line == range.start.line && range.end.column >= range.start.column),
        ) { "Text range end must not precede its start: $range" }
        textPosition(range.start)
        textPosition(range.end)
    }

    fun imeOffsetRange(range: CoreImeOffsetRange) {
        i32(range.coordinateSpace)
        i64(range.startUtf16)
        i64(range.endUtf16)
    }

    fun imeSelection(selection: CoreImeSelection) {
        i32(selection.coordinateSpace)
        i64(selection.anchorUtf16)
        i64(selection.activeUtf16)
        i32(selection.affinity)
    }

    /** Writes one `KeyChord` (`u8 modifiers, u16 key_code`), validating both widths. */
    fun keyChord(chord: CoreKeyChord) {
        require(chord.modifiers in 0..0xFF) { "Key chord modifiers must fit u8: $chord" }
        require(chord.keyCode in 0..0xFFFF) { "Key chord key code must fit u16: $chord" }
        u8(chord.modifiers)
        u16(chord.keyCode)
    }

    /** Writes the `u32 line` header shared by single-line decoration payloads. */
    fun lineHeader(line: Int) {
        require(line >= 0) { "Decoration line must be non-negative, was $line" }
        u32(line)
    }

    /** Writes one `DocumentHighlight` item (`u32 column, u32 length, enum_i32 kind`). */
    fun documentHighlight(highlight: CoreDocumentHighlight) {
        require(highlight.line >= 0 && highlight.start >= 0 && highlight.end >= highlight.start) {
            "Invalid document highlight: $highlight"
        }
        u32(highlight.start)
        u32(highlight.end - highlight.start)
        i32(highlight.kind)
    }

    /**
     * Writes one `InlayHint` item with the same mapping as
     * [encodeBatchInlayHints]: core type 0=TEXT / 1=ICON, int_value 0.
     */
    fun inlayHint(hint: InlayHint) {
        require(hint.line >= 0 && hint.col >= 0) { "Invalid inlay hint: $hint" }
        i32(if (hint.kind == InlayKind.ICON) 1 else 0)
        u32(hint.col)
        i32(0)
        string(hint.text)
    }

    /**
     * Batch decoration shape shared by every family:
     * `u32 entry_count`, then per entry `u32 line, List<Item>`.
     * Entries are grouped by line in first-seen order.
     */
    fun <T> batchByLine(items: List<T>, lineOf: (T) -> Int, writeItem: InteractionWriter.(T) -> Unit) {
        val byLine = LinkedHashMap<Int, MutableList<T>>()
        for (item in items) byLine.getOrPut(lineOf(item)) { mutableListOf() }.add(item)
        u32(byLine.size)
        for ((line, lineItems) in byLine) {
            require(line >= 0) { "Decoration line must be non-negative, was $line" }
            u32(line)
            u32(lineItems.size)
            for (item in lineItems) writeItem(item)
        }
    }

    fun toByteArray(): ByteArray = buffer.copyOf(size)

    private fun ensure(extra: Int) {
        if (size + extra > buffer.size) {
            buffer = buffer.copyOf(maxOf(buffer.size * 2, size + extra))
        }
    }
}

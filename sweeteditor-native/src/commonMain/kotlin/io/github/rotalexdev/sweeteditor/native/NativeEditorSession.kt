package io.github.rotalexdev.sweeteditor.native

import io.github.rotalexdev.sweeteditor.core.CoreDocumentHighlight
import io.github.rotalexdev.sweeteditor.core.CoreRenderModel
import io.github.rotalexdev.sweeteditor.core.CoreSearchState
import io.github.rotalexdev.sweeteditor.core.EditorDecorations
import io.github.rotalexdev.sweeteditor.core.EditorDiff
import io.github.rotalexdev.sweeteditor.core.EditorOptions
import io.github.rotalexdev.sweeteditor.core.SpanLayer
import io.github.rotalexdev.sweeteditor.core.decodeCoreRenderModel
import io.github.rotalexdev.sweeteditor.core.decodeCoreSearchState
import io.github.rotalexdev.sweeteditor.core.encodeBatchCodeLens
import io.github.rotalexdev.sweeteditor.core.encodeBatchDocumentHighlights
import io.github.rotalexdev.sweeteditor.core.encodeBatchDiagnostics
import io.github.rotalexdev.sweeteditor.core.encodeBatchGhostText
import io.github.rotalexdev.sweeteditor.core.encodeBatchGutterIcons
import io.github.rotalexdev.sweeteditor.core.encodeBatchInlayHints
import io.github.rotalexdev.sweeteditor.core.encodeBatchLayerSpans
import io.github.rotalexdev.sweeteditor.core.encodeBatchDiffLineSpans
import io.github.rotalexdev.sweeteditor.core.encodeBatchLinks
import io.github.rotalexdev.sweeteditor.core.encodeDiffChanges
import io.github.rotalexdev.sweeteditor.core.encodeScrollbarConfig
import io.github.rotalexdev.sweeteditor.core.encodeSearchRequest
import io.github.rotalexdev.sweeteditor.core.encodeU8StringPayload

/**
 * Text measurement injected into the MIT native core at session creation.
 *
 * Why this seam exists: the core owns layout, so it must measure with the
 * exact font the host draws with; any other metrics would misplace every
 * run. Implementations must be cheap (the core calls per run/segment,
 * synchronously from inside session calls, on the calling thread), must not
 * call back into the same session, and must stay valid until the session is
 * closed. Widths are in the same unit as the viewport passed to
 * [NativeEditorSession.setViewport] (pixels for Compose hosts).
 */
public interface NativeTextMeasurer {
    /**
     * Width of [text] drawn with [fontStyle] bit flags
     * (0 = normal, 1 = bold, 2 = italic, 4 = strikethrough).
     */
    public fun measureTextWidth(text: String, fontStyle: Int): Float

    /** Width of an inlay-hint label; typically the italic text width. */
    public fun measureInlayHintWidth(text: String): Float

    /** Width reserved for the gutter/inlay icon with id [iconId]. */
    public fun measureIconWidth(iconId: Int): Float

    /**
     * Font metrics as `floatArrayOf(ascent, descent)`: ascent is normally
     * negative (above the baseline), descent positive (below it).
     */
    public fun fontMetrics(): FloatArray
}

/**
 * One live editor backed by the real MIT native core
 * (FinalScave/SweetEditor, submodule `external/SweetEditor`), created by
 * [createNativeEditorSession].
 *
 * The core owns the document, cursor/selection, undo stack, folding and
 * layout; this interface is a thin, synchronous facade over its C API.
 * Lines and columns are 0-based and columns are UTF-16 code-unit offsets,
 * matching Kotlin [String] indexing.
 *
 * Threading: the core documents no thread-safety guarantee, so confine a
 * session to one thread (the UI thread for Compose hosts). The
 * [NativeTextMeasurer] callbacks fire synchronously on that same thread.
 *
 * Lifecycle: [close] frees the native editor and document and releases the
 * measurer; it is idempotent. After close, getters return empty/zero/null
 * and mutating calls are no-ops instead of crashing.
 */
public interface NativeEditorSession : AutoCloseable {
    /** Current document text as held by the native core. */
    public val text: String

    /** 0-based cursor line. */
    public val cursorLine: Int

    /** 0-based cursor column, in UTF-16 code units. */
    public val cursorColumn: Int

    /**
     * Selection as `[startLine, startColumn, endLine, endColumn]`
     * (0-based, UTF-16 columns), or null when there is no selection.
     */
    public val selection: IntArray?

    /** Sets the viewport size the core lays out and clips against. */
    public fun setViewport(width: Int, height: Int)

    /** Read-only sessions reject text mutation but keep selection/folding. */
    public fun setReadOnly(readOnly: Boolean)

    /** Inserts [text] at the cursor, replacing any selection. */
    public fun insertText(text: String)

    /** Deletes the selection, or the character before the cursor. */
    public fun backspace()

    /** Deletes the selection, or the character after the cursor. */
    public fun deleteForward()

    /** Undoes the last edit, if any. */
    public fun undo()

    /** Redoes the last undone edit, if any. */
    public fun redo()

    /** Selects the whole document. */
    public fun selectAll()

    /** Moves the cursor to ([line], [column]) and clears the selection. */
    public fun setCursor(line: Int, column: Int)

    /** Sets the selection from ([startLine], [startColumn]) to ([endLine], [endColumn]). */
    public fun setSelection(startLine: Int, startColumn: Int, endLine: Int, endColumn: Int)

    /**
     * Moves the cursor one step: [direction] 0 = left, 1 = right,
     * 2 = up, 3 = down. With [extendSelection] the selection grows from
     * its anchor instead of collapsing.
     */
    public fun moveCursor(direction: Int, extendSelection: Boolean)

    /**
     * Applies a `SetBatchLineSpansPayload` (CoreProtocol bytes, see
     * `encodeBatchLineSpans` in sweeteditor-core) on the syntax layer.
     */
    public fun setBatchLineSpans(payload: ByteArray)

    /**
     * Registers the style spans refer to by [id]: ARGB [color], ARGB
     * [backgroundColor] (0 = transparent) and [fontStyle] bit flags
     * (0 = normal, 1 = bold, 2 = italic, 4 = strikethrough).
     */
    public fun registerTextStyle(id: Int, color: Int, backgroundColor: Int, fontStyle: Int)

    /**
     * Applies a `SetFoldRegionsPayload` (CoreProtocol bytes, see
     * `encodeFoldRegions` in sweeteditor-core).
     */
    public fun setFoldRegions(payload: ByteArray)

    /** Toggles the fold region starting at [line], if one exists there. */
    public fun toggleFold(line: Int)

    /**
     * Applies one decoration family batch (CoreProtocol payload from
     * the `encodeBatch*` functions in sweeteditor-core), or clears the
     * whole family when [payload] is null. Prefer [applyDecorations]
     * unless driving one family directly.
     */
    public fun setDecorationBatch(kind: DecorationBatchKind, payload: ByteArray?)

    /** Reserves gutter width for [count] icons per line (0 = none). */
    public fun setMaxGutterIcons(count: Int)

    /** Clears every decoration family in the core, spans and diff included. */
    public fun clearAllDecorations()

    /**
     * Applies one integer-valued editor option. Prefer [applyOptions]
     * unless driving one option directly; the value encoding per kind
     * is documented on [EditorOptionKind].
     */
    public fun setEditorOption(kind: EditorOptionKind, value: Int)

    /** Applies a `ScrollbarConfig` payload (see `encodeScrollbarConfig`). */
    public fun setScrollbarConfig(payload: ByteArray)

    /** Applies an `EditorRenderColors` payload (see `encodeEditorRenderColors`). */
    public fun setRenderColors(payload: ByteArray)

    /**
     * Low-level search dispatch; prefer the typed search methods
     * below. [payload] is a `SearchRequest` for
     * [SearchActionKind.SEARCH], a bare `U8String` for replacements,
     * and null for navigation/clear.
     */
    public fun searchAction(kind: SearchActionKind, payload: ByteArray?)

    /** Raw `SearchState` payload, or null when closed. */
    public fun searchStatePayload(): ByteArray?

    /**
     * Low-level integer-argument command dispatch; prefer the typed
     * extension functions in `NativeEditorCommands.kt`. Returns the
     * core `EditorActionResult` payload, or null when closed or when
     * the core rejects the call. Argument meaning per kind is
     * documented on [EditorCommandKind]; unused arguments are ignored.
     */
    public fun editorCommand(
        kind: EditorCommandKind,
        a: Int = 0,
        b: Int = 0,
        c: Int = 0,
        d: Int = 0,
    ): ByteArray?

    /**
     * Low-level float-argument command dispatch ([EditorFloatCommandKind]);
     * returns the `EditorActionResult` payload or null when closed.
     */
    public fun editorFloatCommand(
        kind: EditorFloatCommandKind,
        x: Float,
        y: Float = 0f,
    ): ByteArray?

    /**
     * Low-level CoreProtocol-payload command dispatch
     * ([EditorPayloadCommandKind]); returns the `EditorActionResult`
     * payload or null when closed/rejected. A null [payload] sends an
     * empty payload, except for the bracket-pair kinds where it means
     * an empty pair list (see [encodeCodePointPairsPayload]).
     */
    public fun editorPayloadCommand(
        kind: EditorPayloadCommandKind,
        payload: ByteArray?,
    ): ByteArray?

    /**
     * Low-level text-argument command dispatch
     * ([EditorTextCommandKind]); returns the `EditorActionResult`
     * payload or null when closed/rejected. [text] may be null only
     * for [EditorTextCommandKind.HANDLE_KEY_EVENT] (special keys).
     */
    public fun editorTextCommand(
        kind: EditorTextCommandKind,
        text: String?,
        a: Int = 0,
        b: Int = 0,
        c: Int = 0,
        d: Int = 0,
    ): ByteArray?

    /**
     * Integer query dispatch ([EditorQueryKind]); kinds that are not
     * integer queries, and closed sessions, return 0.
     */
    public fun editorQueryInt(kind: EditorQueryKind, a: Int = 0, b: Int = 0): Int

    /**
     * Text query dispatch ([EditorQueryKind]); kinds that are not
     * text queries, and closed sessions, return null. An empty string
     * is a real core answer (for example no link at the position).
     */
    public fun editorQueryText(kind: EditorQueryKind, a: Int = 0, b: Int = 0): String?

    /**
     * Payload query dispatch ([EditorQueryKind]); kinds that are not
     * payload queries, and closed sessions, return null. Arguments
     * are [Long] because IME session ids and UTF-16 offsets are
     * 64-bit in the core; on JS/Wasm they cross `ccall` as 32-bit
     * numbers, so ids/offsets beyond 2^31 are not representable there.
     */
    public fun editorQueryPayload(
        kind: EditorQueryKind,
        a: Long = 0,
        b: Long = 0,
        c: Long = 0,
        d: Long = 0,
    ): ByteArray?

    /**
     * Float-array query dispatch ([EditorQueryKind], rect queries
     * return `[x, y, height]`); other kinds and closed sessions
     * return null.
     */
    public fun editorQueryFloats(kind: EditorQueryKind, a: Int = 0, b: Int = 0): FloatArray?

    /**
     * Int-array query dispatch ([EditorQueryKind], range queries
     * return `[startLine, startColumn, endLine, endColumn]`, the
     * visible-line range returns `[startLine, endLine]`); other
     * kinds and closed sessions return null.
     */
    public fun editorQueryInts(kind: EditorQueryKind, a: Int = 0, b: Int = 0): IntArray?

    /** Starts/replaces core search; matches highlight in the render model. */
    public fun search(
        pattern: String,
        caseSensitive: Boolean = true,
        wholeWord: Boolean = false,
        useRegex: Boolean = false,
    ) {
        searchAction(
            SearchActionKind.SEARCH,
            encodeSearchRequest(pattern, caseSensitive, wholeWord, useRegex),
        )
    }

    /** Moves to the next search match (wraps per the search options). */
    public fun findNextSearchMatch() {
        searchAction(SearchActionKind.FIND_NEXT, null)
    }

    /** Moves to the previous search match. */
    public fun findPreviousSearchMatch() {
        searchAction(SearchActionKind.FIND_PREVIOUS, null)
    }

    /** Replaces the current search match with [replacement]. */
    public fun replaceCurrentSearchMatch(replacement: String) {
        searchAction(SearchActionKind.REPLACE_CURRENT, encodeU8StringPayload(replacement))
    }

    /** Replaces every current search match with [replacement]. */
    public fun replaceAllSearchMatches(replacement: String) {
        searchAction(SearchActionKind.REPLACE_ALL, encodeU8StringPayload(replacement))
    }

    /** Clears search state, highlights and the search-owned selection. */
    public fun clearSearch() {
        searchAction(SearchActionKind.CLEAR, null)
    }

    /** Latest core search state, or null when closed/undecodable. */
    public fun searchState(): CoreSearchState? {
        val bytes = searchStatePayload() ?: return null
        if (bytes.isEmpty()) return null
        return try {
            decodeCoreSearchState(bytes)
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    /**
     * Builds and decodes one frame from the core, or null when the session
     * is closed or the payload cannot be decoded. Call [setViewport] (and
     * apply spans/folds) first; geometry is final, a renderer only draws.
     */
    public fun renderModel(): CoreRenderModel?

    /** Frees the native editor/document and releases the measurer. Idempotent. */
    override fun close()
}

/** Core search operations dispatched by [NativeEditorSession.searchAction];
 * ordinals are the core's wire values, so never reorder. */
public enum class SearchActionKind {
    SEARCH,
    FIND_NEXT,
    FIND_PREVIOUS,
    REPLACE_CURRENT,
    REPLACE_ALL,
    CLEAR,
}

/**
 * Decoration families the core accepts as batch payloads.
 *
 * Ordinals are wire values for the JNI shim: append new families,
 * never reorder. [DIFF_CHANGES] takes a `SetDiffChangesPayload`
 * (`encodeDiffChanges`); a null payload clears all diff state,
 * removed-line spans included. [DIFF_SPANS] takes a
 * `SetBatchDiffLineSpansPayload` (`encodeBatchDiffLineSpans`, layer
 * in the payload header) and must be sent after the changes it
 * belongs to, because replacing the changes drops every diff span in
 * the core. The core has no clear-diff-spans-only entry point, so a
 * null [DIFF_SPANS] payload is a documented no-op: clear spans by
 * re-sending the changes or clearing the whole diff. Prefer
 * [setDiff] over driving these two kinds directly.
 */
public enum class DecorationBatchKind {
    INLAY_HINTS,
    PHANTOM_TEXTS,
    GUTTER_ICONS,
    CODE_LENS,
    LINKS,
    DIAGNOSTICS,
    SPANS_SYNTAX,
    SPANS_SEMANTIC,
    SPANS_OVERLAY,
    DIFF_CHANGES,
    DIFF_SPANS,
}

/**
 * Integer-valued editor options with a live core setter. Values are
 * the core's enum ordinals / plain ints: wrap 0=NONE 1=CHAR_BREAK
 * 2=WORD_BREAK, fold arrows 0=AUTO 1=ALWAYS 2=HIDDEN, whitespace
 * 0=NONE 1=BOUNDARY 2=SELECTION 3=TRAILING 4=ALL, auto-indent
 * 0=NONE 1=KEEP_INDENT, current line 0=BACKGROUND 1=BORDER 2=NONE,
 * booleans as 0/1, tab size as spaces per stop. Prefer [applyOptions]
 * with typed [EditorOptions] fields over driving kinds directly.
 * Ordinals are the core's wire values, so never reorder.
 */
public enum class EditorOptionKind {
    WRAP_MODE,
    TAB_SIZE,
    FOLD_ARROW_MODE,
    RENDER_WHITESPACE,
    RENDER_LINE_BREAKS,
    GUTTER_STICKY,
    GUTTER_VISIBLE,
    AUTO_INDENT,
    INSERT_SPACES,

    // Appended after INSERT_SPACES; ordinals are wire values.
    // Current-line render mode: 0=BACKGROUND, 1=BORDER, 2=NONE.
    CURRENT_LINE_MODE,

    // Gutter split line: 0=hide, non-zero=show.
    SHOW_SPLIT_LINE,

    // Backspace unindent: 0=disabled, non-zero=enabled.
    BACKSPACE_UNINDENT,
}

/**
 * Integer-argument editor commands dispatched by
 * [NativeEditorSession.editorCommand]. Ordinals are wire values for
 * the platform shims: append new commands, never reorder. Lines and
 * columns are 0-based; negative values are clamped to 0 by the shims.
 * Every command returns the core `EditorActionResult` payload.
 */
public enum class EditorCommandKind {
    /** a=line, b=behavior (0=GOTO_TOP, 1=GOTO_CENTER, 2=GOTO_BOTTOM). */
    SCROLL_TO_LINE,

    /** a=line, b=column; scrolls and positions the cursor. */
    GOTO_POSITION,

    /** Scrolls just enough to keep the cursor visible. */
    ENSURE_CURSOR_VISIBLE,

    /** Advances core animations; schedule from the result flags. */
    TICK_ANIMATIONS,

    /** a=modifier flags (SHIFT=1, CTRL=2, ALT=4, META=8). */
    UPDATE_POINTER_MODIFIERS,

    /** a=line; folds the region containing it. */
    FOLD_AT,

    /** a=line; unfolds the region containing it. */
    UNFOLD_AT,

    /** Folds every fold region. */
    FOLD_ALL,

    /** Unfolds every fold region. */
    UNFOLD_ALL,

    /** Moves the current/selected lines up by one. */
    MOVE_LINE_UP,

    /** Moves the current/selected lines down by one. */
    MOVE_LINE_DOWN,

    /** Copies the current/selected lines upward. */
    COPY_LINE_UP,

    /** Copies the current/selected lines downward. */
    COPY_LINE_DOWN,

    /** Deletes the current/selected lines. */
    DELETE_LINE,

    /** Inserts an empty line above the current line. */
    INSERT_LINE_ABOVE,

    /** Inserts an empty line below the current line. */
    INSERT_LINE_BELOW,

    /** a=extendSelection (0/1). */
    MOVE_CURSOR_TO_LINE_START,

    /** a=extendSelection (0/1). */
    MOVE_CURSOR_TO_LINE_END,

    /** Clears all highlight spans in every layer. */
    CLEAR_HIGHLIGHTS,

    /** Clears all document-highlight ranges. */
    CLEAR_DOCUMENT_HIGHLIGHTS,

    /** Clears indent/bracket/flow/separator guides. */
    CLEAR_GUIDES,

    /** Clears the externally set bracket match. */
    CLEAR_MATCHED_BRACKETS,

    /** a=line, b=layer (0=SYNTAX, 1=SEMANTIC, 2=OVERLAY). */
    CLEAR_LINE_SPANS,

    /** Notifies the core that font metrics changed. */
    ON_FONT_METRICS_CHANGED,

    /** Linked editing: jump to the next tab stop. */
    LINKED_EDITING_NEXT,

    /** Linked editing: jump to the previous tab stop. */
    LINKED_EDITING_PREV,

    /** Cancels linked editing mode. */
    CANCEL_LINKED_EDITING,

    /** a=startLine, b=startColumn, c=endLine, d=endColumn. */
    DELETE_TEXT,

    /** a=openLine, b=openColumn, c=closeLine, d=closeColumn. */
    SET_MATCHED_BRACKETS,

    /** a=layer (0=SYNTAX, 1=SEMANTIC, 2=OVERLAY). */
    CLEAR_HIGHLIGHTS_LAYER,
}

/**
 * Float-argument editor commands dispatched by
 * [NativeEditorSession.editorFloatCommand]. Ordinals are wire
 * values: append only, never reorder.
 */
public enum class EditorFloatCommandKind {
    /** x=scrollX, y=scrollY (clamped by the core). */
    SET_SCROLL,

    /** x=scale factor (1.0 = 100%). */
    SET_SCALE,

    /** x=extra spacing px (add), y=multiplier (mult). */
    SET_LINE_SPACING,

    /** x=padding px between gutter split and text start. */
    SET_CONTENT_START_PADDING,
}

/**
 * CoreProtocol-payload editor commands dispatched by
 * [NativeEditorSession.editorPayloadCommand]. Ordinals are wire
 * values: append only, never reorder. Payload layouts are the
 * core's `Set*Payload`/`GestureEvent`/etc. encodings documented in
 * `c_api.h`; the two pair kinds instead take
 * [encodeCodePointPairsPayload] bytes, decoded by each shim into
 * the core's parallel UTF-32 arrays.
 */
public enum class EditorPayloadCommandKind {
    /** `GestureEvent` payload. */
    HANDLE_GESTURE_EVENT,

    /** `SetKeyMapPayload`. */
    SET_KEYMAP,

    /** `ApplyTextEditsPayload` (one undoable operation). */
    APPLY_TEXT_EDITS,

    /** `StartLinkedEditingPayload`. */
    START_LINKED_EDITING,

    /** IME command batch payload. */
    IME_APPLY_COMMANDS,

    /** IME text-update batch payload. */
    IME_APPLY_TEXT_UPDATES,

    /** `HandleConfig` payload (selection-handle hit areas). */
    SET_HANDLE_CONFIG,

    /** `EditorRangeEffectStyles` payload. */
    SET_RANGE_EFFECT_STYLES,

    /** `SetIndentGuidesPayload`. */
    SET_INDENT_GUIDES,

    /** `SetBracketGuidesPayload`. */
    SET_BRACKET_GUIDES,

    /** `SetFlowGuidesPayload`. */
    SET_FLOW_GUIDES,

    /** `SetSeparatorGuidesPayload`. */
    SET_SEPARATOR_GUIDES,

    /** `SetBatchLineDocumentHighlightsPayload`. */
    SET_BATCH_DOCUMENT_HIGHLIGHTS,

    /** `SetLineDocumentHighlightsPayload` (one line). */
    SET_LINE_DOCUMENT_HIGHLIGHTS,

    /** `SetLineSpansPayload` (one line, layer in payload). */
    SET_LINE_SPANS,

    /** `SetLineInlayHintsPayload` (one line). */
    SET_LINE_INLAY_HINTS,

    /** `SetLinePhantomTextsPayload` (one line). */
    SET_LINE_PHANTOM_TEXTS,

    /** `SetLineGutterIconsPayload` (one line). */
    SET_LINE_GUTTER_ICONS,

    /** `SetLineCodeLensPayload` (one line). */
    SET_LINE_CODELENS,

    /** `SetLineLinksPayload` (one line). */
    SET_LINE_LINKS,

    /** `SetLineDiagnosticsPayload` (one line). */
    SET_LINE_DIAGNOSTICS,

    /** `RegisterBatchTextStylesPayload`. */
    REGISTER_BATCH_TEXT_STYLES,

    /** Bracket pairs, [encodeCodePointPairsPayload] bytes. */
    SET_BRACKET_PAIRS,

    /** Auto-closing pairs, [encodeCodePointPairsPayload] bytes; empty disables. */
    SET_AUTO_CLOSING_PAIRS,
}

/**
 * Text-argument editor commands dispatched by
 * [NativeEditorSession.editorTextCommand]. Ordinals are wire
 * values: append only, never reorder.
 */
public enum class EditorTextCommandKind {
    /** a=startLine, b=startColumn, c=endLine, d=endColumn, text=replacement. */
    REPLACE_TEXT,

    /** text=VSCode snippet template; enters linked editing. */
    INSERT_SNIPPET,

    /** text=original document text to diff against. */
    COMPUTE_DIFF,

    /** a=keyCode, b=modifier flags, text=input text or null for special keys. */
    HANDLE_KEY_EVENT,
}

/**
 * Editor queries dispatched by the `editorQuery*` primitives. One
 * enum serves all five query shapes; each kind is valid for exactly
 * one of them (noted per entry) and the others return 0/null.
 * Ordinals are wire values: append only, never reorder.
 */
public enum class EditorQueryKind {
    /** Int: 1 when undo is available. */
    CAN_UNDO,

    /** Int: 1 when redo is available. */
    CAN_REDO,

    /** Int: 1 when read-only. */
    IS_READ_ONLY,

    /** Int: 0=NONE, 1=KEEP_INDENT. */
    AUTO_INDENT_MODE,

    /** Int: a=line; 1 when visible (not hidden by folding). */
    IS_LINE_VISIBLE,

    /** Int: 1 when linked editing is active. */
    IS_IN_LINKED_EDITING,

    /** Int: total document line count. */
    DOCUMENT_LINE_COUNT,

    /** Text: selected text (empty when no selection). */
    SELECTED_TEXT,

    /** Text: word at cursor (empty when not on a word). */
    WORD_AT_CURSOR,

    /** Text: a=line, b=column; link target or empty string. */
    LINK_TARGET_AT,

    /** Text: a=line; that document line's text. */
    DOCUMENT_LINE_TEXT,

    /** Payload: `LayoutMetrics` CoreProtocol bytes. */
    LAYOUT_METRICS,

    /** Payload: `ScrollMetrics` CoreProtocol bytes. */
    SCROLL_METRICS,

    /** Payload: a=IME mutation model; returns `ImeState` bytes. */
    IME_BEGIN_SESSION,

    /** Payload: a=IME session id; ends the session (Finish). */
    IME_END_SESSION,

    /** Payload: a=IME session id; returns `ImeState` bytes. */
    IME_STATE,

    /** Payload: a=session id, b=source, c=startUtf16, d=lengthUtf16. */
    IME_CONTEXT,

    /** Ints: `[firstVisibleLine, lastVisibleLine]` (end -1 when empty). */
    VISIBLE_LINE_RANGE,

    /** Ints: `[startLine, startColumn, endLine, endColumn]` of the word at cursor. */
    WORD_RANGE_AT_CURSOR,

    /** Floats: `[x, y, height]` of the cursor rect in viewport coordinates. */
    CURSOR_RECT,

    /** Floats: a=line, b=column; `[x, y, height]` of that position. */
    POSITION_RECT,
}

/**
 * Forwards [diff] to the core: the changes first, then the
 * removed-line spans per layer (the core drops diff spans whenever
 * changes are replaced, so this order is load-bearing). An empty
 * diff clears all diff state.
 *
 * Added-line intra-line spans are not sent here: added lines are
 * document lines, so they ride the normal span batches, whose
 * wholesale owner is [applyDecorations] (it merges them into the
 * overlay batch). Calling [setDiff] alone therefore updates hunks
 * and removed-line emphasis but leaves added-line emphasis to the
 * next [applyDecorations].
 */
public fun NativeEditorSession.setDiff(diff: EditorDiff) {
    setDecorationBatch(
        DecorationBatchKind.DIFF_CHANGES,
        diff.takeIf { !it.isEmpty }?.let(::encodeDiffChanges),
    )
    if (diff.isEmpty) return
    for (layer in SpanLayer.entries) {
        val hasSpans = diff.changes.any { change ->
            change.removedSpans.any { it.layer == layer }
        }
        if (hasSpans) {
            setDecorationBatch(
                DecorationBatchKind.DIFF_SPANS,
                encodeBatchDiffLineSpans(diff, layer),
            )
        }
    }
}

/** Clears all diff state in the core, removed-line spans included. */
public fun NativeEditorSession.clearDiff() {
    setDecorationBatch(DecorationBatchKind.DIFF_CHANGES, null)
}

/**
 * Forwards every [EditorDecorations] family to the core, replacing
 * the previous set wholesale: empty families are cleared, not left
 * stale. Layer spans go per layer (host style ids must already be
 * registered), with the diff's added-line intra-line spans merged
 * into the overlay batch; the diff itself goes through [setDiff].
 * Note the ownership this implies: driving the overlay batch
 * directly through [setDecorationBatch] afterwards replaces the
 * diff's added-line spans on the lines it touches, until the next
 * [applyDecorations].
 */
public fun NativeEditorSession.applyDecorations(decorations: EditorDecorations) {
    val addedDiffSpans = decorations.diff.addedLayerSpans()
    for (layer in SpanLayer.entries) {
        val spans = decorations.spans.filter { it.layer == layer } +
            addedDiffSpans.filter { it.layer == layer }
        setDecorationBatch(
            when (layer) {
                SpanLayer.SYNTAX -> DecorationBatchKind.SPANS_SYNTAX
                SpanLayer.SEMANTIC -> DecorationBatchKind.SPANS_SEMANTIC
                SpanLayer.OVERLAY -> DecorationBatchKind.SPANS_OVERLAY
            },
            spans.takeIf { it.isNotEmpty() }?.let(::encodeBatchLayerSpans),
        )
    }
    setDecorationBatch(
        DecorationBatchKind.INLAY_HINTS,
        decorations.inlayHints.takeIf { it.isNotEmpty() }?.let(::encodeBatchInlayHints),
    )
    setDecorationBatch(
        DecorationBatchKind.PHANTOM_TEXTS,
        decorations.ghostText.takeIf { it.isNotEmpty() }?.let(::encodeBatchGhostText),
    )
    setDecorationBatch(
        DecorationBatchKind.GUTTER_ICONS,
        decorations.gutterIcons.takeIf { it.isNotEmpty() }?.let(::encodeBatchGutterIcons),
    )
    setMaxGutterIcons(
        decorations.gutterIcons.groupBy { it.line }.values.maxOfOrNull { it.size } ?: 0,
    )
    setDecorationBatch(
        DecorationBatchKind.CODE_LENS,
        decorations.codeLens.takeIf { it.isNotEmpty() }?.let(::encodeBatchCodeLens),
    )
    setDecorationBatch(
        DecorationBatchKind.LINKS,
        decorations.links.takeIf { it.isNotEmpty() }?.let(::encodeBatchLinks),
    )
    setDecorationBatch(
        DecorationBatchKind.DIAGNOSTICS,
        decorations.diagnostics.takeIf { it.isNotEmpty() }?.let(::encodeBatchDiagnostics),
    )
    if (decorations.documentHighlights.isEmpty()) {
        clearDocumentHighlights()
    } else {
        setBatchDocumentHighlights(
            encodeBatchDocumentHighlights(
                decorations.documentHighlights.map {
                    CoreDocumentHighlight(it.line, it.start, it.end, it.kind.ordinal)
                },
            ),
        )
    }
    setDiff(decorations.diff)
}

/**
 * Applies the live-settable [EditorOptions] fields to the core: every
 * integer option kind, the float setters (scale, line spacing, content
 * start padding) and the scrollbar config. This is the single wiring
 * point for all targets — each platform session only dispatches the
 * kinds to its core binding (JNI, cinterop or Emscripten).
 *
 * [EditorOptions] is the source of truth: re-applying overwrites any
 * direct setter call made in between (for example `setScale`), so
 * hosts that zoom drive [EditorOptions.scale] instead.
 *
 * Create-time fields (touch slop, tap/long-press timeouts, fling
 * friction/velocities, undo stack size, key-chord timeout,
 * reveal-selection-end) are encoded at session creation instead;
 * `lineNumbers`, `indentGuides` and `bracketMatching` have no core
 * setter and stay host-side declarations.
 */
public fun NativeEditorSession.applyOptions(options: EditorOptions) {
    setEditorOption(EditorOptionKind.WRAP_MODE, options.wrapMode.ordinal)
    setEditorOption(EditorOptionKind.TAB_SIZE, options.tabSize.coerceAtLeast(1))
    setEditorOption(EditorOptionKind.FOLD_ARROW_MODE, options.foldArrowMode.ordinal)
    setEditorOption(EditorOptionKind.RENDER_WHITESPACE, options.renderWhitespace.ordinal)
    setEditorOption(EditorOptionKind.RENDER_LINE_BREAKS, if (options.renderLineBreaks) 1 else 0)
    setEditorOption(EditorOptionKind.GUTTER_STICKY, if (options.gutterSticky) 1 else 0)
    setEditorOption(EditorOptionKind.GUTTER_VISIBLE, if (options.gutterVisible) 1 else 0)
    setEditorOption(EditorOptionKind.AUTO_INDENT, if (options.autoIndent) 1 else 0)
    setEditorOption(EditorOptionKind.INSERT_SPACES, if (options.insertSpaces) 1 else 0)
    setEditorOption(EditorOptionKind.CURRENT_LINE_MODE, options.currentLineMode.ordinal)
    setEditorOption(EditorOptionKind.SHOW_SPLIT_LINE, if (options.showSplitLine) 1 else 0)
    setEditorOption(EditorOptionKind.BACKSPACE_UNINDENT, if (options.backspaceUnindent) 1 else 0)
    setScale(options.scale)
    setLineSpacing(options.lineSpacingAddPx, options.lineSpacingMultiplier)
    setContentStartPadding(options.contentStartPaddingPx)
    setScrollbarConfig(encodeScrollbarConfig(options.scrollbar))
}

/**
 * Creates a native-core session holding [initialText], measuring through
 * [measurer].
 *
 * There is no pure-Kotlin fallback engine: every target runs the compiled
 * core. On Android/JVM/iOS a library that fails to load, or a native
 * session that fails to create, throws instead of silently degrading, so a
 * broken native packaging is loud at startup rather than a wrong editor.
 * The nullable return type only leaves room for a target whose compiled
 * core is not yet linked during bring-up; native targets never return
 * null.
 *
 * On JS/Wasm the compiled core is an Emscripten module that loads
 * asynchronously, so [preloadSweetEditorCore] must complete successfully
 * before the first session is created; creating one earlier throws
 * instead of falling back to a Kotlin engine.
 *
 * @throws IllegalStateException when the native library/module cannot be
 * loaded, when JS/Wasm was not preloaded, or when the native session
 * cannot be created.
 */
public expect fun createNativeEditorSession(
    initialText: String,
    measurer: NativeTextMeasurer,
    options: EditorOptions = EditorOptions(),
): NativeEditorSession?

/**
 * Loads the compiled MIT core ahead of [createNativeEditorSession].
 *
 * Why this exists: JS/Wasm instantiate the Emscripten module
 * (`sweeteditor_c_abi.js`/`.wasm`, shipped as a resource) asynchronously,
 * while session creation is synchronous. Hosts call this once at startup
 * (for example from a `LaunchedEffect`) and only create sessions after it
 * returns `true`.
 *
 * Android/JVM/iOS load or link the core synchronously inside session
 * creation, so there this is a no-op returning `true`. On JS/Wasm it
 * dynamic-imports the module, awaits its factory, and caches the instance;
 * repeated calls after a successful load return `true` immediately.
 * Returns `false` when the module cannot be loaded (missing resource,
 * failed instantiation); [createNativeEditorSession] then throws
 * [IllegalStateException] with the load failure as detail. There is no
 * pure-Kotlin fallback on any target.
 */
public expect suspend fun preloadSweetEditorCore(): Boolean

/**
 * Decodes a render-model payload, mapping a malformed payload to null.
 * Why: a partial or shifted frame would render wrong geometry, and the
 * session contract already uses null for "no frame available".
 */
internal fun decodeRenderModelOrNull(bytes: ByteArray?): CoreRenderModel? {
    if (bytes == null || bytes.isEmpty()) return null
    return try {
        decodeCoreRenderModel(bytes)
    } catch (_: IllegalArgumentException) {
        null
    }
}

/**
 * Create-time `EditorOptions` payload, encoded little-endian in
 * header order: f32 touch_slop, i64 double_tap_timeout, i64
 * long_press_ms, f32 fling_friction, f32 fling_min_velocity, f32
 * fling_max_velocity, u64 max_undo_stack_size, i64
 * key_chord_timeout_ms, bool_u8 reveal_selection_end_on_select_all.
 * Every field comes from [options]; the [EditorOptions] defaults match
 * the core's documented defaults.
 *
 * Why encode explicitly instead of passing null: null-keeps-defaults is
 * only an observed implementation detail of the core, not a documented
 * guarantee. The JNI shim receives these bytes from Kotlin.
 */
internal fun encodeEditorOptions(options: EditorOptions): ByteArray {
    val out = ByteArray(49)
    var pos = 0
    fun f32(value: Float) {
        val bits = value.toRawBits()
        for (i in 0 until 4) out[pos++] = (bits ushr (8 * i)).toByte()
    }
    fun i64(value: Long) {
        for (i in 0 until 8) out[pos++] = (value ushr (8 * i)).toByte()
    }
    f32(options.touchSlop)
    i64(options.doubleTapTimeoutMs)
    i64(options.longPressMs)
    f32(options.flingFriction)
    f32(options.flingMinVelocity)
    f32(options.flingMaxVelocity)
    i64(options.maxUndoStackSize.coerceAtLeast(0).toLong())
    i64(options.keyChordTimeoutMs)
    out[pos] = if (options.revealSelectionEndOnSelectAll) 1 else 0
    return out
}

package io.github.rotalexdev.sweeteditor.native

import io.github.rotalexdev.sweeteditor.core.CoreRenderModel
import io.github.rotalexdev.sweeteditor.core.CoreSearchState
import io.github.rotalexdev.sweeteditor.core.EditorDecorations
import io.github.rotalexdev.sweeteditor.core.EditorDiff
import io.github.rotalexdev.sweeteditor.core.EditorOptions
import io.github.rotalexdev.sweeteditor.core.SpanLayer
import io.github.rotalexdev.sweeteditor.core.decodeCoreRenderModel
import io.github.rotalexdev.sweeteditor.core.decodeCoreSearchState
import io.github.rotalexdev.sweeteditor.core.encodeBatchCodeLens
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

    /** Starts/replaces core search; matches highlight in the render model. */
    public fun search(
        pattern: String,
        caseSensitive: Boolean = false,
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

/** Core search operations dispatched by [NativeEditorSession.searchAction]. */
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
 * 0=NONE 1=KEEP_INDENT, booleans as 0/1, tab size as spaces per stop.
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
    setDiff(decorations.diff)
}

/**
 * Applies the live-settable [EditorOptions] fields to the core.
 * Create-time fields (touch slop, tap/long-press timeouts, undo stack
 * size, key-chord timeout) are encoded at session creation instead;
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
    setScrollbarConfig(encodeScrollbarConfig(options.scrollbarVisible))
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
 * long_press_ms, f32 fling_friction=3.5, f32 fling_min_velocity=50,
 * f32 fling_max_velocity=8000 (fling has no host option yet), u64
 * max_undo_stack_size, i64 key_chord_timeout_ms, bool_u8
 * reveal_selection_end_on_select_all=false. Touch/undo/chord fields
 * come from [options]; defaults match the core's documented defaults.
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
    f32(3.5f)
    f32(50f)
    f32(8000f)
    i64(options.maxUndoStackSize.coerceAtLeast(0).toLong())
    i64(options.keyChordTimeoutMs)
    out[pos] = 0
    return out
}

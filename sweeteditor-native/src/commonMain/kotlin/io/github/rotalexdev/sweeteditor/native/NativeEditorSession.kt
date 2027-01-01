package io.github.rotalexdev.sweeteditor.native

import io.github.rotalexdev.sweeteditor.core.CoreRenderModel
import io.github.rotalexdev.sweeteditor.core.decodeCoreRenderModel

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
     * Builds and decodes one frame from the core, or null when the session
     * is closed or the payload cannot be decoded. Call [setViewport] (and
     * apply spans/folds) first; geometry is final, a renderer only draws.
     */
    public fun renderModel(): CoreRenderModel?

    /** Frees the native editor/document and releases the measurer. Idempotent. */
    override fun close()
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
 * `EditorOptions` payload with the core's documented defaults, encoded
 * little-endian in header order: f32 touch_slop=10, i64
 * double_tap_timeout=300, i64 long_press_ms=500, f32 fling_friction=3.5,
 * f32 fling_min_velocity=50, f32 fling_max_velocity=8000, u64
 * max_undo_stack_size=512, i64 key_chord_timeout_ms=2000, bool_u8
 * reveal_selection_end_on_select_all=false.
 *
 * Why encode explicitly instead of passing null: null-keeps-defaults is
 * only an observed implementation detail of the core, not a documented
 * guarantee. The JNI shim encodes the same bytes in C++.
 */
internal fun encodeDefaultEditorOptions(): ByteArray {
    val out = ByteArray(49)
    var pos = 0
    fun f32(value: Float) {
        val bits = value.toRawBits()
        for (i in 0 until 4) out[pos++] = (bits ushr (8 * i)).toByte()
    }
    fun i64(value: Long) {
        for (i in 0 until 8) out[pos++] = (value ushr (8 * i)).toByte()
    }
    f32(10f)
    i64(300L)
    i64(500L)
    f32(3.5f)
    f32(50f)
    f32(8000f)
    i64(512L)
    i64(2000L)
    out[pos] = 0
    return out
}

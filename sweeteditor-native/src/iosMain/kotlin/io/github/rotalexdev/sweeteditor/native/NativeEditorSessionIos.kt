@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package io.github.rotalexdev.sweeteditor.native

import io.github.rotalexdev.sweeteditor.core.CoreRenderModel
import io.github.rotalexdev.sweeteditor.core.EditorOptions
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_clear_all_decorations
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_clear_diff
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_clear_codelens
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_clear_diagnostics
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_clear_gutter_icons
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_clear_highlights_layer
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_clear_inlay_hints
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_clear_links
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_clear_phantom_texts
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_clear_search
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_find_next_search_match
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_find_previous_search_match
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_get_search_state
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_replace_all_search_matches
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_replace_current_search_match
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_search
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_set_auto_indent_mode
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_set_batch_diff_line_spans
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_set_batch_line_codelens
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_set_batch_line_diagnostics
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_set_batch_line_gutter_icons
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_set_batch_line_inlay_hints
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_set_batch_line_links
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_set_batch_line_phantom_texts
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_set_diff_changes
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_set_editor_render_colors
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_set_fold_arrow_mode
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_set_gutter_sticky
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_set_gutter_visible
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_set_insert_spaces
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_set_max_gutter_icons
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_set_render_line_breaks
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_set_render_whitespace
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_set_scrollbar_config
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_set_tab_size
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_set_wrap_mode
import io.github.rotalexdev.sweeteditor.native.cinterop.create_document_from_utf16
import io.github.rotalexdev.sweeteditor.native.cinterop.create_editor
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_backspace
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_build_render_model
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_delete_forward
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_get_cursor_position
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_get_selection
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_insert_text
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_move_cursor_down
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_move_cursor_left
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_move_cursor_right
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_move_cursor_up
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_redo
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_register_text_style
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_select_all
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_set_batch_line_spans
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_set_cursor_position
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_set_document
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_set_fold_regions
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_set_read_only
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_set_selection
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_set_viewport
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_toggle_fold
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_undo
import io.github.rotalexdev.sweeteditor.native.cinterop.free_binary_data
import io.github.rotalexdev.sweeteditor.native.cinterop.free_document
import io.github.rotalexdev.sweeteditor.native.cinterop.free_editor
import io.github.rotalexdev.sweeteditor.native.cinterop.free_u16_string
import io.github.rotalexdev.sweeteditor.native.cinterop.get_document_utf16
import io.github.rotalexdev.sweeteditor.native.cinterop.text_measurer_t
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.FloatVar
import kotlinx.cinterop.StableRef
import kotlinx.cinterop.UByteVar
import kotlinx.cinterop.ULongVar
import kotlinx.cinterop.value
import kotlinx.cinterop.readValue
import kotlinx.cinterop.UShortVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.cstr
import kotlinx.cinterop.get
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.nativeHeap
import kotlinx.cinterop.ptr
import kotlinx.cinterop.readValue
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.set
import kotlinx.cinterop.staticCFunction
import kotlinx.cinterop.toLong
import kotlinx.cinterop.usePinned

/**
 * iOS session over the MIT core through cinterop
 * (`io.github.rotalexdev.sweeteditor.native.cinterop`, generated from
 * `src/nativeInterop/cinterop/sweeteditor.def` against
 * `external/SweetEditor/include/sweeteditor/c_api.h`).
 *
 * NOTE: this file only compiles once the cinterop is wired into the iOS
 * targets in the build and the core static library is linked; until then
 * it is written carefully against the header but unverified locally.
 *
 * Measurer dispatch mirrors the JNI shim: `text_measurer_t` has no
 * user-data pointer, the core calls back synchronously, so each session
 * publishes its [StableRef] in [activeMeasurerRef] for the duration of
 * every core call and the `staticCFunction` trampolines read it. Sessions
 * are confined to one thread, as the core requires anyway.
 */
private var activeMeasurerRef: StableRef<NativeTextMeasurer>? = null

private fun utf16ToString(text: CPointer<UShortVar>?): String {
    if (text == null) return ""
    return buildString {
        var i = 0
        while (true) {
            val unit = text[i].toInt()
            if (unit == 0) break
            append(unit.toChar())
            i++
        }
    }
}

private fun freePayload(payload: CPointer<UByteVar>?) {
    if (payload != null) free_binary_data(payload.toLong())
}

internal fun cinteropCreateDocument(text: String): Long = memScoped {
    val buffer = allocArray<UShortVar>(text.length + 1)
    for (i in text.indices) buffer[i] = text[i].code.toUShort()
    buffer[text.length] = 0u
    create_document_from_utf16(buffer)
}

internal fun cinteropDocumentText(handle: Long): String? {
    if (handle == 0L) return null
    val utf16 = get_document_utf16(handle) ?: return null
    val result = utf16ToString(utf16)
    free_u16_string(utf16.toLong())
    return result
}

internal class CinteropNativeBridge : NativeDocumentBridge {
    override val available: Boolean = true
    override fun createDocument(text: String): Long = cinteropCreateDocument(text)
    override fun documentText(handle: Long): String? = cinteropDocumentText(handle)
    override fun freeDocument(handle: Long) {
        if (handle != 0L) free_document(handle)
    }
}

public actual fun nativeBridge(): NativeDocumentBridge = CinteropNativeBridge()

internal class IosNativeEditorSession(
    private val editor: Long,
    private val document: Long,
    private val measurerRef: StableRef<NativeTextMeasurer>,
    private val measurerStruct: text_measurer_t,
) : NativeEditorSession {
    private var closed: Boolean = false

    private inline fun <T> withActive(block: () -> T): T {
        val previous = activeMeasurerRef
        activeMeasurerRef = measurerRef
        try {
            return block()
        } finally {
            activeMeasurerRef = previous
        }
    }

    override val text: String
        get() = if (closed) "" else cinteropDocumentText(document) ?: ""

    override val cursorLine: Int
        get() = cursor()[0]

    override val cursorColumn: Int
        get() = cursor()[1]

    private fun cursor(): IntArray {
        if (closed) return intArrayOf(0, 0)
        return memScoped {
            val line = alloc<ULongVar>()
            val column = alloc<ULongVar>()
            editor_get_cursor_position(editor, line.ptr.reinterpret(), column.ptr.reinterpret())
            intArrayOf(line.value.toInt(), column.value.toInt())
        }
    }

    override val selection: IntArray?
        get() {
            if (closed) return null
            return memScoped {
                val startLine = alloc<ULongVar>()
                val startColumn = alloc<ULongVar>()
                val endLine = alloc<ULongVar>()
                val endColumn = alloc<ULongVar>()
                val hasSelection = editor_get_selection(
                    editor,
                    startLine.ptr.reinterpret(),
                    startColumn.ptr.reinterpret(),
                    endLine.ptr.reinterpret(),
                    endColumn.ptr.reinterpret(),
                )
                if (hasSelection == 0) {
                    null
                } else {
                    intArrayOf(
                        startLine.value.toInt(),
                        startColumn.value.toInt(),
                        endLine.value.toInt(),
                        endColumn.value.toInt(),
                    )
                }
            }
        }

    private inline fun action(call: (CPointer<ULongVar>) -> CPointer<UByteVar>?) {
        if (closed) return
        withActive {
            memScoped {
                val outSize = alloc<ULongVar>()
                freePayload(call(outSize.ptr))
            }
        }
    }

    override fun setViewport(width: Int, height: Int) {
        action { out ->
            editor_set_viewport(editor, width.coerceAtLeast(0), height.coerceAtLeast(0), out.reinterpret())
        }
    }

    override fun setReadOnly(readOnly: Boolean) {
        action { out -> editor_set_read_only(editor, if (readOnly) 1 else 0, out.reinterpret()) }
    }

    override fun insertText(text: String) {
        if (closed || text.isEmpty()) return
        withActive {
            memScoped {
                val outSize = alloc<ULongVar>()
                freePayload(editor_insert_text(editor, text.cstr.ptr, outSize.ptr.reinterpret()))
            }
        }
    }

    override fun backspace() {
        action { out -> editor_backspace(editor, out.reinterpret()) }
    }

    override fun deleteForward() {
        action { out -> editor_delete_forward(editor, out.reinterpret()) }
    }

    override fun undo() {
        action { out -> editor_undo(editor, out.reinterpret()) }
    }

    override fun redo() {
        action { out -> editor_redo(editor, out.reinterpret()) }
    }

    override fun selectAll() {
        action { out -> editor_select_all(editor, out.reinterpret()) }
    }

    override fun setCursor(line: Int, column: Int) {
        action { out ->
            editor_set_cursor_position(
                editor,
                line.coerceAtLeast(0).toULong(),
                column.coerceAtLeast(0).toULong(),
                out.reinterpret(),
            )
        }
    }

    override fun setSelection(startLine: Int, startColumn: Int, endLine: Int, endColumn: Int) {
        action { out ->
            editor_set_selection(
                editor,
                startLine.coerceAtLeast(0).toULong(),
                startColumn.coerceAtLeast(0).toULong(),
                endLine.coerceAtLeast(0).toULong(),
                endColumn.coerceAtLeast(0).toULong(),
                out.reinterpret(),
            )
        }
    }

    override fun moveCursor(direction: Int, extendSelection: Boolean) {
        val extend = if (extendSelection) 1 else 0
        when (direction) {
            0 -> action { out -> editor_move_cursor_left(editor, extend, out.reinterpret()) }
            1 -> action { out -> editor_move_cursor_right(editor, extend, out.reinterpret()) }
            2 -> action { out -> editor_move_cursor_up(editor, extend, out.reinterpret()) }
            3 -> action { out -> editor_move_cursor_down(editor, extend, out.reinterpret()) }
            else -> Unit
        }
    }

    override fun setBatchLineSpans(payload: ByteArray) {
        withPayload(payload) { data, size, out ->
            editor_set_batch_line_spans(editor, data, size, out.reinterpret())
        }
    }

    override fun registerTextStyle(id: Int, color: Int, backgroundColor: Int, fontStyle: Int) {
        action { out ->
            editor_register_text_style(editor, id.toUInt(), color, backgroundColor, fontStyle, out.reinterpret())
        }
    }

    override fun setFoldRegions(payload: ByteArray) {
        withPayload(payload) { data, size, out ->
            editor_set_fold_regions(editor, data, size, out.reinterpret())
        }
    }

    override fun toggleFold(line: Int) {
        action { out -> editor_toggle_fold(editor, line.coerceAtLeast(0).toULong(), out.reinterpret()) }
    }


    override fun setDecorationBatch(kind: DecorationBatchKind, payload: ByteArray?) {
        if (payload == null) {
            when (kind) {
                DecorationBatchKind.INLAY_HINTS ->
                    action { out -> editor_clear_inlay_hints(editor, out.reinterpret()) }
                DecorationBatchKind.PHANTOM_TEXTS ->
                    action { out -> editor_clear_phantom_texts(editor, out.reinterpret()) }
                DecorationBatchKind.GUTTER_ICONS ->
                    action { out -> editor_clear_gutter_icons(editor, out.reinterpret()) }
                DecorationBatchKind.CODE_LENS ->
                    action { out -> editor_clear_codelens(editor, out.reinterpret()) }
                DecorationBatchKind.LINKS ->
                    action { out -> editor_clear_links(editor, out.reinterpret()) }
                DecorationBatchKind.DIAGNOSTICS ->
                    action { out -> editor_clear_diagnostics(editor, out.reinterpret()) }
                DecorationBatchKind.SPANS_SYNTAX ->
                    action { out -> editor_clear_highlights_layer(editor, 0u, out.reinterpret()) }
                DecorationBatchKind.SPANS_SEMANTIC ->
                    action { out -> editor_clear_highlights_layer(editor, 1u, out.reinterpret()) }
                DecorationBatchKind.SPANS_OVERLAY ->
                    action { out -> editor_clear_highlights_layer(editor, 2u, out.reinterpret()) }
                DecorationBatchKind.DIFF_CHANGES ->
                    action { out -> editor_clear_diff(editor, out.reinterpret()) }
                DecorationBatchKind.DIFF_SPANS -> Unit
                // No clear-diff-spans-only entry point in the core;
                // documented no-op (see DecorationBatchKind.DIFF_SPANS).
            }
            return
        }
        withPayload(payload) { data, size, out ->
            when (kind) {
                DecorationBatchKind.INLAY_HINTS ->
                    editor_set_batch_line_inlay_hints(editor, data, size, out.reinterpret())
                DecorationBatchKind.PHANTOM_TEXTS ->
                    editor_set_batch_line_phantom_texts(editor, data, size, out.reinterpret())
                DecorationBatchKind.GUTTER_ICONS ->
                    editor_set_batch_line_gutter_icons(editor, data, size, out.reinterpret())
                DecorationBatchKind.CODE_LENS ->
                    editor_set_batch_line_codelens(editor, data, size, out.reinterpret())
                DecorationBatchKind.LINKS ->
                    editor_set_batch_line_links(editor, data, size, out.reinterpret())
                DecorationBatchKind.DIAGNOSTICS ->
                    editor_set_batch_line_diagnostics(editor, data, size, out.reinterpret())
                DecorationBatchKind.SPANS_SYNTAX,
                DecorationBatchKind.SPANS_SEMANTIC,
                DecorationBatchKind.SPANS_OVERLAY ->
                    editor_set_batch_line_spans(editor, data, size, out.reinterpret())
                DecorationBatchKind.DIFF_CHANGES ->
                    editor_set_diff_changes(editor, data, size, out.reinterpret())
                DecorationBatchKind.DIFF_SPANS ->
                    editor_set_batch_diff_line_spans(editor, data, size, out.reinterpret())
            }
        }
    }

    override fun setMaxGutterIcons(count: Int) {
        action { out ->
            editor_set_max_gutter_icons(editor, count.coerceAtLeast(0).toUInt(), out.reinterpret())
        }
    }

    override fun clearAllDecorations() {
        action { out -> editor_clear_all_decorations(editor, out.reinterpret()) }
        // The core's clear-all does not touch diff state; the session
        // contract clears every family, diff included.
        action { out -> editor_clear_diff(editor, out.reinterpret()) }
    }

    override fun setEditorOption(kind: EditorOptionKind, value: Int) {
        action { out ->
            when (kind) {
                EditorOptionKind.WRAP_MODE -> editor_set_wrap_mode(editor, value, out.reinterpret())
                EditorOptionKind.TAB_SIZE -> editor_set_tab_size(editor, value, out.reinterpret())
                EditorOptionKind.FOLD_ARROW_MODE ->
                    editor_set_fold_arrow_mode(editor, value, out.reinterpret())
                EditorOptionKind.RENDER_WHITESPACE ->
                    editor_set_render_whitespace(editor, value, out.reinterpret())
                EditorOptionKind.RENDER_LINE_BREAKS ->
                    editor_set_render_line_breaks(editor, value, out.reinterpret())
                EditorOptionKind.GUTTER_STICKY ->
                    editor_set_gutter_sticky(editor, value, out.reinterpret())
                EditorOptionKind.GUTTER_VISIBLE ->
                    editor_set_gutter_visible(editor, value, out.reinterpret())
                EditorOptionKind.AUTO_INDENT ->
                    editor_set_auto_indent_mode(editor, value, out.reinterpret())
                EditorOptionKind.INSERT_SPACES ->
                    editor_set_insert_spaces(editor, value, out.reinterpret())
            }
        }
    }

    override fun setScrollbarConfig(payload: ByteArray) {
        withPayload(payload) { data, size, out ->
            editor_set_scrollbar_config(editor, data, size, out.reinterpret())
        }
    }

    override fun setRenderColors(payload: ByteArray) {
        withPayload(payload) { data, size, out ->
            editor_set_editor_render_colors(editor, data, size, out.reinterpret())
        }
    }

    override fun searchAction(kind: SearchActionKind, payload: ByteArray?) {
        when (kind) {
            SearchActionKind.SEARCH -> withPayload(payload ?: ByteArray(0)) { data, size, out ->
                editor_search(editor, data, size, out.reinterpret())
            }
            SearchActionKind.FIND_NEXT ->
                action { out -> editor_find_next_search_match(editor, out.reinterpret()) }
            SearchActionKind.FIND_PREVIOUS ->
                action { out -> editor_find_previous_search_match(editor, out.reinterpret()) }
            SearchActionKind.REPLACE_CURRENT ->
                withPayload(payload ?: ByteArray(0)) { data, size, out ->
                    editor_replace_current_search_match(editor, data, size, out.reinterpret())
                }
            SearchActionKind.REPLACE_ALL ->
                withPayload(payload ?: ByteArray(0)) { data, size, out ->
                    editor_replace_all_search_matches(editor, data, size, out.reinterpret())
                }
            SearchActionKind.CLEAR ->
                action { out -> editor_clear_search(editor, out.reinterpret()) }
        }
    }

    override fun searchStatePayload(): ByteArray? {
        if (closed) return null
        return withActive {
            memScoped {
                val outSize = alloc<ULongVar>()
                val payload = editor_get_search_state(editor, outSize.ptr.reinterpret())
                    ?: return@memScoped null
                val size = outSize.value.toInt()
                val copy = ByteArray(size) { index -> payload[index].toByte() }
                free_binary_data(payload.toLong())
                copy
            }
        }
    }

    private inline fun withPayload(
        payload: ByteArray,
        call: (CPointer<UByteVar>?, ULong, CPointer<ULongVar>) -> CPointer<UByteVar>?,
    ) {
        if (closed) return
        withActive {
            memScoped {
                val outSize = alloc<ULongVar>()
                val result = if (payload.isEmpty()) {
                    call(null, 0u, outSize.ptr)
                } else {
                    payload.usePinned { pinned ->
                        call(
                            pinned.addressOf(0).reinterpret<UByteVar>(),
                            payload.size.toULong(),
                            outSize.ptr,
                        )
                    }
                }
                freePayload(result)
            }
        }
    }

    override fun renderModel(): CoreRenderModel? {
        if (closed) return null
        val bytes = withActive {
            memScoped {
                val outSize = alloc<ULongVar>()
                val payload = editor_build_render_model(editor, outSize.ptr.reinterpret())
                    ?: return@memScoped null
                val size = outSize.value.toInt()
                // Copy exactly out_size bytes (no terminator exists),
                // then free the core buffer once.
                val copy = ByteArray(size) { index -> payload[index].toByte() }
                free_binary_data(payload.toLong())
                copy
            }
        }
        return decodeRenderModelOrNull(bytes)
    }

    override fun close() {
        if (closed) return
        closed = true
        withActive {
            // Editor first: it shares the document, and the measurer
            // must outlive any callback made while freeing.
            free_editor(editor)
            free_document(document)
        }
        nativeHeap.free(measurerStruct.ptr.rawValue)
        measurerRef.dispose()
    }
}

public actual fun createNativeEditorSession(
    initialText: String,
    measurer: NativeTextMeasurer,
    options: EditorOptions,
): NativeEditorSession? {
    val document = cinteropCreateDocument(initialText)
    check(document != 0L) {
        "SweetEditor native session creation failed (create_document returned null). " +
            "There is no Kotlin fallback engine; fix the native packaging."
    }
    val measurerRef = StableRef.create(measurer)
    val measurerStruct = nativeHeap.alloc<text_measurer_t>()
    measurerStruct.measure_text_width = staticCFunction { text: CPointer<UShortVar>?, fontStyle: Int ->
        try {
            activeMeasurerRef?.get()?.measureTextWidth(utf16ToString(text), fontStyle) ?: 0f
        } catch (_: Throwable) {
            0f
        }
    }
    measurerStruct.measure_inlay_hint_width = staticCFunction { text: CPointer<UShortVar>? ->
        try {
            activeMeasurerRef?.get()?.measureInlayHintWidth(utf16ToString(text)) ?: 0f
        } catch (_: Throwable) {
            0f
        }
    }
    measurerStruct.measure_icon_width = staticCFunction { iconId: Int ->
        try {
            activeMeasurerRef?.get()?.measureIconWidth(iconId) ?: 0f
        } catch (_: Throwable) {
            0f
        }
    }
    measurerStruct.get_font_metrics = staticCFunction { arr: CPointer<FloatVar>?, length: ULong ->
        if (arr != null && length > 0u) {
            arr[0] = 0f
            if (length > 1u) arr[1] = 0f
            try {
                val metrics = activeMeasurerRef?.get()?.fontMetrics()
                if (metrics != null && metrics.isNotEmpty()) {
                    arr[0] = metrics[0]
                    if (length > 1u && metrics.size > 1) arr[1] = metrics[1]
                }
            } catch (_: Throwable) {
                // Zero metrics already written; never unwind into the core.
            }
        }
    }

    val optionsPayload = encodeEditorOptions(options)
    val previous = activeMeasurerRef
    activeMeasurerRef = measurerRef
    val editor = try {
        optionsPayload.usePinned { pinned ->
            create_editor(
                measurerStruct.readValue(),
                pinned.addressOf(0).reinterpret<UByteVar>(),
                optionsPayload.size.toULong(),
            )
        }
    } finally {
        activeMeasurerRef = previous
    }
    if (editor == 0L) {
        free_document(document)
        nativeHeap.free(measurerStruct.ptr.rawValue)
        measurerRef.dispose()
        error(
            "SweetEditor native session creation failed (create_editor returned null). " +
                "There is no Kotlin fallback engine; fix the native packaging.",
        )
    }
    val session = IosNativeEditorSession(editor, document, measurerRef, measurerStruct)
    // editor_set_document may already measure, so publish the measurer.
    activeMeasurerRef = measurerRef
    try {
        memScoped {
            val outSize = alloc<ULongVar>()
            freePayload(editor_set_document(editor, document, outSize.ptr.reinterpret()))
        }
    } finally {
        activeMeasurerRef = previous
    }
    return session
}


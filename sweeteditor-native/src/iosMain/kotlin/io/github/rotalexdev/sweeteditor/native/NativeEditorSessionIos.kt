@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package io.github.rotalexdev.sweeteditor.native

import io.github.rotalexdev.sweeteditor.core.CoreRenderModel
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

    val options = encodeDefaultEditorOptions()
    val previous = activeMeasurerRef
    activeMeasurerRef = measurerRef
    val editor = try {
        options.usePinned { pinned ->
            create_editor(
                measurerStruct.readValue(),
                pinned.addressOf(0).reinterpret<UByteVar>(),
                options.size.toULong(),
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


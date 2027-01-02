@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package io.github.rotalexdev.sweeteditor.native

import io.github.rotalexdev.sweeteditor.core.CoreRenderModel
import io.github.rotalexdev.sweeteditor.core.EditorOptions
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_clear_all_decorations
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_apply_text_edits
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_cancel_linked_editing
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_can_redo
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_can_undo
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_clear_document_highlights
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_clear_guides
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_clear_highlights
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_clear_line_spans
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_clear_matched_brackets
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_compute_diff
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_copy_line_down
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_copy_line_up
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_delete_line
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_delete_text
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_ensure_cursor_visible
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_fold_all
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_fold_at
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_get_auto_indent_mode
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_get_cursor_rect
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_get_layout_metrics
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_get_link_target_at
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_get_position_rect
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_get_scroll_metrics
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_get_selected_text
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_get_visible_line_range
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_get_word_at_cursor
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_get_word_range_at_cursor
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_goto_position
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_handle_gesture_event
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_handle_key_event
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_ime_apply_commands
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_ime_apply_text_updates
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_ime_begin_session
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_ime_end_session
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_ime_get_context
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_ime_get_state
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_insert_line_above
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_insert_line_below
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_insert_snippet
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_is_in_linked_editing
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_is_line_visible
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_is_read_only
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_linked_editing_next
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_linked_editing_prev
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_move_cursor_to_line_end
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_move_cursor_to_line_start
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_move_line_down
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_move_line_up
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_on_font_metrics_changed
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_register_batch_text_styles
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_replace_text
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_scroll_to_line
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_set_auto_closing_pairs
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_set_backspace_unindent
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_set_batch_line_document_highlights
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_set_bracket_guides
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_set_bracket_pairs
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_set_content_start_padding
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_set_current_line_render_mode
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_set_editor_range_effect_styles
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_set_flow_guides
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_set_handle_config
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_set_indent_guides
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_set_keymap
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_set_line_codelens
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_set_line_diagnostics
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_set_line_document_highlights
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_set_line_gutter_icons
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_set_line_inlay_hints
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_set_line_links
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_set_line_phantom_texts
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_set_line_spacing
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_set_line_spans
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_set_matched_brackets
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_set_scale
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_set_scroll
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_set_separator_guides
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_set_show_split_line
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_start_linked_editing
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_tick_animations
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_unfold_all
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_unfold_at
import io.github.rotalexdev.sweeteditor.native.cinterop.editor_update_pointer_modifiers
import io.github.rotalexdev.sweeteditor.native.cinterop.free_u8_string
import io.github.rotalexdev.sweeteditor.native.cinterop.get_document_line_count
import io.github.rotalexdev.sweeteditor.native.cinterop.get_document_line_utf8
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
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.IntVar
import kotlinx.cinterop.UIntVar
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
import kotlinx.cinterop.toKString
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

/** iOS bridge over cinterop against the statically linked core; see the expect declaration for the contract. */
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
                EditorOptionKind.CURRENT_LINE_MODE ->
                    editor_set_current_line_render_mode(editor, value, out.reinterpret())
                EditorOptionKind.SHOW_SPLIT_LINE ->
                    editor_set_show_split_line(editor, value, out.reinterpret())
                EditorOptionKind.BACKSPACE_UNINDENT ->
                    editor_set_backspace_unindent(editor, value, out.reinterpret())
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


    // Dispatch primitives: kind ordinals are the Kotlin enums in
    // NativeEditorSession.kt; closed sessions return null/0 without
    // touching the freed handles, mirroring every entry point above.
    // Command results are the core EditorActionResult payload copied
    // out and freed exactly once.

    private inline fun actionBytes(
        call: (CPointer<ULongVar>) -> CPointer<UByteVar>?,
    ): ByteArray? {
        if (closed) return null
        return withActive {
            memScoped {
                val outSize = alloc<ULongVar>()
                val payload = call(outSize.ptr) ?: return@memScoped null
                val size = outSize.value.toInt()
                val copy = ByteArray(size) { index -> payload[index].toByte() }
                free_binary_data(payload.toLong())
                copy
            }
        }
    }

    private inline fun payloadBytes(
        payload: ByteArray?,
        call: (CPointer<UByteVar>?, ULong, CPointer<ULongVar>) -> CPointer<UByteVar>?,
    ): ByteArray? {
        if (closed) return null
        val bytes = payload ?: ByteArray(0)
        return withActive {
            memScoped {
                val outSize = alloc<ULongVar>()
                val result = if (bytes.isEmpty()) {
                    call(null, 0u, outSize.ptr)
                } else {
                    bytes.usePinned { pinned ->
                        call(
                            pinned.addressOf(0).reinterpret<UByteVar>(),
                            bytes.size.toULong(),
                            outSize.ptr,
                        )
                    }
                } ?: return@memScoped null
                val size = outSize.value.toInt()
                val copy = ByteArray(size) { index -> result[index].toByte() }
                free_binary_data(result.toLong())
                copy
            }
        }
    }

    override fun editorCommand(
        kind: EditorCommandKind,
        a: Int,
        b: Int,
        c: Int,
        d: Int,
    ): ByteArray? = actionBytes { out ->
        val line = a.coerceAtLeast(0).toULong()
        val column = b.coerceAtLeast(0).toULong()
        when (kind) {
            EditorCommandKind.SCROLL_TO_LINE ->
                editor_scroll_to_line(editor, line, b.toUByte(), out.reinterpret())
            EditorCommandKind.GOTO_POSITION ->
                editor_goto_position(editor, line, column, out.reinterpret())
            EditorCommandKind.ENSURE_CURSOR_VISIBLE ->
                editor_ensure_cursor_visible(editor, out.reinterpret())
            EditorCommandKind.TICK_ANIMATIONS ->
                editor_tick_animations(editor, out.reinterpret())
            EditorCommandKind.UPDATE_POINTER_MODIFIERS ->
                editor_update_pointer_modifiers(editor, a.toUByte(), out.reinterpret())
            EditorCommandKind.FOLD_AT ->
                editor_fold_at(editor, line, out.reinterpret())
            EditorCommandKind.UNFOLD_AT ->
                editor_unfold_at(editor, line, out.reinterpret())
            EditorCommandKind.FOLD_ALL -> editor_fold_all(editor, out.reinterpret())
            EditorCommandKind.UNFOLD_ALL -> editor_unfold_all(editor, out.reinterpret())
            EditorCommandKind.MOVE_LINE_UP -> editor_move_line_up(editor, out.reinterpret())
            EditorCommandKind.MOVE_LINE_DOWN ->
                editor_move_line_down(editor, out.reinterpret())
            EditorCommandKind.COPY_LINE_UP -> editor_copy_line_up(editor, out.reinterpret())
            EditorCommandKind.COPY_LINE_DOWN ->
                editor_copy_line_down(editor, out.reinterpret())
            EditorCommandKind.DELETE_LINE -> editor_delete_line(editor, out.reinterpret())
            EditorCommandKind.INSERT_LINE_ABOVE ->
                editor_insert_line_above(editor, out.reinterpret())
            EditorCommandKind.INSERT_LINE_BELOW ->
                editor_insert_line_below(editor, out.reinterpret())
            EditorCommandKind.MOVE_CURSOR_TO_LINE_START ->
                editor_move_cursor_to_line_start(editor, a, out.reinterpret())
            EditorCommandKind.MOVE_CURSOR_TO_LINE_END ->
                editor_move_cursor_to_line_end(editor, a, out.reinterpret())
            EditorCommandKind.CLEAR_HIGHLIGHTS ->
                editor_clear_highlights(editor, out.reinterpret())
            EditorCommandKind.CLEAR_DOCUMENT_HIGHLIGHTS ->
                editor_clear_document_highlights(editor, out.reinterpret())
            EditorCommandKind.CLEAR_GUIDES -> editor_clear_guides(editor, out.reinterpret())
            EditorCommandKind.CLEAR_MATCHED_BRACKETS ->
                editor_clear_matched_brackets(editor, out.reinterpret())
            EditorCommandKind.CLEAR_LINE_SPANS ->
                editor_clear_line_spans(editor, line, b.toUByte(), out.reinterpret())
            EditorCommandKind.ON_FONT_METRICS_CHANGED ->
                editor_on_font_metrics_changed(editor, out.reinterpret())
            EditorCommandKind.LINKED_EDITING_NEXT ->
                editor_linked_editing_next(editor, out.reinterpret())
            EditorCommandKind.LINKED_EDITING_PREV ->
                editor_linked_editing_prev(editor, out.reinterpret())
            EditorCommandKind.CANCEL_LINKED_EDITING ->
                editor_cancel_linked_editing(editor, out.reinterpret())
            EditorCommandKind.DELETE_TEXT -> editor_delete_text(
                editor,
                line,
                column,
                c.coerceAtLeast(0).toULong(),
                d.coerceAtLeast(0).toULong(),
                out.reinterpret(),
            )
            EditorCommandKind.SET_MATCHED_BRACKETS -> editor_set_matched_brackets(
                editor,
                line,
                column,
                c.coerceAtLeast(0).toULong(),
                d.coerceAtLeast(0).toULong(),
                out.reinterpret(),
            )
            EditorCommandKind.CLEAR_HIGHLIGHTS_LAYER ->
                editor_clear_highlights_layer(editor, a.toUByte(), out.reinterpret())
        }
    }

    override fun editorFloatCommand(
        kind: EditorFloatCommandKind,
        x: Float,
        y: Float,
    ): ByteArray? = actionBytes { out ->
        when (kind) {
            EditorFloatCommandKind.SET_SCROLL ->
                editor_set_scroll(editor, x, y, out.reinterpret())
            EditorFloatCommandKind.SET_SCALE ->
                editor_set_scale(editor, x, out.reinterpret())
            EditorFloatCommandKind.SET_LINE_SPACING ->
                editor_set_line_spacing(editor, x, y, out.reinterpret())
            EditorFloatCommandKind.SET_CONTENT_START_PADDING ->
                editor_set_content_start_padding(editor, x, out.reinterpret())
        }
    }

    override fun editorPayloadCommand(
        kind: EditorPayloadCommandKind,
        payload: ByteArray?,
    ): ByteArray? {
        if (kind == EditorPayloadCommandKind.SET_BRACKET_PAIRS ||
            kind == EditorPayloadCommandKind.SET_AUTO_CLOSING_PAIRS
        ) {
            // Pair payloads decode into parallel UTF-32 arrays;
            // malformed bytes are a documented no-op.
            val (opens, closes) = decodeCodePointPairsPayload(payload) ?: return null
            if (closed) return null
            return withActive {
                memScoped {
                    val outSize = alloc<ULongVar>()
                    val openPtr = if (opens.isEmpty()) {
                        null
                    } else {
                        allocArray<UIntVar>(opens.size).also { array ->
                            opens.forEachIndexed { index, cp -> array[index] = cp.toUInt() }
                        }
                    }
                    val closePtr = if (closes.isEmpty()) {
                        null
                    } else {
                        allocArray<UIntVar>(closes.size).also { array ->
                            closes.forEachIndexed { index, cp -> array[index] = cp.toUInt() }
                        }
                    }
                    val result = if (kind == EditorPayloadCommandKind.SET_BRACKET_PAIRS) {
                        editor_set_bracket_pairs(
                            editor, openPtr, closePtr,
                            opens.size.toULong(), outSize.ptr.reinterpret(),
                        )
                    } else {
                        editor_set_auto_closing_pairs(
                            editor, openPtr, closePtr,
                            opens.size.toULong(), outSize.ptr.reinterpret(),
                        )
                    } ?: return@memScoped null
                    val size = outSize.value.toInt()
                    val copy = ByteArray(size) { index -> result[index].toByte() }
                    free_binary_data(result.toLong())
                    copy
                }
            }
        }
        return payloadBytes(payload) { data, size, out ->
            when (kind) {
                EditorPayloadCommandKind.HANDLE_GESTURE_EVENT ->
                    editor_handle_gesture_event(editor, data, size, out.reinterpret())
                EditorPayloadCommandKind.SET_KEYMAP ->
                    editor_set_keymap(editor, data, size, out.reinterpret())
                EditorPayloadCommandKind.APPLY_TEXT_EDITS ->
                    editor_apply_text_edits(editor, data, size, out.reinterpret())
                EditorPayloadCommandKind.START_LINKED_EDITING ->
                    editor_start_linked_editing(editor, data, size, out.reinterpret())
                EditorPayloadCommandKind.IME_APPLY_COMMANDS ->
                    editor_ime_apply_commands(editor, data, size, out.reinterpret())
                EditorPayloadCommandKind.IME_APPLY_TEXT_UPDATES ->
                    editor_ime_apply_text_updates(editor, data, size, out.reinterpret())
                EditorPayloadCommandKind.SET_HANDLE_CONFIG ->
                    editor_set_handle_config(editor, data, size, out.reinterpret())
                EditorPayloadCommandKind.SET_RANGE_EFFECT_STYLES ->
                    editor_set_editor_range_effect_styles(editor, data, size, out.reinterpret())
                EditorPayloadCommandKind.SET_INDENT_GUIDES ->
                    editor_set_indent_guides(editor, data, size, out.reinterpret())
                EditorPayloadCommandKind.SET_BRACKET_GUIDES ->
                    editor_set_bracket_guides(editor, data, size, out.reinterpret())
                EditorPayloadCommandKind.SET_FLOW_GUIDES ->
                    editor_set_flow_guides(editor, data, size, out.reinterpret())
                EditorPayloadCommandKind.SET_SEPARATOR_GUIDES ->
                    editor_set_separator_guides(editor, data, size, out.reinterpret())
                EditorPayloadCommandKind.SET_BATCH_DOCUMENT_HIGHLIGHTS ->
                    editor_set_batch_line_document_highlights(
                        editor, data, size, out.reinterpret(),
                    )
                EditorPayloadCommandKind.SET_LINE_DOCUMENT_HIGHLIGHTS ->
                    editor_set_line_document_highlights(editor, data, size, out.reinterpret())
                EditorPayloadCommandKind.SET_LINE_SPANS ->
                    editor_set_line_spans(editor, data, size, out.reinterpret())
                EditorPayloadCommandKind.SET_LINE_INLAY_HINTS ->
                    editor_set_line_inlay_hints(editor, data, size, out.reinterpret())
                EditorPayloadCommandKind.SET_LINE_PHANTOM_TEXTS ->
                    editor_set_line_phantom_texts(editor, data, size, out.reinterpret())
                EditorPayloadCommandKind.SET_LINE_GUTTER_ICONS ->
                    editor_set_line_gutter_icons(editor, data, size, out.reinterpret())
                EditorPayloadCommandKind.SET_LINE_CODELENS ->
                    editor_set_line_codelens(editor, data, size, out.reinterpret())
                EditorPayloadCommandKind.SET_LINE_LINKS ->
                    editor_set_line_links(editor, data, size, out.reinterpret())
                EditorPayloadCommandKind.SET_LINE_DIAGNOSTICS ->
                    editor_set_line_diagnostics(editor, data, size, out.reinterpret())
                EditorPayloadCommandKind.REGISTER_BATCH_TEXT_STYLES ->
                    editor_register_batch_text_styles(editor, data, size, out.reinterpret())
                // Handled above; unreachable, kept for exhaustiveness.
                EditorPayloadCommandKind.SET_BRACKET_PAIRS,
                EditorPayloadCommandKind.SET_AUTO_CLOSING_PAIRS -> null
            }
        }
    }

    override fun editorTextCommand(
        kind: EditorTextCommandKind,
        text: String?,
        a: Int,
        b: Int,
        c: Int,
        d: Int,
    ): ByteArray? {
        if (closed) return null
        return withActive {
            memScoped {
                val outSize = alloc<ULongVar>()
                // Only HANDLE_KEY_EVENT accepts null text (special
                // keys); other kinds treat null as empty text.
                val textPtr: CPointer<ByteVar>? = text?.cstr?.ptr
                val emptyPtr: CPointer<ByteVar> = "".cstr.ptr
                val result = when (kind) {
                    EditorTextCommandKind.REPLACE_TEXT -> editor_replace_text(
                        editor,
                        a.coerceAtLeast(0).toULong(),
                        b.coerceAtLeast(0).toULong(),
                        c.coerceAtLeast(0).toULong(),
                        d.coerceAtLeast(0).toULong(),
                        textPtr ?: emptyPtr,
                        outSize.ptr.reinterpret(),
                    )
                    EditorTextCommandKind.INSERT_SNIPPET -> editor_insert_snippet(
                        editor, textPtr ?: emptyPtr, outSize.ptr.reinterpret(),
                    )
                    EditorTextCommandKind.COMPUTE_DIFF -> editor_compute_diff(
                        editor, textPtr ?: emptyPtr, outSize.ptr.reinterpret(),
                    )
                    EditorTextCommandKind.HANDLE_KEY_EVENT -> editor_handle_key_event(
                        editor, a.toUShort(), textPtr, b.toUByte(),
                        outSize.ptr.reinterpret(),
                    )
                } ?: return@memScoped null
                val size = outSize.value.toInt()
                val copy = ByteArray(size) { index -> result[index].toByte() }
                free_binary_data(result.toLong())
                copy
            }
        }
    }

    override fun editorQueryInt(kind: EditorQueryKind, a: Int, b: Int): Int {
        if (closed) return 0
        return withActive {
            when (kind) {
                EditorQueryKind.CAN_UNDO -> editor_can_undo(editor)
                EditorQueryKind.CAN_REDO -> editor_can_redo(editor)
                EditorQueryKind.IS_READ_ONLY -> editor_is_read_only(editor)
                EditorQueryKind.AUTO_INDENT_MODE -> editor_get_auto_indent_mode(editor)
                EditorQueryKind.IS_LINE_VISIBLE ->
                    editor_is_line_visible(editor, a.coerceAtLeast(0).toULong())
                EditorQueryKind.IS_IN_LINKED_EDITING -> editor_is_in_linked_editing(editor)
                EditorQueryKind.DOCUMENT_LINE_COUNT ->
                    get_document_line_count(document).toInt()
                else -> 0
            }
        }
    }

    override fun editorQueryText(kind: EditorQueryKind, a: Int, b: Int): String? {
        if (closed) return null
        return withActive {
            // Ownership differs per entry point (c_api.h): selected
            // text and word-at-cursor are borrowed core buffers (no
            // free documented), link target and document line are
            // caller-owned (free_u8_string).
            when (kind) {
                EditorQueryKind.SELECTED_TEXT ->
                    editor_get_selected_text(editor)?.toKString()
                EditorQueryKind.WORD_AT_CURSOR ->
                    editor_get_word_at_cursor(editor)?.toKString()
                EditorQueryKind.LINK_TARGET_AT -> {
                    val owned = editor_get_link_target_at(
                        editor,
                        a.coerceAtLeast(0).toULong(),
                        b.coerceAtLeast(0).toULong(),
                    ) ?: return@withActive null
                    val result = owned.toKString()
                    free_u8_string(owned.toLong())
                    result
                }
                EditorQueryKind.DOCUMENT_LINE_TEXT -> {
                    val owned = get_document_line_utf8(
                        document, a.coerceAtLeast(0).toULong(),
                    ) ?: return@withActive null
                    val result = owned.toKString()
                    free_u8_string(owned.toLong())
                    result
                }
                else -> null
            }
        }
    }

    override fun editorQueryPayload(
        kind: EditorQueryKind,
        a: Long,
        b: Long,
        c: Long,
        d: Long,
    ): ByteArray? = actionBytes { out ->
        when (kind) {
            EditorQueryKind.LAYOUT_METRICS ->
                editor_get_layout_metrics(editor, out.reinterpret())
            EditorQueryKind.SCROLL_METRICS ->
                editor_get_scroll_metrics(editor, out.reinterpret())
            EditorQueryKind.IME_BEGIN_SESSION ->
                editor_ime_begin_session(editor, a.toInt(), out.reinterpret())
            EditorQueryKind.IME_END_SESSION ->
                editor_ime_end_session(editor, a.toULong(), out.reinterpret())
            EditorQueryKind.IME_STATE ->
                editor_ime_get_state(editor, a.toULong(), out.reinterpret())
            EditorQueryKind.IME_CONTEXT -> editor_ime_get_context(
                editor, a.toULong(), b.toInt(), c, d, out.reinterpret(),
            )
            else -> null
        }
    }

    override fun editorQueryFloats(kind: EditorQueryKind, a: Int, b: Int): FloatArray? {
        if (closed) return null
        return withActive {
            memScoped {
                val x = alloc<FloatVar>()
                val y = alloc<FloatVar>()
                val height = alloc<FloatVar>()
                when (kind) {
                    EditorQueryKind.CURSOR_RECT ->
                        editor_get_cursor_rect(editor, x.ptr, y.ptr, height.ptr)
                    EditorQueryKind.POSITION_RECT -> editor_get_position_rect(
                        editor,
                        a.coerceAtLeast(0).toULong(),
                        b.coerceAtLeast(0).toULong(),
                        x.ptr,
                        y.ptr,
                        height.ptr,
                    )
                    else -> return@memScoped null
                }
                floatArrayOf(x.value, y.value, height.value)
            }
        }
    }

    override fun editorQueryInts(kind: EditorQueryKind, a: Int, b: Int): IntArray? {
        if (closed) return null
        return withActive {
            memScoped {
                when (kind) {
                    EditorQueryKind.VISIBLE_LINE_RANGE -> {
                        val startLine = alloc<IntVar>()
                        val endLine = alloc<IntVar>()
                        editor_get_visible_line_range(editor, startLine.ptr, endLine.ptr)
                        intArrayOf(startLine.value, endLine.value)
                    }
                    EditorQueryKind.WORD_RANGE_AT_CURSOR -> {
                        val startLine = alloc<ULongVar>()
                        val startColumn = alloc<ULongVar>()
                        val endLine = alloc<ULongVar>()
                        val endColumn = alloc<ULongVar>()
                        editor_get_word_range_at_cursor(
                            editor,
                            startLine.ptr.reinterpret(),
                            startColumn.ptr.reinterpret(),
                            endLine.ptr.reinterpret(),
                            endColumn.ptr.reinterpret(),
                        )
                        intArrayOf(
                            startLine.value.toInt(),
                            startColumn.value.toInt(),
                            endLine.value.toInt(),
                            endColumn.value.toInt(),
                        )
                    }
                    else -> null
                }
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

/** iOS session over cinterop; throws when the native session cannot be created (see expect). */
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


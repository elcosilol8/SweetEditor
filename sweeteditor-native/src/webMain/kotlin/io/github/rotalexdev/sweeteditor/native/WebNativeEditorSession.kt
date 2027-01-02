package io.github.rotalexdev.sweeteditor.native

import io.github.rotalexdev.sweeteditor.core.CoreRenderModel
import io.github.rotalexdev.sweeteditor.core.EditorOptions

/**
 * JS/Wasm actuals over the compiled MIT core (Emscripten C ABI module).
 *
 * There is no Kotlin fallback here: the module loads asynchronously in
 * [preloadSweetEditorCore], and [createNativeEditorSession] throws
 * [IllegalStateException] when it was not preloaded or failed to load.
 * Sessions then drive the real core synchronously through `ccall`,
 * exactly like the JNI/cinterop sessions drive it on native targets.
 */

private var loadedModule: SweetEditorCoreModule? = null
private var preloadFailure: String? = null

/**
 * Loads and caches the Emscripten core module; false when it cannot
 * load. Required before [createNativeEditorSession] on JS/Wasm because
 * instantiation is asynchronous while session creation is not.
 */
public actual suspend fun preloadSweetEditorCore(): Boolean {
    if (loadedModule != null) return true
    return try {
        loadedModule = loadSweetEditorCoreModule()
        preloadFailure = null
        true
    } catch (t: Throwable) {
        preloadFailure = t.message ?: t::class.simpleName ?: "unknown load failure"
        false
    }
}

internal actual fun loadNativeLibrary(): NativeLoadResult {
    val failure = preloadFailure
    return when {
        loadedModule != null ->
            NativeLoadResult(true, "compiled core module loaded (sweeteditor_c_abi.js)")
        failure != null ->
            NativeLoadResult(false, "compiled core module failed to load: $failure")
        else ->
            NativeLoadResult(
                false,
                "compiled core module not preloaded yet; call preloadSweetEditorCore()",
            )
    }
}

private fun requireCoreModule(): SweetEditorCoreModule {
    loadedModule?.let { return it }
    val failure = preloadFailure
    throw IllegalStateException(
        if (failure != null) {
            "SweetEditor compiled core failed to load: $failure. " +
                "There is no Kotlin fallback engine; fix the web packaging " +
                "(sweeteditor_c_abi.js/.wasm resources)."
        } else {
            "SweetEditor compiled core is not loaded on JS/Wasm: " +
                "call preloadSweetEditorCore() and await it before " +
                "createNativeEditorSession(). There is no Kotlin fallback engine."
        },
    )
}

/** JS/Wasm bridge over the preloaded Emscripten module; unavailable until [preloadSweetEditorCore] succeeds. */
public actual fun nativeBridge(): NativeDocumentBridge = WebNativeDocumentBridge

private object WebNativeDocumentBridge : NativeDocumentBridge {
    override val available: Boolean get() = loadedModule != null

    override fun createDocument(text: String): Long {
        val module = loadedModule ?: return 0L
        return module.callInt("create_document_from_utf8", CoreArg.Str(text)).toLong()
    }

    override fun documentText(handle: Long): String? {
        val module = loadedModule ?: return null
        if (handle == 0L) return null
        val ptr = module.callInt("get_document_utf8", CoreArg.Num(handle.toInt()))
        if (ptr == 0) return null
        try {
            return module.utf8ToString(ptr)
        } finally {
            module.callVoid("free_u8_string", CoreArg.Num(ptr))
        }
    }

    override fun freeDocument(handle: Long) {
        val module = loadedModule ?: return
        if (handle != 0L) {
            module.callVoid("free_document", CoreArg.Num(handle.toInt()))
        }
    }
}

/** JS/Wasm session over the Emscripten module; throws when not preloaded (see expect). */
public actual fun createNativeEditorSession(
    initialText: String,
    measurer: NativeTextMeasurer,
    options: EditorOptions,
): NativeEditorSession? {
    val module = requireCoreModule()
    val callbacks = module.registerMeasurer(measurer)
    var editor = 0
    var document = 0
    try {
        // text_measurer_t is four consecutive 32-bit wasm table indexes;
        // the core copies the struct during create_editor, so both
        // temporary buffers are freed right after the call. The callback
        // table entries themselves live until free_editor (see close()).
        val measurerPtr = module.malloc(16)
        check(measurerPtr != 0) { "SweetEditor core _malloc failed for text_measurer_t" }
        val options = encodeEditorOptions(options)
        val optionsPtr = module.writeBytes(options)
        try {
            for (i in callbacks.indices) module.setI32(measurerPtr + i * 4, callbacks[i])
            editor = module.callInt(
                "create_editor",
                CoreArg.Num(measurerPtr),
                CoreArg.Num(optionsPtr),
                CoreArg.Num(options.size),
            )
        } finally {
            module.free(measurerPtr)
            module.free(optionsPtr)
        }
        check(editor != 0) {
            "SweetEditor native session creation failed (create_editor returned null)."
        }
        document = module.callInt("create_document_from_utf8", CoreArg.Str(initialText))
        check(document != 0) {
            "SweetEditor native session creation failed (create_document_from_utf8 returned null)."
        }
        module.callPayload(
            "editor_set_document",
            CoreArg.Num(editor),
            CoreArg.Num(document),
        )
        return WebNativeEditorSession(module, editor, document, callbacks)
    } catch (t: Throwable) {
        if (editor != 0) module.callVoid("free_editor", CoreArg.Num(editor))
        if (document != 0) module.callVoid("free_document", CoreArg.Num(document))
        module.removeFunctions(callbacks)
        throw t
    }
}

/**
 * [NativeEditorSession] over one editor + document pair in the compiled
 * core. After [close] the handles are freed in the core, so every entry
 * point refuses to pass them back across `ccall`; getters then return
 * empty/zero/null and mutations no-op, matching the native sessions.
 */
internal class WebNativeEditorSession(
    private val module: SweetEditorCoreModule,
    private var editor: Int,
    private var document: Int,
    private val callbacks: IntArray,
) : NativeEditorSession {

    override val text: String
        get() {
            if (document == 0) return ""
            val ptr = module.callInt("get_document_utf8", CoreArg.Num(document))
            if (ptr == 0) return ""
            try {
                return module.utf8ToString(ptr)
            } finally {
                module.callVoid("free_u8_string", CoreArg.Num(ptr))
            }
        }

    override val cursorLine: Int get() = cursor()[0]
    override val cursorColumn: Int get() = cursor()[1]

    private fun cursor(): IntArray {
        if (editor == 0) return intArrayOf(0, 0)
        val out = module.malloc(8)
        if (out == 0) return intArrayOf(0, 0)
        try {
            module.setI32(out, 0)
            module.setI32(out + 4, 0)
            module.callVoid(
                "editor_get_cursor_position",
                CoreArg.Num(editor),
                CoreArg.Num(out),
                CoreArg.Num(out + 4),
            )
            return intArrayOf(module.getI32(out), module.getI32(out + 4))
        } finally {
            module.free(out)
        }
    }

    override val selection: IntArray?
        get() {
            if (editor == 0) return null
            val out = module.malloc(16)
            if (out == 0) return null
            try {
                for (i in 0 until 4) module.setI32(out + i * 4, 0)
                val hasSelection = module.callInt(
                    "editor_get_selection",
                    CoreArg.Num(editor),
                    CoreArg.Num(out),
                    CoreArg.Num(out + 4),
                    CoreArg.Num(out + 8),
                    CoreArg.Num(out + 12),
                )
                if (hasSelection == 0) return null
                return IntArray(4) { module.getI32(out + it * 4) }
            } finally {
                module.free(out)
            }
        }

    private fun payload(name: String, vararg args: CoreArg) {
        if (editor != 0) module.callPayload(name, CoreArg.Num(editor), *args)
    }

    override fun setViewport(width: Int, height: Int) {
        payload("editor_set_viewport", CoreArg.Num(width), CoreArg.Num(height))
    }

    override fun setReadOnly(readOnly: Boolean) {
        payload("editor_set_read_only", CoreArg.Num(if (readOnly) 1 else 0))
    }

    override fun insertText(text: String) {
        if (text.isNotEmpty()) payload("editor_insert_text", CoreArg.Str(text))
    }

    override fun backspace() {
        payload("editor_backspace")
    }

    override fun deleteForward() {
        payload("editor_delete_forward")
    }

    override fun undo() {
        payload("editor_undo")
    }

    override fun redo() {
        payload("editor_redo")
    }

    override fun selectAll() {
        payload("editor_select_all")
    }

    override fun setCursor(line: Int, column: Int) {
        payload("editor_set_cursor_position", CoreArg.Num(line), CoreArg.Num(column))
    }

    override fun setSelection(startLine: Int, startColumn: Int, endLine: Int, endColumn: Int) {
        payload(
            "editor_set_selection",
            CoreArg.Num(startLine),
            CoreArg.Num(startColumn),
            CoreArg.Num(endLine),
            CoreArg.Num(endColumn),
        )
    }

    override fun moveCursor(direction: Int, extendSelection: Boolean) {
        val name = when (direction) {
            0 -> "editor_move_cursor_left"
            1 -> "editor_move_cursor_right"
            2 -> "editor_move_cursor_up"
            3 -> "editor_move_cursor_down"
            else -> return
        }
        payload(name, CoreArg.Num(if (extendSelection) 1 else 0))
    }

    override fun setBatchLineSpans(payload: ByteArray) {
        if (editor != 0) {
            module.callPayloadBytes("editor_set_batch_line_spans", editor, payload)
        }
    }

    override fun registerTextStyle(id: Int, color: Int, backgroundColor: Int, fontStyle: Int) {
        payload(
            "editor_register_text_style",
            CoreArg.Num(id),
            CoreArg.Num(color),
            CoreArg.Num(backgroundColor),
            CoreArg.Num(fontStyle),
        )
    }

    override fun setFoldRegions(payload: ByteArray) {
        if (editor != 0) {
            module.callPayloadBytes("editor_set_fold_regions", editor, payload)
        }
    }

    override fun toggleFold(line: Int) {
        payload("editor_toggle_fold", CoreArg.Num(line))
    }


    override fun setDecorationBatch(kind: DecorationBatchKind, payload: ByteArray?) {
        if (editor == 0) return
        if (payload == null) {
            when (kind) {
                DecorationBatchKind.INLAY_HINTS -> payload("editor_clear_inlay_hints")
                DecorationBatchKind.PHANTOM_TEXTS -> payload("editor_clear_phantom_texts")
                DecorationBatchKind.GUTTER_ICONS -> payload("editor_clear_gutter_icons")
                DecorationBatchKind.CODE_LENS -> payload("editor_clear_codelens")
                DecorationBatchKind.LINKS -> payload("editor_clear_links")
                DecorationBatchKind.DIAGNOSTICS -> payload("editor_clear_diagnostics")
                DecorationBatchKind.SPANS_SYNTAX ->
                    payload("editor_clear_highlights_layer", CoreArg.Num(0))
                DecorationBatchKind.SPANS_SEMANTIC ->
                    payload("editor_clear_highlights_layer", CoreArg.Num(1))
                DecorationBatchKind.SPANS_OVERLAY ->
                    payload("editor_clear_highlights_layer", CoreArg.Num(2))
                DecorationBatchKind.DIFF_CHANGES -> payload("editor_clear_diff")
                DecorationBatchKind.DIFF_SPANS -> Unit
                // No clear-diff-spans-only entry point in the core;
                // documented no-op (see DecorationBatchKind.DIFF_SPANS).
            }
            return
        }
        module.callPayloadBytes(
            when (kind) {
                DecorationBatchKind.INLAY_HINTS -> "editor_set_batch_line_inlay_hints"
                DecorationBatchKind.PHANTOM_TEXTS -> "editor_set_batch_line_phantom_texts"
                DecorationBatchKind.GUTTER_ICONS -> "editor_set_batch_line_gutter_icons"
                DecorationBatchKind.CODE_LENS -> "editor_set_batch_line_codelens"
                DecorationBatchKind.LINKS -> "editor_set_batch_line_links"
                DecorationBatchKind.DIAGNOSTICS -> "editor_set_batch_line_diagnostics"
                DecorationBatchKind.SPANS_SYNTAX,
                DecorationBatchKind.SPANS_SEMANTIC,
                DecorationBatchKind.SPANS_OVERLAY -> "editor_set_batch_line_spans"
                DecorationBatchKind.DIFF_CHANGES -> "editor_set_diff_changes"
                DecorationBatchKind.DIFF_SPANS -> "editor_set_batch_diff_line_spans"
            },
            editor,
            payload,
        )
    }

    override fun setMaxGutterIcons(count: Int) {
        payload("editor_set_max_gutter_icons", CoreArg.Num(count.coerceAtLeast(0)))
    }

    override fun clearAllDecorations() {
        payload("editor_clear_all_decorations")
        // The core's clear-all does not touch diff state; the session
        // contract clears every family, diff included.
        payload("editor_clear_diff")
    }

    override fun setEditorOption(kind: EditorOptionKind, value: Int) {
        payload(
            when (kind) {
                EditorOptionKind.WRAP_MODE -> "editor_set_wrap_mode"
                EditorOptionKind.TAB_SIZE -> "editor_set_tab_size"
                EditorOptionKind.FOLD_ARROW_MODE -> "editor_set_fold_arrow_mode"
                EditorOptionKind.RENDER_WHITESPACE -> "editor_set_render_whitespace"
                EditorOptionKind.RENDER_LINE_BREAKS -> "editor_set_render_line_breaks"
                EditorOptionKind.GUTTER_STICKY -> "editor_set_gutter_sticky"
                EditorOptionKind.GUTTER_VISIBLE -> "editor_set_gutter_visible"
                EditorOptionKind.AUTO_INDENT -> "editor_set_auto_indent_mode"
                EditorOptionKind.INSERT_SPACES -> "editor_set_insert_spaces"
                EditorOptionKind.CURRENT_LINE_MODE ->
                    "editor_set_current_line_render_mode"
                EditorOptionKind.SHOW_SPLIT_LINE -> "editor_set_show_split_line"
                EditorOptionKind.BACKSPACE_UNINDENT ->
                    "editor_set_backspace_unindent"
            },
            CoreArg.Num(value),
        )
    }

    override fun setScrollbarConfig(payload: ByteArray) {
        if (editor != 0) module.callPayloadBytes("editor_set_scrollbar_config", editor, payload)
    }

    override fun setRenderColors(payload: ByteArray) {
        if (editor != 0) {
            module.callPayloadBytes("editor_set_editor_render_colors", editor, payload)
        }
    }

    override fun searchAction(kind: SearchActionKind, payload: ByteArray?) {
        if (editor == 0) return
        when (kind) {
            SearchActionKind.SEARCH ->
                module.callPayloadBytes("editor_search", editor, payload ?: ByteArray(0))
            SearchActionKind.FIND_NEXT -> payload("editor_find_next_search_match")
            SearchActionKind.FIND_PREVIOUS -> payload("editor_find_previous_search_match")
            SearchActionKind.REPLACE_CURRENT -> module.callPayloadBytes(
                "editor_replace_current_search_match",
                editor,
                payload ?: ByteArray(0),
            )
            SearchActionKind.REPLACE_ALL -> module.callPayloadBytes(
                "editor_replace_all_search_matches",
                editor,
                payload ?: ByteArray(0),
            )
            SearchActionKind.CLEAR -> payload("editor_clear_search")
        }
    }

    override fun searchStatePayload(): ByteArray? {
        if (editor == 0) return null
        return module.callPayload("editor_get_search_state", CoreArg.Num(editor))
    }

    override fun renderModel(): CoreRenderModel? {
        if (editor == 0) return null
        return decodeRenderModelOrNull(
            module.callPayload("editor_build_render_model", CoreArg.Num(editor)),
        )
    }

    // Dispatch primitives: kind ordinals are the Kotlin enums in
    // NativeEditorSession.kt; closed sessions (editor == 0) return
    // null/0 without calling into the freed core handles. Command
    // results are the core EditorActionResult payload.

    private fun commandPayload(name: String, vararg args: CoreArg): ByteArray? =
        if (editor == 0) null else module.callPayload(name, CoreArg.Num(editor), *args)

    override fun editorCommand(
        kind: EditorCommandKind,
        a: Int,
        b: Int,
        c: Int,
        d: Int,
    ): ByteArray? {
        val line = CoreArg.Num(a.coerceAtLeast(0))
        val column = CoreArg.Num(b.coerceAtLeast(0))
        return when (kind) {
            EditorCommandKind.SCROLL_TO_LINE ->
                commandPayload("editor_scroll_to_line", line, CoreArg.Num(b))
            EditorCommandKind.GOTO_POSITION ->
                commandPayload("editor_goto_position", line, column)
            EditorCommandKind.ENSURE_CURSOR_VISIBLE ->
                commandPayload("editor_ensure_cursor_visible")
            EditorCommandKind.TICK_ANIMATIONS ->
                commandPayload("editor_tick_animations")
            EditorCommandKind.UPDATE_POINTER_MODIFIERS ->
                commandPayload("editor_update_pointer_modifiers", CoreArg.Num(a))
            EditorCommandKind.FOLD_AT -> commandPayload("editor_fold_at", line)
            EditorCommandKind.UNFOLD_AT -> commandPayload("editor_unfold_at", line)
            EditorCommandKind.FOLD_ALL -> commandPayload("editor_fold_all")
            EditorCommandKind.UNFOLD_ALL -> commandPayload("editor_unfold_all")
            EditorCommandKind.MOVE_LINE_UP -> commandPayload("editor_move_line_up")
            EditorCommandKind.MOVE_LINE_DOWN -> commandPayload("editor_move_line_down")
            EditorCommandKind.COPY_LINE_UP -> commandPayload("editor_copy_line_up")
            EditorCommandKind.COPY_LINE_DOWN -> commandPayload("editor_copy_line_down")
            EditorCommandKind.DELETE_LINE -> commandPayload("editor_delete_line")
            EditorCommandKind.INSERT_LINE_ABOVE ->
                commandPayload("editor_insert_line_above")
            EditorCommandKind.INSERT_LINE_BELOW ->
                commandPayload("editor_insert_line_below")
            EditorCommandKind.MOVE_CURSOR_TO_LINE_START ->
                commandPayload("editor_move_cursor_to_line_start", CoreArg.Num(a))
            EditorCommandKind.MOVE_CURSOR_TO_LINE_END ->
                commandPayload("editor_move_cursor_to_line_end", CoreArg.Num(a))
            EditorCommandKind.CLEAR_HIGHLIGHTS ->
                commandPayload("editor_clear_highlights")
            EditorCommandKind.CLEAR_DOCUMENT_HIGHLIGHTS ->
                commandPayload("editor_clear_document_highlights")
            EditorCommandKind.CLEAR_GUIDES -> commandPayload("editor_clear_guides")
            EditorCommandKind.CLEAR_MATCHED_BRACKETS ->
                commandPayload("editor_clear_matched_brackets")
            EditorCommandKind.CLEAR_LINE_SPANS ->
                commandPayload("editor_clear_line_spans", line, CoreArg.Num(b))
            EditorCommandKind.ON_FONT_METRICS_CHANGED ->
                commandPayload("editor_on_font_metrics_changed")
            EditorCommandKind.LINKED_EDITING_NEXT ->
                commandPayload("editor_linked_editing_next")
            EditorCommandKind.LINKED_EDITING_PREV ->
                commandPayload("editor_linked_editing_prev")
            EditorCommandKind.CANCEL_LINKED_EDITING ->
                commandPayload("editor_cancel_linked_editing")
            EditorCommandKind.DELETE_TEXT -> commandPayload(
                "editor_delete_text",
                line,
                column,
                CoreArg.Num(c.coerceAtLeast(0)),
                CoreArg.Num(d.coerceAtLeast(0)),
            )
            EditorCommandKind.SET_MATCHED_BRACKETS -> commandPayload(
                "editor_set_matched_brackets",
                line,
                column,
                CoreArg.Num(c.coerceAtLeast(0)),
                CoreArg.Num(d.coerceAtLeast(0)),
            )
            EditorCommandKind.CLEAR_HIGHLIGHTS_LAYER ->
                commandPayload("editor_clear_highlights_layer", CoreArg.Num(a))
        }
    }

    override fun editorFloatCommand(
        kind: EditorFloatCommandKind,
        x: Float,
        y: Float,
    ): ByteArray? = when (kind) {
        EditorFloatCommandKind.SET_SCROLL ->
            commandPayload("editor_set_scroll", CoreArg.Flt(x), CoreArg.Flt(y))
        EditorFloatCommandKind.SET_SCALE ->
            commandPayload("editor_set_scale", CoreArg.Flt(x))
        EditorFloatCommandKind.SET_LINE_SPACING ->
            commandPayload("editor_set_line_spacing", CoreArg.Flt(x), CoreArg.Flt(y))
        EditorFloatCommandKind.SET_CONTENT_START_PADDING ->
            commandPayload("editor_set_content_start_padding", CoreArg.Flt(x))
    }

    override fun editorPayloadCommand(
        kind: EditorPayloadCommandKind,
        payload: ByteArray?,
    ): ByteArray? {
        if (editor == 0) return null
        if (kind == EditorPayloadCommandKind.SET_BRACKET_PAIRS ||
            kind == EditorPayloadCommandKind.SET_AUTO_CLOSING_PAIRS
        ) {
            // Pair payloads decode into parallel UTF-32 arrays;
            // malformed bytes are a documented no-op.
            val (opens, closes) = decodeCodePointPairsPayload(payload) ?: return null
            val openPtr = writeCodePoints(opens)
            val closePtr = writeCodePoints(closes)
            try {
                return commandPayload(
                    if (kind == EditorPayloadCommandKind.SET_BRACKET_PAIRS) {
                        "editor_set_bracket_pairs"
                    } else {
                        "editor_set_auto_closing_pairs"
                    },
                    CoreArg.Num(openPtr),
                    CoreArg.Num(closePtr),
                    CoreArg.Num(opens.size),
                )
            } finally {
                if (openPtr != 0) module.free(openPtr)
                if (closePtr != 0) module.free(closePtr)
            }
        }
        return module.callPayloadBytes(
            when (kind) {
                EditorPayloadCommandKind.HANDLE_GESTURE_EVENT ->
                    "editor_handle_gesture_event"
                EditorPayloadCommandKind.SET_KEYMAP -> "editor_set_keymap"
                EditorPayloadCommandKind.APPLY_TEXT_EDITS -> "editor_apply_text_edits"
                EditorPayloadCommandKind.START_LINKED_EDITING ->
                    "editor_start_linked_editing"
                EditorPayloadCommandKind.IME_APPLY_COMMANDS ->
                    "editor_ime_apply_commands"
                EditorPayloadCommandKind.IME_APPLY_TEXT_UPDATES ->
                    "editor_ime_apply_text_updates"
                EditorPayloadCommandKind.SET_HANDLE_CONFIG ->
                    "editor_set_handle_config"
                EditorPayloadCommandKind.SET_RANGE_EFFECT_STYLES ->
                    "editor_set_editor_range_effect_styles"
                EditorPayloadCommandKind.SET_INDENT_GUIDES ->
                    "editor_set_indent_guides"
                EditorPayloadCommandKind.SET_BRACKET_GUIDES ->
                    "editor_set_bracket_guides"
                EditorPayloadCommandKind.SET_FLOW_GUIDES -> "editor_set_flow_guides"
                EditorPayloadCommandKind.SET_SEPARATOR_GUIDES ->
                    "editor_set_separator_guides"
                EditorPayloadCommandKind.SET_BATCH_DOCUMENT_HIGHLIGHTS ->
                    "editor_set_batch_line_document_highlights"
                EditorPayloadCommandKind.SET_LINE_DOCUMENT_HIGHLIGHTS ->
                    "editor_set_line_document_highlights"
                EditorPayloadCommandKind.SET_LINE_SPANS -> "editor_set_line_spans"
                EditorPayloadCommandKind.SET_LINE_INLAY_HINTS ->
                    "editor_set_line_inlay_hints"
                EditorPayloadCommandKind.SET_LINE_PHANTOM_TEXTS ->
                    "editor_set_line_phantom_texts"
                EditorPayloadCommandKind.SET_LINE_GUTTER_ICONS ->
                    "editor_set_line_gutter_icons"
                EditorPayloadCommandKind.SET_LINE_CODELENS ->
                    "editor_set_line_codelens"
                EditorPayloadCommandKind.SET_LINE_LINKS -> "editor_set_line_links"
                EditorPayloadCommandKind.SET_LINE_DIAGNOSTICS ->
                    "editor_set_line_diagnostics"
                EditorPayloadCommandKind.REGISTER_BATCH_TEXT_STYLES ->
                    "editor_register_batch_text_styles"
                // Handled above; unreachable, kept for exhaustiveness.
                EditorPayloadCommandKind.SET_BRACKET_PAIRS,
                EditorPayloadCommandKind.SET_AUTO_CLOSING_PAIRS ->
                    return null
            },
            editor,
            payload ?: ByteArray(0),
        )
    }

    /** UTF-32 code points into core memory; 0 for an empty list. Caller frees. */
    private fun writeCodePoints(codePoints: IntArray): Int {
        if (codePoints.isEmpty()) return 0
        val ptr = module.malloc(codePoints.size * 4)
        check(ptr != 0) { "SweetEditor core _malloc failed for bracket pairs" }
        codePoints.forEachIndexed { index, cp -> module.setI32(ptr + index * 4, cp) }
        return ptr
    }

    override fun editorTextCommand(
        kind: EditorTextCommandKind,
        text: String?,
        a: Int,
        b: Int,
        c: Int,
        d: Int,
    ): ByteArray? = when (kind) {
        // Only HANDLE_KEY_EVENT accepts null text (special keys, sent
        // as a null char*); other kinds treat null as empty text.
        EditorTextCommandKind.REPLACE_TEXT -> commandPayload(
            "editor_replace_text",
            CoreArg.Num(a.coerceAtLeast(0)),
            CoreArg.Num(b.coerceAtLeast(0)),
            CoreArg.Num(c.coerceAtLeast(0)),
            CoreArg.Num(d.coerceAtLeast(0)),
            CoreArg.Str(text ?: ""),
        )
        EditorTextCommandKind.INSERT_SNIPPET ->
            commandPayload("editor_insert_snippet", CoreArg.Str(text ?: ""))
        EditorTextCommandKind.COMPUTE_DIFF ->
            commandPayload("editor_compute_diff", CoreArg.Str(text ?: ""))
        EditorTextCommandKind.HANDLE_KEY_EVENT -> commandPayload(
            "editor_handle_key_event",
            CoreArg.Num(a),
            if (text == null) CoreArg.Num(0) else CoreArg.Str(text),
            CoreArg.Num(b),
        )
    }

    override fun editorQueryInt(kind: EditorQueryKind, a: Int, b: Int): Int {
        if (editor == 0) return 0
        return when (kind) {
            EditorQueryKind.CAN_UNDO ->
                module.callInt("editor_can_undo", CoreArg.Num(editor))
            EditorQueryKind.CAN_REDO ->
                module.callInt("editor_can_redo", CoreArg.Num(editor))
            EditorQueryKind.IS_READ_ONLY ->
                module.callInt("editor_is_read_only", CoreArg.Num(editor))
            EditorQueryKind.AUTO_INDENT_MODE ->
                module.callInt("editor_get_auto_indent_mode", CoreArg.Num(editor))
            EditorQueryKind.IS_LINE_VISIBLE -> module.callInt(
                "editor_is_line_visible",
                CoreArg.Num(editor),
                CoreArg.Num(a.coerceAtLeast(0)),
            )
            EditorQueryKind.IS_IN_LINKED_EDITING ->
                module.callInt("editor_is_in_linked_editing", CoreArg.Num(editor))
            EditorQueryKind.DOCUMENT_LINE_COUNT ->
                if (document == 0) {
                    0
                } else {
                    module.callInt("get_document_line_count", CoreArg.Num(document))
                }
            else -> 0
        }
    }

    override fun editorQueryText(kind: EditorQueryKind, a: Int, b: Int): String? {
        if (editor == 0) return null
        // Ownership differs per entry point (c_api.h): selected text
        // and word-at-cursor are borrowed core buffers (no free
        // documented), link target and document line are
        // caller-owned (free_u8_string).
        val (ptr, owned) = when (kind) {
            EditorQueryKind.SELECTED_TEXT ->
                module.callInt("editor_get_selected_text", CoreArg.Num(editor)) to false
            EditorQueryKind.WORD_AT_CURSOR ->
                module.callInt("editor_get_word_at_cursor", CoreArg.Num(editor)) to false
            EditorQueryKind.LINK_TARGET_AT -> module.callInt(
                "editor_get_link_target_at",
                CoreArg.Num(editor),
                CoreArg.Num(a.coerceAtLeast(0)),
                CoreArg.Num(b.coerceAtLeast(0)),
            ) to true
            EditorQueryKind.DOCUMENT_LINE_TEXT ->
                if (document == 0) {
                    return null
                } else {
                    module.callInt(
                        "get_document_line_utf8",
                        CoreArg.Num(document),
                        CoreArg.Num(a.coerceAtLeast(0)),
                    ) to true
                }
            else -> return null
        }
        if (ptr == 0) return null
        try {
            return module.utf8ToString(ptr)
        } finally {
            if (owned) module.callVoid("free_u8_string", CoreArg.Num(ptr))
        }
    }

    override fun editorQueryPayload(
        kind: EditorQueryKind,
        a: Long,
        b: Long,
        c: Long,
        d: Long,
    ): ByteArray? {
        // 64-bit IME ids/offsets cross ccall as 32-bit numbers on
        // wasm32 (see editorQueryPayload KDoc).
        return when (kind) {
            EditorQueryKind.LAYOUT_METRICS ->
                commandPayload("editor_get_layout_metrics")
            EditorQueryKind.SCROLL_METRICS ->
                commandPayload("editor_get_scroll_metrics")
            EditorQueryKind.IME_BEGIN_SESSION ->
                commandPayload("editor_ime_begin_session", CoreArg.Num(a.toInt()))
            EditorQueryKind.IME_END_SESSION ->
                commandPayload("editor_ime_end_session", CoreArg.Num(a.toInt()))
            EditorQueryKind.IME_STATE ->
                commandPayload("editor_ime_get_state", CoreArg.Num(a.toInt()))
            EditorQueryKind.IME_CONTEXT -> commandPayload(
                "editor_ime_get_context",
                CoreArg.Num(a.toInt()),
                CoreArg.Num(b.toInt()),
                CoreArg.Num(c.toInt()),
                CoreArg.Num(d.toInt()),
            )
            else -> null
        }
    }

    override fun editorQueryFloats(kind: EditorQueryKind, a: Int, b: Int): FloatArray? {
        if (editor == 0) return null
        val name = when (kind) {
            EditorQueryKind.CURSOR_RECT -> "editor_get_cursor_rect"
            EditorQueryKind.POSITION_RECT -> "editor_get_position_rect"
            else -> return null
        }
        val out = module.malloc(12)
        if (out == 0) return null
        try {
            for (i in 0 until 3) module.setF32(out + i * 4, 0f)
            if (kind == EditorQueryKind.CURSOR_RECT) {
                module.callVoid(
                    name,
                    CoreArg.Num(editor),
                    CoreArg.Num(out),
                    CoreArg.Num(out + 4),
                    CoreArg.Num(out + 8),
                )
            } else {
                module.callVoid(
                    name,
                    CoreArg.Num(editor),
                    CoreArg.Num(a.coerceAtLeast(0)),
                    CoreArg.Num(b.coerceAtLeast(0)),
                    CoreArg.Num(out),
                    CoreArg.Num(out + 4),
                    CoreArg.Num(out + 8),
                )
            }
            return FloatArray(3) { module.getF32(out + it * 4) }
        } finally {
            module.free(out)
        }
    }

    override fun editorQueryInts(kind: EditorQueryKind, a: Int, b: Int): IntArray? {
        if (editor == 0) return null
        val count = when (kind) {
            EditorQueryKind.VISIBLE_LINE_RANGE -> 2
            EditorQueryKind.WORD_RANGE_AT_CURSOR -> 4
            else -> return null
        }
        val out = module.malloc(count * 4)
        if (out == 0) return null
        try {
            for (i in 0 until count) module.setI32(out + i * 4, if (i == 1) -1 else 0)
            module.callVoid(
                if (kind == EditorQueryKind.VISIBLE_LINE_RANGE) {
                    "editor_get_visible_line_range"
                } else {
                    "editor_get_word_range_at_cursor"
                },
                CoreArg.Num(editor),
                *Array(count) { CoreArg.Num(out + it * 4) },
            )
            return IntArray(count) { module.getI32(out + it * 4) }
        } finally {
            module.free(out)
        }
    }

    override fun close() {
        val editorToFree = editor
        val documentToFree = document
        editor = 0
        document = 0
        if (editorToFree != 0) {
            module.callVoid("free_editor", CoreArg.Num(editorToFree))
            // Callback table entries are retained by the editor; they may
            // only be removed after free_editor completes.
            module.removeFunctions(callbacks)
        }
        if (documentToFree != 0) {
            module.callVoid("free_document", CoreArg.Num(documentToFree))
        }
    }
}

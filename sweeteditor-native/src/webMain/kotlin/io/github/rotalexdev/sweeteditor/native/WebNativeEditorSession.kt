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

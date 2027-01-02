package io.github.rotalexdev.sweeteditor.native

import androidx.annotation.Keep

import io.github.rotalexdev.sweeteditor.core.CoreRenderModel
import io.github.rotalexdev.sweeteditor.core.EditorOptions

/**
 * JNI declarations for the shim in src/main/cpp/sweeteditor_jni.cpp, which
 * wraps the real MIT core C API. Duplicated per source set (androidMain /
 * jvmMain) following the existing pattern instead of an intermediate
 * source set, so each target's declarations stay next to its loader.
 * Calls are only made after a successful library load, never unguarded.
 */
// @Keep: JNI symbols are name-based; R8 must not rename this object
// or its external methods in minified consumers (see consumer-rules.pro).
@Keep
internal object NativeJni {
    external fun createDocument(text: String): Long
    external fun documentText(handle: Long): String?
    external fun freeDocument(handle: Long)

    external fun createSession(text: String, measurer: NativeTextMeasurer, options: ByteArray): Long
    external fun sessionText(handle: Long): String?
    external fun sessionCursor(handle: Long): IntArray?
    external fun sessionSelection(handle: Long): IntArray?
    external fun sessionSetViewport(handle: Long, width: Int, height: Int)
    external fun sessionSetReadOnly(handle: Long, readOnly: Boolean)
    external fun sessionInsertText(handle: Long, text: String)
    external fun sessionBackspace(handle: Long)
    external fun sessionDeleteForward(handle: Long)
    external fun sessionUndo(handle: Long)
    external fun sessionRedo(handle: Long)
    external fun sessionSelectAll(handle: Long)
    external fun sessionSetCursor(handle: Long, line: Int, column: Int)
    external fun sessionSetSelection(
        handle: Long,
        startLine: Int,
        startColumn: Int,
        endLine: Int,
        endColumn: Int,
    )
    external fun sessionMoveCursor(handle: Long, direction: Int, extendSelection: Boolean)
    external fun sessionSetBatchLineSpans(handle: Long, payload: ByteArray)
    external fun sessionRegisterTextStyle(
        handle: Long,
        id: Int,
        color: Int,
        backgroundColor: Int,
        fontStyle: Int,
    )
    external fun sessionSetFoldRegions(handle: Long, payload: ByteArray)
    external fun sessionToggleFold(handle: Long, line: Int)
    external fun sessionDecorationBatch(handle: Long, kind: Int, payload: ByteArray?)
    external fun sessionSetMaxGutterIcons(handle: Long, count: Int)
    external fun sessionClearAllDecorations(handle: Long)
    external fun sessionSetEditorOption(handle: Long, kind: Int, value: Int)
    external fun sessionSetScrollbarConfig(handle: Long, payload: ByteArray)
    external fun sessionSetRenderColors(handle: Long, payload: ByteArray)
    external fun sessionSearchAction(handle: Long, kind: Int, payload: ByteArray?)
    external fun sessionSearchState(handle: Long): ByteArray?
    external fun sessionEditorCommand(
        handle: Long, kind: Int, a: Int, b: Int, c: Int, d: Int,
    ): ByteArray?
    external fun sessionEditorFloatCommand(
        handle: Long, kind: Int, x: Float, y: Float,
    ): ByteArray?
    external fun sessionEditorPayloadCommand(
        handle: Long, kind: Int, payload: ByteArray?,
    ): ByteArray?
    external fun sessionEditorTextCommand(
        handle: Long, kind: Int, text: String?, a: Int, b: Int, c: Int, d: Int,
    ): ByteArray?
    external fun sessionEditorQueryInt(handle: Long, kind: Int, a: Int, b: Int): Int
    external fun sessionEditorQueryText(handle: Long, kind: Int, a: Int, b: Int): String?
    external fun sessionEditorQueryPayload(
        handle: Long, kind: Int, a: Long, b: Long, c: Long, d: Long,
    ): ByteArray?
    external fun sessionEditorQueryFloats(
        handle: Long, kind: Int, a: Int, b: Int,
    ): FloatArray?
    external fun sessionEditorQueryInts(handle: Long, kind: Int, a: Int, b: Int): IntArray?
    external fun sessionRenderModel(handle: Long): ByteArray?
    external fun freeSession(handle: Long)
}

internal class JniNativeBridge : NativeDocumentBridge {
    override val available: Boolean get() = loadNativeLibrary().available
    override fun createDocument(text: String): Long =
        if (available) NativeJni.createDocument(text) else 0L
    override fun documentText(handle: Long): String? =
        if (available && handle != 0L) NativeJni.documentText(handle) else null
    override fun freeDocument(handle: Long) {
        if (available && handle != 0L) NativeJni.freeDocument(handle)
    }
}

/** Android bridge over the JNI shim; see the expect declaration for the contract. */
public actual fun nativeBridge(): NativeDocumentBridge = JniNativeBridge()

/**
 * [NativeEditorSession] over one native wrapper handle (editor + document
 * + measurer global ref, owned by the C++ shim).
 *
 * Why the closed flag lives here: after [close] the handle is freed
 * natively, so every entry point must refuse to pass it back across JNI;
 * getters then return empty/zero/null and mutations no-op.
 */
internal class JniNativeEditorSession(private var handle: Long) : NativeEditorSession {
    override val text: String
        get() = if (handle != 0L) NativeJni.sessionText(handle) ?: "" else ""

    override val cursorLine: Int
        get() = cursor()[0]

    override val cursorColumn: Int
        get() = cursor()[1]

    override val selection: IntArray?
        get() = if (handle != 0L) NativeJni.sessionSelection(handle) else null

    private fun cursor(): IntArray =
        if (handle != 0L) NativeJni.sessionCursor(handle) ?: intArrayOf(0, 0)
        else intArrayOf(0, 0)

    override fun setViewport(width: Int, height: Int) {
        if (handle != 0L) NativeJni.sessionSetViewport(handle, width, height)
    }

    override fun setReadOnly(readOnly: Boolean) {
        if (handle != 0L) NativeJni.sessionSetReadOnly(handle, readOnly)
    }

    override fun insertText(text: String) {
        if (handle != 0L && text.isNotEmpty()) NativeJni.sessionInsertText(handle, text)
    }

    override fun backspace() {
        if (handle != 0L) NativeJni.sessionBackspace(handle)
    }

    override fun deleteForward() {
        if (handle != 0L) NativeJni.sessionDeleteForward(handle)
    }

    override fun undo() {
        if (handle != 0L) NativeJni.sessionUndo(handle)
    }

    override fun redo() {
        if (handle != 0L) NativeJni.sessionRedo(handle)
    }

    override fun selectAll() {
        if (handle != 0L) NativeJni.sessionSelectAll(handle)
    }

    override fun setCursor(line: Int, column: Int) {
        if (handle != 0L) NativeJni.sessionSetCursor(handle, line, column)
    }

    override fun setSelection(startLine: Int, startColumn: Int, endLine: Int, endColumn: Int) {
        if (handle != 0L) {
            NativeJni.sessionSetSelection(handle, startLine, startColumn, endLine, endColumn)
        }
    }

    override fun moveCursor(direction: Int, extendSelection: Boolean) {
        if (handle != 0L) NativeJni.sessionMoveCursor(handle, direction, extendSelection)
    }

    override fun setBatchLineSpans(payload: ByteArray) {
        if (handle != 0L) NativeJni.sessionSetBatchLineSpans(handle, payload)
    }

    override fun registerTextStyle(id: Int, color: Int, backgroundColor: Int, fontStyle: Int) {
        if (handle != 0L) NativeJni.sessionRegisterTextStyle(handle, id, color, backgroundColor, fontStyle)
    }

    override fun setFoldRegions(payload: ByteArray) {
        if (handle != 0L) NativeJni.sessionSetFoldRegions(handle, payload)
    }

    override fun toggleFold(line: Int) {
        if (handle != 0L) NativeJni.sessionToggleFold(handle, line)
    }

    override fun setDecorationBatch(kind: DecorationBatchKind, payload: ByteArray?) {
        if (handle != 0L) NativeJni.sessionDecorationBatch(handle, kind.ordinal, payload)
    }

    override fun setMaxGutterIcons(count: Int) {
        if (handle != 0L) NativeJni.sessionSetMaxGutterIcons(handle, count.coerceAtLeast(0))
    }

    override fun clearAllDecorations() {
        if (handle != 0L) NativeJni.sessionClearAllDecorations(handle)
    }

    override fun setEditorOption(kind: EditorOptionKind, value: Int) {
        if (handle != 0L) NativeJni.sessionSetEditorOption(handle, kind.ordinal, value)
    }

    override fun setScrollbarConfig(payload: ByteArray) {
        if (handle != 0L) NativeJni.sessionSetScrollbarConfig(handle, payload)
    }

    override fun setRenderColors(payload: ByteArray) {
        if (handle != 0L) NativeJni.sessionSetRenderColors(handle, payload)
    }

    override fun searchAction(kind: SearchActionKind, payload: ByteArray?) {
        if (handle != 0L) NativeJni.sessionSearchAction(handle, kind.ordinal, payload)
    }

    override fun searchStatePayload(): ByteArray? =
        if (handle != 0L) NativeJni.sessionSearchState(handle) else null

    // Dispatch primitives: closed sessions never pass the freed
    // handle back across JNI (no-op / 0 / null), mirroring every
    // other entry point above.
    override fun editorCommand(
        kind: EditorCommandKind,
        a: Int,
        b: Int,
        c: Int,
        d: Int,
    ): ByteArray? =
        if (handle != 0L) NativeJni.sessionEditorCommand(handle, kind.ordinal, a, b, c, d)
        else null

    override fun editorFloatCommand(
        kind: EditorFloatCommandKind,
        x: Float,
        y: Float,
    ): ByteArray? =
        if (handle != 0L) NativeJni.sessionEditorFloatCommand(handle, kind.ordinal, x, y)
        else null

    override fun editorPayloadCommand(
        kind: EditorPayloadCommandKind,
        payload: ByteArray?,
    ): ByteArray? =
        if (handle != 0L) NativeJni.sessionEditorPayloadCommand(handle, kind.ordinal, payload)
        else null

    override fun editorTextCommand(
        kind: EditorTextCommandKind,
        text: String?,
        a: Int,
        b: Int,
        c: Int,
        d: Int,
    ): ByteArray? =
        if (handle != 0L) {
            NativeJni.sessionEditorTextCommand(handle, kind.ordinal, text, a, b, c, d)
        } else {
            null
        }

    override fun editorQueryInt(kind: EditorQueryKind, a: Int, b: Int): Int =
        if (handle != 0L) NativeJni.sessionEditorQueryInt(handle, kind.ordinal, a, b) else 0

    override fun editorQueryText(kind: EditorQueryKind, a: Int, b: Int): String? =
        if (handle != 0L) NativeJni.sessionEditorQueryText(handle, kind.ordinal, a, b)
        else null

    override fun editorQueryPayload(
        kind: EditorQueryKind,
        a: Long,
        b: Long,
        c: Long,
        d: Long,
    ): ByteArray? =
        if (handle != 0L) {
            NativeJni.sessionEditorQueryPayload(handle, kind.ordinal, a, b, c, d)
        } else {
            null
        }

    override fun editorQueryFloats(kind: EditorQueryKind, a: Int, b: Int): FloatArray? =
        if (handle != 0L) NativeJni.sessionEditorQueryFloats(handle, kind.ordinal, a, b)
        else null

    override fun editorQueryInts(kind: EditorQueryKind, a: Int, b: Int): IntArray? =
        if (handle != 0L) NativeJni.sessionEditorQueryInts(handle, kind.ordinal, a, b)
        else null

    override fun renderModel(): CoreRenderModel? =
        if (handle != 0L) decodeRenderModelOrNull(NativeJni.sessionRenderModel(handle)) else null

    override fun close() {
        val toFree = handle
        handle = 0L
        if (toFree != 0L) NativeJni.freeSession(toFree)
    }
}

/** Android session over the JNI shim; throws when the native library fails to load (see expect). */
public actual fun createNativeEditorSession(
    initialText: String,
    measurer: NativeTextMeasurer,
    options: EditorOptions,
): NativeEditorSession? {
    val load = loadNativeLibrary()
    check(load.available) {
        "SweetEditor native library failed to load: ${load.detail}. " +
            "There is no Kotlin fallback engine; fix the native packaging."
    }
    val handle = NativeJni.createSession(initialText, measurer, encodeEditorOptions(options))
    check(handle != 0L) {
        "SweetEditor native session creation failed (create_editor/create_document returned null)."
    }
    return JniNativeEditorSession(handle)
}

package io.github.rotalexdev.sweeteditor.core

/** Caret position, 0-based line/column in UTF-16 code units (matches Kotlin String and the MIT core). */
public data class Cursor(val line: Int, val col: Int)

/** Clipboard abstraction; platform UI supplies the real one, tests use [InMemoryClipboard]. */
public interface EditorClipboard {
    public fun read(): String?
    public fun write(text: String)
}

public class InMemoryClipboard : EditorClipboard {
    private var value: String? = null
    override fun read(): String? = value
    override fun write(text: String) { value = text }
}

/**
 * Editable basics on [SweetEditorState]: insert/delete/replace, caret moves,
 * selection, copy/cut/paste through [EditorClipboard], undo/redo.
 * All edits are no-ops when [SweetEditorState.readOnly] is true.
 * Undo is snapshot-based (bounded), sufficient for v1 editing; the native
 * core's own undo takes over once it is linked.
 */
public class EditorHistory(private val limit: Int = 512) {
    private val undoStack = ArrayDeque<EditorDocument>()
    private val redoStack = ArrayDeque<EditorDocument>()
    public fun push(doc: EditorDocument) {
        undoStack.addLast(doc)
        while (undoStack.size > limit) undoStack.removeFirst()
        redoStack.clear()
    }
    public fun undo(current: EditorDocument): EditorDocument? {
        val prev = undoStack.removeLastOrNull() ?: return null
        redoStack.addLast(current); return prev
    }
    public fun redo(current: EditorDocument): EditorDocument? {
        val next = redoStack.removeLastOrNull() ?: return null
        undoStack.addLast(current); return next
    }
    public val canUndo: Boolean get() = undoStack.isNotEmpty()
    public val canRedo: Boolean get() = redoStack.isNotEmpty()
}

internal fun EditorDocument.offsetOf(line: Int, col: Int): Int {
    val l = line.coerceIn(0, lines.lastIndex.coerceAtLeast(0))
    var off = 0
    for (i in 0 until l) off += lines[i].length + 1
    return off + col.coerceIn(0, lines.getOrElse(l) { "" }.length)
}

internal fun EditorDocument.cursorAt(offset: Int): Cursor {
    var rest = offset.coerceIn(0, text.length)
    for ((i, line) in lines.withIndex()) {
        if (rest <= line.length) return Cursor(i, rest)
        rest -= line.length + 1
    }
    return Cursor(lines.lastIndex.coerceAtLeast(0), lines.lastOrNull()?.length ?: 0)
}

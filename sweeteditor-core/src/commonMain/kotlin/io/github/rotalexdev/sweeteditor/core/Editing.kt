package io.github.rotalexdev.sweeteditor.core

/** Caret position, 0-based line/column in UTF-16 code units (matches Kotlin String and the compiled core). */
public data class Cursor(val line: Int, val col: Int)

/** Clipboard abstraction; platform UI supplies the real one, tests use [InMemoryClipboard]. */
public interface EditorClipboard {
    public fun read(): String?
    public fun write(text: String)
}

/** In-memory [EditorClipboard] for tests and headless hosts. */
public class InMemoryClipboard : EditorClipboard {
    private var value: String? = null
    override fun read(): String? = value
    override fun write(text: String) { value = text }
}

// Snapshot coordinate conversions only. Editing, undo/redo and layout
// live in the compiled core session; nothing here mutates a document.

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

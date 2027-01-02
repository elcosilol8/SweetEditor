package io.github.rotalexdev.sweeteditor.core

/** Caret position, 0-based line/column in UTF-16 code units (matches Kotlin String and the compiled core). */
public data class Cursor(val line: Int, val col: Int)

/** Clipboard abstraction; platform UI supplies the real one, tests use [InMemoryClipboard]. */
public interface EditorClipboard {
    /** Current clipboard text, or null when empty or not text. */
    public fun read(): String?

    /** Replace the clipboard contents with [text] (copy/cut). */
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

/**
 * Previous word boundary from [cursor], for Ctrl/Cmd+Left.
 * Why host-side: the core moves by character/line, while word jumps
 * are a snapshot convention (identifier runs, then punctuation runs,
 * whitespace skipped); the view still applies the result through the
 * core session, so the document truth never leaves the core.
 */
public fun EditorDocument.wordBoundaryBefore(cursor: Cursor): Cursor {
    var offset = offsetOf(cursor.line, cursor.col)
    if (offset == 0) return Cursor(0, 0)
    offset--
    while (offset > 0 && text[offset].isWhitespace()) offset--
    if (text[offset].isWhitespace()) return cursorAt(offset)
    val word = text[offset].isLetterOrDigit() || text[offset] == '_'
    while (offset > 0) {
        val c = text[offset - 1]
        if (c.isWhitespace() || (c.isLetterOrDigit() || c == '_') != word) break
        offset--
    }
    return cursorAt(offset)
}

/** Next word boundary from [cursor], for Ctrl/Cmd+Right. See [wordBoundaryBefore]. */
public fun EditorDocument.wordBoundaryAfter(cursor: Cursor): Cursor {
    var offset = offsetOf(cursor.line, cursor.col)
    if (offset >= text.length) return cursorAt(text.length)
    while (offset < text.length && text[offset].isWhitespace()) offset++
    if (offset >= text.length) return cursorAt(text.length)
    val word = text[offset].isLetterOrDigit() || text[offset] == '_'
    while (offset < text.length) {
        val c = text[offset]
        if (c.isWhitespace() || (c.isLetterOrDigit() || c == '_') != word) break
        offset++
    }
    return cursorAt(offset)
}

/**
 * Caret after moving [pages] viewports of [pageLines] lines from
 * [cursor] (PageUp/PageDown), column preserved and clamped to the
 * target line. A page is at least one line, so the key always moves
 * unless already at the document edge.
 */
public fun EditorDocument.pageCursor(cursor: Cursor, pages: Int, pageLines: Int): Cursor {
    val step = pages * pageLines.coerceAtLeast(1)
    val line = (cursor.line + step).coerceIn(0, lines.lastIndex.coerceAtLeast(0))
    return Cursor(line, cursor.col.coerceIn(0, lines.getOrElse(line) { "" }.length))
}

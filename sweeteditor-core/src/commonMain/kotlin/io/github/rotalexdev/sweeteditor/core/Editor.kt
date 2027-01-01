package io.github.rotalexdev.sweeteditor.core

public data class EditorDocument(val text: String, val languageId: String? = null, val version: Long = 0) {
    public val lines: List<String> = text.split("\n")
}
public enum class TokenKind { KEYWORD, STRING, NUMBER, COMMENT, TYPE, PLAIN }
public data class SyntaxSpan(val line: Int, val start: Int, val end: Int, val kind: TokenKind)
public data class FoldRange(val startLine: Int, val endLine: Int)
public data class Selection(val startLine: Int, val startCol: Int, val endLine: Int, val endCol: Int) {
    public fun textIn(doc: EditorDocument): String {
        val (a,b) = if (startLine<endLine || (startLine==endLine && startCol<=endCol)) this to null else Selection(endLine,endCol,startLine,startCol) to null
        if (a.startLine==a.endLine) return doc.lines.getOrElse(a.startLine){""}.substring(a.startCol.coerceIn(0,doc.lines.getOrElse(a.startLine){""}.length), a.endCol.coerceIn(0,doc.lines.getOrElse(a.startLine){""}.length))
        val sb=StringBuilder(); sb.append(doc.lines[a.startLine].substring(a.startCol.coerceAtMost(doc.lines[a.startLine].length)))
        for (i in a.startLine+1 until a.endLine) { sb.append("\n"); sb.append(doc.lines[i]) }
        sb.append("\n"); sb.append(doc.lines[a.endLine].substring(0,a.endCol.coerceAtMost(doc.lines[a.endLine].length))); return sb.toString()
    }
}
public data class RenderLine(val index: Int, val text: String, val spans: List<SyntaxSpan>, val foldable: Boolean, val folded: Boolean)
public data class RenderModel(val lines: List<RenderLine>, val totalLines: Int)
public fun interface SyntaxProvider { public fun spans(doc: EditorDocument): List<SyntaxSpan> }
public fun interface FoldProvider { public fun folds(doc: EditorDocument): List<FoldRange> }
public interface CompletionProvider { public val enabled: Boolean get() = false }
public interface EditorEngine {
    public fun render(doc: EditorDocument, foldedStarts: Set<Int>): RenderModel
}
public class KotlinEditorEngine(
    private val syntax: SyntaxProvider = BasicSyntaxProvider,
    private val foldProvider: FoldProvider = BraceFoldProvider,
) : EditorEngine {
    override fun render(doc: EditorDocument, foldedStarts: Set<Int>): RenderModel {
        val spans = syntax.spans(doc).groupBy { it.line }
        val folds = foldProvider.folds(doc)
        val hidden = mutableSetOf<Int>()
        for (f in folds) if (f.startLine in foldedStarts) for (i in f.startLine+1..f.endLine) hidden.add(i)
        val foldStarts = folds.map { it.startLine }.toSet()
        val lines = doc.lines.indices.filter { it !in hidden }.map { i ->
            RenderLine(i, doc.lines[i], spans[i].orEmpty(), i in foldStarts, i in foldedStarts)
        }
        return RenderModel(lines, doc.lines.size)
    }
}
public object BraceFoldProvider : FoldProvider {
    override fun folds(doc: EditorDocument): List<FoldRange> {
        val stack = mutableListOf<Int>(); val out = mutableListOf<FoldRange>()
        doc.lines.forEachIndexed { i, line ->
            for (c in line) when (c) { '{' -> stack.add(i); '}' -> if (stack.isNotEmpty()) { val s=stack.removeAt(stack.lastIndex); if (i>s) out.add(FoldRange(s,i)) } }
        }
        return out.sortedBy { it.startLine }
    }
}
public object BasicSyntaxProvider : SyntaxProvider {
    private val keywords = setOf("fun","val","var","class","object","interface","if","else","when","for","while","return","import","package","public","private","internal","data","sealed","suspend","override")
    override fun spans(doc: EditorDocument): List<SyntaxSpan> {
        val out=mutableListOf<SyntaxSpan>()
        doc.lines.forEachIndexed { li, line ->
            var i=0
            while (i<line.length) {
                val c=line[i]
                when {
                    line.startsWith("//",i) -> { out.add(SyntaxSpan(li,i,line.length,TokenKind.COMMENT)); i=line.length }
                    c=='"' -> { var j=i+1; while(j<line.length && line[j]!='"') { if(line[j]=='\\') j++; j++ }; j=minOf(j+1,line.length); out.add(SyntaxSpan(li,i,j,TokenKind.STRING)); i=j }
                    c.isDigit() -> { var j=i; while(j<line.length && (line[j].isDigit()||line[j]=='.'||line[j]=='_')) j++; out.add(SyntaxSpan(li,i,j,TokenKind.NUMBER)); i=j }
                    c.isLetter()||c=='_' -> { var j=i; while(j<line.length && (line[j].isLetterOrDigit()||line[j]=='_')) j++; val w=line.substring(i,j); val k=when{ w in keywords->TokenKind.KEYWORD; w.first().isUpperCase()->TokenKind.TYPE; else->TokenKind.PLAIN }; if(k!=TokenKind.PLAIN) out.add(SyntaxSpan(li,i,j,k)); i=j }
                    else -> i++
                }
            }
        }
        return out
    }
}
/** One state per file/tab; host retains it across tab switches. */
public class SweetEditorState(public var document: EditorDocument, private val engine: EditorEngine = KotlinEditorEngine()) {
    public var foldedStarts: Set<Int> = emptySet(); private set
    public var selection: Selection? = null
    public var scrollLine: Int = 0
    public var readOnly: Boolean = false
    public var cursor: Cursor = Cursor(0, 0)
    private val history = EditorHistory()
    public val canUndo: Boolean get() = history.canUndo
    public val canRedo: Boolean get() = history.canRedo
    public fun toggleFold(line: Int) { foldedStarts = if (line in foldedStarts) foldedStarts-line else foldedStarts+line }
    public fun render(): RenderModel = engine.render(document, foldedStarts)
    public fun selectedText(): String = selection?.textIn(document) ?: ""

    private fun applyEdit(newText: String, newCursorOffset: Int) {
        history.push(document)
        document = EditorDocument(newText, document.languageId, document.version + 1)
        cursor = document.cursorAt(newCursorOffset)
        selection = null
    }

    /** Insert at caret, replacing the selection if any. No-op when read-only. */
    public fun insertText(text: String) {
        if (readOnly || (text.isEmpty() && selection == null)) return
        val sel = selection
        val start = if (sel != null) document.offsetOf(minOf(sel.startLine, sel.endLine), if (sel.startLine <= sel.endLine) sel.startCol else sel.endCol) else document.offsetOf(cursor.line, cursor.col)
        val end = if (sel != null) document.offsetOf(maxOf(sel.startLine, sel.endLine), if (sel.startLine <= sel.endLine) sel.endCol else sel.startCol) else start
        applyEdit(document.text.substring(0, start) + text + document.text.substring(end), start + text.length)
    }

    public fun deleteBackward() {
        if (readOnly) return
        if (selection != null) { insertText(""); return }
        val off = document.offsetOf(cursor.line, cursor.col)
        if (off == 0) return
        applyEdit(document.text.removeRange(off - 1, off), off - 1)
    }

    public fun deleteForward() {
        if (readOnly) return
        if (selection != null) { insertText(""); return }
        val off = document.offsetOf(cursor.line, cursor.col)
        if (off >= document.text.length) return
        applyEdit(document.text.removeRange(off, off + 1), off)
    }

    public fun selectAll() {
        val last = document.lines.lastIndex.coerceAtLeast(0)
        selection = Selection(0, 0, last, document.lines.getOrElse(last) { "" }.length)
        cursor = Cursor(last, document.lines.getOrElse(last) { "" }.length)
    }

    public fun moveCursorTo(line: Int, col: Int, extendSelection: Boolean = false) {
        val l = line.coerceIn(0, document.lines.lastIndex.coerceAtLeast(0))
        val c = col.coerceIn(0, document.lines.getOrElse(l) { "" }.length)
        if (extendSelection) {
            val anchor = selection?.let { Cursor(it.startLine, it.startCol) } ?: cursor
            selection = Selection(anchor.line, anchor.col, l, c)
        } else selection = null
        cursor = Cursor(l, c)
    }

    public fun copy(clipboard: EditorClipboard) { selectedText().takeIf { it.isNotEmpty() }?.let(clipboard::write) }
    public fun cut(clipboard: EditorClipboard) { if (!readOnly && selection != null) { copy(clipboard); insertText("") } }
    public fun paste(clipboard: EditorClipboard) { clipboard.read()?.let(::insertText) }

    /** Offset (UTF-16 units) of the caret; for platform text-input sessions. */
    public fun caretOffset(): Int = document.offsetOf(cursor.line, cursor.col)
    public fun selectionOffsets(): Pair<Int, Int>? = selection?.let {
        document.offsetOf(it.startLine, it.startCol) to document.offsetOf(it.endLine, it.endCol)
    }

    /**
     * Apply text coming from a platform IME / text-input session (all targets).
     * [selStart]/[selEnd] are UTF-16 offsets in [newText].
     */
    public fun applyExternalText(newText: String, selStart: Int, selEnd: Int) {
        if (readOnly) return
        if (newText != document.text) {
            history.push(document)
            document = EditorDocument(newText, document.languageId, document.version + 1)
        }
        val a = document.cursorAt(selStart.coerceIn(0, newText.length))
        val b = document.cursorAt(selEnd.coerceIn(0, newText.length))
        cursor = b
        selection = if (a == b) null else Selection(a.line, a.col, b.line, b.col)
    }

    public fun undo() { if (!readOnly) history.undo(document)?.let { document = it; selection = null; cursor = document.cursorAt(document.text.length) } }
    public fun redo() { if (!readOnly) history.redo(document)?.let { document = it; selection = null; cursor = document.cursorAt(document.text.length) } }
}

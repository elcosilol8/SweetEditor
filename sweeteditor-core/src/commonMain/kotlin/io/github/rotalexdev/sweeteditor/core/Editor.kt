package io.github.rotalexdev.sweeteditor.core

/**
 * Immutable document snapshot mirrored from the compiled core session.
 * Why immutable: the core owns editing, so Kotlin only ever holds a
 * read-only copy for decorations, completion and search helpers; a new
 * snapshot replaces the old one instead of mutating under readers.
 * Columns are UTF-16 code units, matching Kotlin [String] indexing.
 */
public data class EditorDocument(val text: String, val languageId: String? = null, val version: Long = 0) {
    /** [text] split on LF; always at least one line, so line indexes are safe to clamp against. */
    public val lines: List<String> = text.split("\n")
}

/**
 * Syntax category of a [SyntaxSpan]. Host-side only: the host maps each
 * kind to a registered style id when encoding spans for the core, so
 * kinds never cross the wire as ordinals.
 */
public enum class TokenKind {
    KEYWORD, STRING, NUMBER, COMMENT, TYPE, PLAIN,
    // Appended after PLAIN so existing style-id ordinals never shift.
    FUNCTION, PROPERTY, ANNOTATION, OPERATOR, PUNCTUATION,
    TAG, ATTRIBUTE, CONSTANT, PREPROCESSOR,
    // Appended for semantic precision; ordinals above never shift.
    PARAMETER, VARIABLE, INVALID,
}

/** One syntax span on one line, fed to the compiled core as a decoration. */
public data class SyntaxSpan(val line: Int, val start: Int, val end: Int, val kind: TokenKind)

/** One foldable range, fed to the compiled core as a decoration. */
public data class FoldRange(val startLine: Int, val endLine: Int)

/**
 * Where a goto/scroll-to-line request lands the target line in the
 * viewport. Declaration order is the core wire value (0/1/2); do not
 * reorder.
 */
public enum class GotoBehavior { TOP, CENTER, BOTTOM }

/**
 * One pending host navigation request, created by
 * [SweetEditorState.requestGoto] and consumed by the view.
 * [sequence] distinguishes repeated requests for the same position.
 */
public data class GotoRequest(
    val line: Int,
    val column: Int = 0,
    val behavior: GotoBehavior = GotoBehavior.TOP,
    val sequence: Long = 0L,
)

/** Selection range in 0-based line/column (UTF-16) coordinates. */
public data class Selection(val startLine: Int, val startCol: Int, val endLine: Int, val endCol: Int) {
    /** The selected text in [doc]; endpoint order does not matter. */
    public fun textIn(doc: EditorDocument): String {
        val forward = startLine < endLine || (startLine == endLine && startCol <= endCol)
        val a = if (forward) this else Selection(endLine, endCol, startLine, startCol)
        fun line(index: Int): String = doc.lines.getOrElse(index) { "" }
        if (a.startLine == a.endLine) {
            val text = line(a.startLine)
            return text.substring(
                a.startCol.coerceIn(0, text.length),
                a.endCol.coerceIn(0, text.length),
            )
        }
        val sb = StringBuilder()
        val first = line(a.startLine)
        sb.append(first.substring(a.startCol.coerceIn(0, first.length)))
        for (i in a.startLine + 1 until a.endLine) {
            sb.append("\n")
            sb.append(line(i))
        }
        val last = line(a.endLine)
        sb.append("\n")
        sb.append(last.substring(0, a.endCol.coerceIn(0, last.length)))
        return sb.toString()
    }
}

/**
 * Host syntax decoration input: spans are encoded and handed to the
 * compiled core, which owns layout and rendering. A provider never
 * renders anything itself.
 */
public fun interface SyntaxProvider {
    /** Syntax spans for [doc]; recomputed per snapshot, never cached against a stale one. */
    public fun spans(doc: EditorDocument): List<SyntaxSpan>
}

/**
 * Host fold decoration input: ranges are encoded and handed to the
 * compiled core, which owns folding state and hidden-line layout.
 */
public fun interface FoldProvider {
    /** Foldable ranges for [doc]; the core owns which of them are folded. */
    public fun folds(doc: EditorDocument): List<FoldRange>
}

/** One matched bracket pair in 0-based line/column (UTF-16) coordinates. */
public data class BracketPair(
    /** Position of the opening bracket. */
    public val open: Cursor,
    /** Position of the closing bracket. */
    public val close: Cursor,
)

/**
 * Host structure decoration input: indent guides, bracket-branch
 * guides and the bracket pair at the caret, encoded and handed to
 * the compiled core, which owns layout and rendering. Why a provider
 * instead of core guessing: only the host's lexer knows which
 * brackets sit inside strings/comments and what an indent level is
 * in the document's language, so structure must agree with syntax
 * highlighting and folding by construction.
 */
public interface StructureProvider {
    /** Indent guides for [doc] at [tabSize] columns per level. */
    public fun indentGuides(doc: EditorDocument, tabSize: Int): List<CoreIndentGuide>

    /**
     * Bracket-branch guides for [doc] (switch/if-else tree links).
     * Default none: most hosts only supply indent guides.
     */
    public fun bracketGuides(doc: EditorDocument): List<CoreBracketGuide> = emptyList()

    /**
     * The bracket pair touching [cursor] (the bracket at the caret,
     * else the one immediately before it), or null when the caret
     * touches no matched bracket.
     */
    public fun bracketMatch(doc: EditorDocument, cursor: Cursor): BracketPair?
}

/**
 * Brace-based fold ranges as a decoration input for the compiled core.
 * Why built in: hosts without a parser still get fold markers; hosts
 * with one supply their own [FoldProvider] instead.
 */
public object BraceFoldProvider : FoldProvider {
    override fun folds(doc: EditorDocument): List<FoldRange> {
        val stack = mutableListOf<Int>()
        val out = mutableListOf<FoldRange>()
        doc.lines.forEachIndexed { i, line ->
            for (c in line) when (c) {
                '{' -> stack.add(i)
                '}' -> if (stack.isNotEmpty()) {
                    val s = stack.removeAt(stack.lastIndex)
                    if (i > s) out.add(FoldRange(s, i))
                }
            }
        }
        return out.sortedBy { it.startLine }
    }
}

/**
 * Minimal keyword/string/number/comment spans as a decoration input for
 * the compiled core. Why built in: a demo/default highlighter so the
 * editor is colored before a host wires a real parser; it is not a
 * rendering engine and never decides layout.
 */
public object BasicSyntaxProvider : SyntaxProvider {
    private val keywords = setOf(
        "fun", "val", "var", "class", "object", "interface", "if", "else",
        "when", "for", "while", "return", "import", "package", "public",
        "private", "internal", "data", "sealed", "suspend", "override",
    )

    override fun spans(doc: EditorDocument): List<SyntaxSpan> {
        val out = mutableListOf<SyntaxSpan>()
        doc.lines.forEachIndexed { li, line ->
            var i = 0
            while (i < line.length) {
                val c = line[i]
                when {
                    line.startsWith("//", i) -> {
                        out.add(SyntaxSpan(li, i, line.length, TokenKind.COMMENT))
                        i = line.length
                    }
                    c == '"' -> {
                        var j = i + 1
                        while (j < line.length && line[j] != '"') {
                            if (line[j] == '\\') j++
                            j++
                        }
                        j = minOf(j + 1, line.length)
                        out.add(SyntaxSpan(li, i, j, TokenKind.STRING))
                        i = j
                    }
                    c.isDigit() -> {
                        var j = i
                        while (j < line.length && (line[j].isDigit() || line[j] == '.' || line[j] == '_')) j++
                        out.add(SyntaxSpan(li, i, j, TokenKind.NUMBER))
                        i = j
                    }
                    c.isLetter() || c == '_' -> {
                        var j = i
                        while (j < line.length && (line[j].isLetterOrDigit() || line[j] == '_')) j++
                        val w = line.substring(i, j)
                        val k = when {
                            w in keywords -> TokenKind.KEYWORD
                            w.first().isUpperCase() -> TokenKind.TYPE
                            else -> TokenKind.PLAIN
                        }
                        if (k != TokenKind.PLAIN) out.add(SyntaxSpan(li, i, j, k))
                        i = j
                    }
                    else -> i++
                }
            }
        }
        return out
    }
}

/**
 * Compose-facing snapshot for one file/tab; the host retains it across
 * tab switches.
 *
 * The compiled core session is the only editor: it owns the document,
 * cursor/selection, undo stack, folding and layout on every target.
 * This state only mirrors that session (see [syncFromNative]) and
 * carries host decorations/options plus pure snapshot helpers
 * (selected text, word/bracket lookup, search, completion queries).
 * There is deliberately no editing or rendering API here, so no second
 * Kotlin engine can drift from the core.
 */
public class SweetEditorState(document: EditorDocument) {
    /** Latest document snapshot synced from the compiled core session. */
    public var document: EditorDocument = document
        private set

    /** Latest cursor synced from the compiled core session. */
    public var cursor: Cursor = Cursor(0, 0)
        private set

    /** Latest selection synced from the compiled core session, if any. */
    public var selection: Selection? = null
        private set

    /** Host scroll position hint, retained across tab switches. */
    public var scrollLine: Int = 0

    /** Pending [requestGoto] the view has not consumed yet, if any. */
    public var pendingGoto: GotoRequest? = null
        private set

    private var gotoSequence: Long = 0L

    /**
     * Asks the view to move the caret to ([line], [column]) and scroll
     * it into view at [behavior]. Why a request instead of a direct
     * call: the compiled core session lives inside the view, so the
     * host cannot drive it synchronously. The view consumes the
     * request on its next recomposition/frame and routes far jumps
     * through the estimated-scroll workaround (exact core goto lays
     * out every intervening line; see docs/PERFORMANCE.md), so this
     * is safe to call on very large files. Repeated calls replace
     * the pending request; only the latest is honoured.
     */
    public fun requestGoto(
        line: Int,
        column: Int = 0,
        behavior: GotoBehavior = GotoBehavior.TOP,
    ) {
        gotoSequence++
        pendingGoto = GotoRequest(
            line = line.coerceAtLeast(0),
            column = column.coerceAtLeast(0),
            behavior = behavior,
            sequence = gotoSequence,
        )
        scrollLine = line.coerceAtLeast(0)
    }

    /** View seam: clears [pendingGoto] if it is still [request]. */
    public fun consumeGoto(request: GotoRequest) {
        if (pendingGoto?.sequence == request.sequence) pendingGoto = null
    }

    /** Host read-only flag; the view also applies it to the core session. */
    public var readOnly: Boolean = false

    /** Immutable editor options; replace wholesale to change. */
    public var options: EditorOptions = SweetEditorDefaults.options

    /** Immutable host decorations; replace wholesale to change. */
    public var decorations: EditorDecorations = EditorDecorations.Empty

    /** Extra caret positions shown as decorations, if the host sets any. */
    public var extraCursors: List<Cursor> = emptyList()
        private set

    /** Active IME composition range (UTF-16 offsets), if the host tracks it. */
    public var imeComposition: IntRange? = null

    /**
     * Mirror the compiled core's authoritative document/caret/selection.
     * Why: the core owns editing on every target, so this snapshot must
     * never keep a second document history or cursor of its own.
     * [selection] is `[startLine, startColumn, endLine, endColumn]`.
     */
    public fun syncFromNative(text: String, cursorLine: Int, cursorColumn: Int, selection: IntArray?) {
        if (text != document.text) {
            document = EditorDocument(text, document.languageId, document.version + 1)
        }
        cursor = Cursor(cursorLine, cursorColumn)
        this.selection = selection
            ?.takeIf { it.size >= 4 }
            ?.let { Selection(it[0], it[1], it[2], it[3]) }
    }

    /** Immutable UI snapshot for state-hoisting hosts. */
    public fun snapshot(): EditorUiState =
        EditorUiState(document, cursor, selection, readOnly, decorations)

    /** Currently selected text from the snapshot, or empty. */
    public fun selectedText(): String = selection?.textIn(document) ?: ""

    /** Copy the selected snapshot text; cutting/pasting go through the core session. */
    public fun copy(clipboard: EditorClipboard) {
        selectedText().takeIf { it.isNotEmpty() }?.let(clipboard::write)
    }

    /** Offset (UTF-16 units) of the caret; for platform text-input sessions. */
    public fun caretOffset(): Int = document.offsetOf(cursor.line, cursor.col)

    /** Selection as UTF-16 offsets, for platform text-input sessions. */
    public fun selectionOffsets(): Pair<Int, Int>? = selection?.let {
        document.offsetOf(it.startLine, it.startCol) to document.offsetOf(it.endLine, it.endCol)
    }

    /** Word range at ([line], [col]) in the snapshot, for double-tap/word ops. */
    public fun wordRangeAt(line: Int, col: Int): Selection? {
        val text = document.lines.getOrElse(line) { return null }
        if (text.isEmpty()) return null
        var s = col.coerceIn(0, text.length)
        var e = s
        // Caret on whitespace selects nothing, even right after a word.
        if (s < text.length && !(text[s].isLetterOrDigit() || text[s] == '_')) return null
        while (s > 0 && (text[s - 1].isLetterOrDigit() || text[s - 1] == '_')) s--
        while (e < text.length && (text[e].isLetterOrDigit() || text[e] == '_')) e++
        return if (s == e) null else Selection(line, s, line, e)
    }

    /** Matching bracket for the snapshot caret, or null. */
    public fun bracketMatch(): Pair<Cursor, Cursor>? {
        if (!options.bracketMatching) return null
        val pairs = mapOf('{' to '}', '(' to ')', '[' to ']')
        val text = document.text
        val off = caretOffset()
        val idx = listOf(off, off - 1)
            .firstOrNull { it in text.indices && (text[it] in pairs || text[it] in pairs.values) }
            ?: return null
        val ch = text[idx]
        if (ch in pairs) {
            var depth = 0
            for (i in idx until text.length) {
                if (text[i] == ch) depth++
                else if (text[i] == pairs[ch]) {
                    depth--
                    if (depth == 0) return document.cursorAt(idx) to document.cursorAt(i)
                }
            }
        } else {
            val open = pairs.entries.first { it.value == ch }.key
            var depth = 0
            for (i in idx downTo 0) {
                if (text[i] == ch) depth++
                else if (text[i] == open) {
                    depth--
                    if (depth == 0) return document.cursorAt(i) to document.cursorAt(idx)
                }
            }
        }
        return null
    }

    /** All matches of [query] in the snapshot; replacing goes through the core session. */
    public fun search(query: String, ignoreCase: Boolean = false): List<SearchMatch> {
        if (query.isEmpty()) return emptyList()
        val out = mutableListOf<SearchMatch>()
        var from = 0
        while (true) {
            val idx = document.text.indexOf(query, from, ignoreCase)
            if (idx < 0) break
            out.add(SearchMatch(idx, idx + query.length))
            from = idx + query.length
        }
        return out
    }

    /**
     * Word prefix range before the snapshot caret. Why public: accepting
     * a completion must select exactly this range in the core session
     * before inserting, and only the snapshot knows the prefix.
     */
    public fun completionPrefixRange(): Selection {
        val line = document.lines.getOrElse(cursor.line) { "" }
        val end = cursor.col.coerceIn(0, line.length)
        var start = end
        while (start > 0 && (line[start - 1].isLetterOrDigit() || line[start - 1] == '_')) start--
        return Selection(cursor.line, start, cursor.line, end)
    }

    /** Current word prefix before caret + completion items from [provider]. */
    public fun completions(provider: CompletionProvider, triggerChar: Char? = null): List<CompletionItem> {
        if (!provider.enabled) return emptyList()
        val range = completionPrefixRange()
        val line = document.lines.getOrElse(cursor.line) { "" }
        val prefix = line.substring(range.startCol, range.endCol)
        return provider.complete(CompletionContext(document, cursor, prefix, triggerChar))
            .filter { (it.filterText ?: it.label).startsWith(prefix, ignoreCase = true) }
            .sortedBy { it.label.lowercase() }
    }

    /** Add an extra caret decoration at ([line], [col]). */
    public fun addCursorAt(line: Int, col: Int) {
        extraCursors = extraCursors + Cursor(line, col)
    }

    /** Remove all extra caret decorations. */
    public fun clearExtraCursors() {
        extraCursors = emptyList()
    }
}

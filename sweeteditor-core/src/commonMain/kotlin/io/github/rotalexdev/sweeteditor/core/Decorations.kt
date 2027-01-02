package io.github.rotalexdev.sweeteditor.core

/** Span layers, mirroring the MIT core decoration layers (behavioral parity). */
public enum class SpanLayer { SYNTAX, SEMANTIC, OVERLAY }

/** A styled range on one line; [styleId] is host-registered. */
public data class LayerSpan(
    public val layer: SpanLayer,
    public val line: Int,
    public val start: Int,
    public val end: Int,
    public val styleId: Int,
)

/**
 * Diagnostic severity; ordinals are the core's `DiagnosticSeverity`
 * wire values (0=[ERROR]..3=[HINT]), so never reorder.
 */
public enum class DiagnosticSeverity { ERROR, WARNING, INFO, HINT }

/** Host diagnostic: underline + gutter marker + message. */
public data class Diagnostic(
    public val line: Int,
    public val start: Int,
    public val end: Int,
    public val severity: DiagnosticSeverity,
    public val message: String,
    public val source: String? = null,
)

/** Inline hint rendered at [col] without changing the document. */
public data class InlayHint(
    public val line: Int,
    public val col: Int,
    public val text: String,
    public val kind: InlayKind = InlayKind.TYPE,
)
/**
 * What an [InlayHint] label means. [TYPE] and [PARAMETER] both encode
 * as core text hints; [ICON] encodes as a core icon hint carrying its
 * text label, since this model has no host icon id for hints.
 */
public enum class InlayKind { TYPE, PARAMETER, ICON }

/** Ghost/phantom text (e.g. AI suggestion) rendered after [col], not in document. */
public data class GhostText(public val line: Int, public val col: Int, public val text: String)

/** CodeLens action rendered above [line]. */
public data class CodeLens(public val line: Int, public val title: String, public val commandId: String)

/** Clickable link range. */
public data class EditorLink(public val line: Int, public val start: Int, public val end: Int, public val target: String)

/**
 * Document highlight kind; ordinals are the core wire values
 * (0=[TEXT], 1=[READ], 2=[WRITE]), so never reorder.
 */
public enum class DocumentHighlightKind { TEXT, READ, WRITE }

/**
 * One occurrence of the symbol under the caret, highlighted in the
 * document (language-server document highlights). [start]..[end]
 * are UTF-16 columns on [line].
 */
public data class DocumentHighlight(
    public val line: Int,
    public val start: Int,
    public val end: Int,
    public val kind: DocumentHighlightKind = DocumentHighlightKind.TEXT,
)

/**
 * Host seam for document highlights: occurrences of the word at
 * [cursor] in [document]. Why a provider instead of a decoration
 * snapshot: occurrences depend on the caret, so the view re-queries
 * on caret/document change like structure providers. Return empty
 * for no highlight (caret not on a word, unknown language).
 */
public interface DocumentHighlightProvider {
    /** Occurrences of the symbol at [cursor]; empty means none. */
    public fun highlights(document: EditorDocument, cursor: Cursor): List<DocumentHighlight>
}

/** Gutter icon marker. */
public data class GutterIcon(public val line: Int, public val iconId: Int, public val tooltip: String? = null)

/** All host decorations, immutable snapshot (state hoisting friendly). */
public data class EditorDecorations(
    public val spans: List<LayerSpan> = emptyList(),
    public val diagnostics: List<Diagnostic> = emptyList(),
    public val inlayHints: List<InlayHint> = emptyList(),
    public val ghostText: List<GhostText> = emptyList(),
    public val codeLens: List<CodeLens> = emptyList(),
    public val links: List<EditorLink> = emptyList(),
    /**
     * Line diff against the original document, forwarded to the core
     * wholesale (empty clears it). Build with [EditorDiff.compute] or
     * by hand; see [DiffChange] for the hunk invariants.
     */
    public val diff: EditorDiff = EditorDiff.Empty,
    public val gutterIcons: List<GutterIcon> = emptyList(),
    /** Symbol occurrences; forwarded to the core highlight channel. */
    public val documentHighlights: List<DocumentHighlight> = emptyList(),
) {
    public companion object {
        /** No decorations at all; the starting snapshot for hosts. */
        public val Empty: EditorDecorations = EditorDecorations()
    }
}

/**
 * One replacement of [range] with [newText], LSP `TextEdit` style:
 * positions are (line, UTF-16 column) in the document as the
 * provider saw it. Why a range instead of insert-at-caret: a
 * completion often replaces more than the typed prefix (the whole
 * qualified name, a following `()`), and additional edits (an import
 * added at the top) must land in the same undo step.
 */
public data class CompletionTextEdit(
    public val range: Selection,
    public val newText: String,
)

/**
 * Completion item; [snippet] may contain $1..$n tabstops and $0
 * final stop. [textEdit], when present, wins over [insertText]:
 * accepting replaces [CompletionTextEdit.range] with its text
 * (snippet-expanded when [snippet]) instead of the typed prefix.
 * [additionalTextEdits] apply in the same undoable operation and
 * must not overlap [textEdit] (or the prefix range). [filterText]
 * is what the typed prefix is matched against when it differs from
 * [label] (LSP semantics); null matches against [label].
 */
public data class CompletionItem(
    public val label: String,
    public val insertText: String = label,
    public val detail: String? = null,
    public val kind: CompletionKind = CompletionKind.TEXT,
    public val snippet: Boolean = false,
    public val textEdit: CompletionTextEdit? = null,
    public val additionalTextEdits: List<CompletionTextEdit> = emptyList(),
    public val filterText: String? = null,
)
/** Completion item category; host-side only, used to badge items in the popup. */
public enum class CompletionKind { TEXT, KEYWORD, FUNCTION, CLASS, PROPERTY, SNIPPET }

/** Context handed to a [CompletionProvider]. */
public data class CompletionContext(
    public val document: EditorDocument,
    public val cursor: Cursor,
    public val prefix: String,
    public val triggerChar: Char?,
)

/**
 * Host completion provider. Return items for [CompletionContext.prefix];
 * the editor filters/ranks and shows the popup. Disabled by default.
 */
public interface CompletionProvider {
    /** Whether completion is active; hosts opt in by returning true. */
    public val enabled: Boolean get() = false

    /** Characters that auto-trigger [complete] when typed. */
    public val triggerChars: Set<Char> get() = setOf('.')

    /** Candidates for [CompletionContext.prefix]; the editor filters and ranks them. */
    public fun complete(context: CompletionContext): List<CompletionItem> = emptyList()
}

/** Simple word-based provider, useful as a default/demo. */
public class WordCompletionProvider(private val words: List<String>) : CompletionProvider {
    override val enabled: Boolean = true
    override fun complete(context: CompletionContext): List<CompletionItem> =
        words.filter { it.startsWith(context.prefix) && it != context.prefix }
            .map { CompletionItem(it) }
}

/** Expanded snippet: plain text plus tabstop offsets (UTF-16) in order. */
public data class ExpandedSnippet(public val text: String, public val tabstops: List<Int>)

/** Expand $1..$n / ${1:default} / $0 tabstops. Linked ranges share an index. */
public fun expandSnippet(snippet: String): ExpandedSnippet {
    val out = StringBuilder(); val stops = mutableMapOf<Int, Int>()
    var i = 0
    while (i < snippet.length) {
        val c = snippet[i]
        if (c == '$' && i + 1 < snippet.length && (snippet[i + 1].isDigit() || snippet[i + 1] == '{')) {
            if (snippet[i + 1] == '{') {
                val close = snippet.indexOf('}', i)
                if (close > i) {
                    val inner = snippet.substring(i + 2, close)
                    val num = inner.takeWhile { it.isDigit() }.toIntOrNull()
                    val def = inner.substringAfter(':', "")
                    if (num != null) { if (num !in stops) stops[num] = out.length; out.append(def); i = close + 1; continue }
                }
            } else {
                var j = i + 1; while (j < snippet.length && snippet[j].isDigit()) j++
                val num = snippet.substring(i + 1, j).toInt()
                if (num !in stops) stops[num] = out.length; i = j; continue
            }
        }
        out.append(c); i++
    }
    val ordered = stops.entries.sortedWith(compareBy({ if (it.key == 0) Int.MAX_VALUE else it.key })).map { it.value }
    return ExpandedSnippet(out.toString(), ordered)
}

package io.github.rotalexdev.sweeteditor.textmate

import io.github.rotalexdev.sweeteditor.core.EditorDocument
import io.github.rotalexdev.sweeteditor.core.FoldProvider
import io.github.rotalexdev.sweeteditor.core.FoldRange

/**
 * Registry of host-supplied TextMate grammars, keyed by `scopeName`.
 * Why it exists: real grammars embed each other — HTML includes
 * `source.js` and `source.css`, Markdown includes every fenced
 * language — so a grammar alone cannot resolve its external
 * includes. Register grammar JSON once (parsed lazily, on first
 * use, so registering a hundred grammars costs nothing until one
 * is needed), then [parse] or [grammar] resolves includes through
 * the registry, including mutually-including pairs.
 *
 * The host supplies every grammar and owns its license; this
 * module bundles none (see docs/TEXTMATE.md). Not thread-safe:
 * register and parse on one thread, then share the grammars.
 */
public class TextMateGrammarRegistry {
    private val sources = LinkedHashMap<String, String>()
    private val parsed = HashMap<String, TextMateGrammar>()

    /** Scope names currently registered, in registration order. */
    public val scopeNames: Set<String> get() = sources.keys + parsed.keys

    /**
     * Registers grammar [json] under its declared `scopeName`
     * without parsing it yet; returns the scope name. Throws
     * [TextMateException] when the JSON is invalid or declares no
     * `scopeName` (an unkeyable grammar cannot be included).
     * Re-registering a scope replaces it and drops the parsed copy.
     */
    public fun register(json: String): String {
        val root = parseJson(json) as? JsonValue.Obj
            ?: throw TextMateException("grammar JSON root must be an object")
        val scope = (root.entries["scopeName"] as? JsonValue.Str)?.value
            ?: throw TextMateException(
                "grammar declares no scopeName; it cannot be registered or included",
            )
        sources[scope] = json
        parsed.remove(scope)
        return scope
    }

    /** Registers an already-parsed [grammar] under its `scopeName`. */
    public fun register(grammar: TextMateGrammar): String {
        val scope = grammar.scopeName
            ?: throw TextMateException(
                "grammar declares no scopeName; it cannot be registered or included",
            )
        parsed[scope] = grammar
        sources.remove(scope)
        return scope
    }

    /**
     * The grammar for [scopeName], parsing it (and, transitively,
     * the grammars it includes) on first use; null when nothing is
     * registered under that scope. Include cycles resolve: a
     * grammar still building is visible as a shell and its patterns
     * join the flatten once built.
     */
    public fun grammar(scopeName: String): TextMateGrammar? {
        parsed[scopeName]?.let { return it }
        val json = sources[scopeName] ?: return null
        return TextMateGrammar.parse(json, this)
    }

    /** Parses [json] resolving external includes through this registry. */
    public fun parse(json: String): TextMateGrammar =
        TextMateGrammar.parse(json, this)

    /**
     * Detects the grammar for a document: first by [fileName]
     * against declared `fileTypes` (extension or full name, as
     * grammars declare both), then by [firstLine] against
     * `firstLineMatch` (shebangs and friends). Null when neither
     * matches — the host falls back to plain text or its own
     * detection, never to a guessed language.
     */
    public fun detect(fileName: String?, firstLine: String?): TextMateGrammar? {
        if (fileName != null) {
            val base = fileName.substringAfterLast('/').substringAfterLast('\\')
            val extension = base.substringAfterLast('.', "")
            for (scope in scopeNames) {
                val grammar = grammar(scope) ?: continue
                if (base in grammar.fileTypes || extension in grammar.fileTypes) {
                    return grammar
                }
            }
        }
        if (firstLine != null) {
            for (scope in scopeNames) {
                val grammar = grammar(scope) ?: continue
                if (grammar.matchesFirstLine(firstLine)) return grammar
            }
        }
        return null
    }

    /** Called by the builder before patterns build; see cycle note in [grammar]. */
    internal fun installShell(grammar: TextMateGrammar) {
        val scope = grammar.scopeName ?: return
        if (scope in sources && scope !in parsed) parsed[scope] = grammar
    }
}

/**
 * Fold ranges from the grammar's `foldingStartMarker` /
 * `foldingStopMarker` (the `// #region` / `// #endregion` and
 * brace conventions grammars declare). Markers pair as a stack:
 * a stop marker closes the innermost open start; unpaired markers
 * fold nothing. A line matching both is treated as a stop when a
 * region is open, else as a start — the convention editors use
 * for `} else {`-style markers. Empty when the grammar declares
 * no markers: folding then stays with the syntax module.
 */
public fun TextMateGrammar.foldRanges(lines: List<String>): List<FoldRange> {
    val start = foldingStartPattern ?: return emptyList()
    val stop = foldingStopPattern ?: return emptyList()
    val ranges = ArrayList<FoldRange>()
    val open = ArrayList<Int>()
    for ((index, line) in lines.withIndex()) {
        val isStop = stop.find(line, 0) != null
        val isStart = start.find(line, 0) != null
        when {
            isStop && open.isNotEmpty() -> {
                val from = open.removeAt(open.lastIndex)
                if (index > from) ranges += FoldRange(from, index)
            }
            isStart -> open += index
        }
    }
    return ranges.sortedBy { it.startLine }
}

/** [FoldProvider] backed by this grammar's folding markers; see [foldRanges]. */
public fun TextMateGrammar.foldProvider(): FoldProvider =
    FoldProvider { doc: EditorDocument -> foldRanges(doc.lines) }

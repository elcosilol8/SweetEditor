package io.github.rotalexdev.sweeteditor.textmate

import io.github.rotalexdev.sweeteditor.core.EditorDocument
import io.github.rotalexdev.sweeteditor.core.SyntaxProvider
import io.github.rotalexdev.sweeteditor.core.SyntaxSpan
import io.github.rotalexdev.sweeteditor.core.TokenKind

/**
 * Maps TextMate scope names to [TokenKind]s. Matching is by longest
 * scope prefix on a dot boundary: `comment.line.double-slash` hits
 * the `comment` entry, `constant.numeric.hex` hits `constant.numeric`
 * before `constant`. A scope with no matching prefix is transparent
 * (the enclosing scope shows through); mapping a prefix to
 * [TokenKind.PLAIN] suppresses coloring explicitly. Hosts pass
 * [overrides] to restyle or silence prefixes without forking the
 * grammar — overrides merge over the defaults in [Default].
 */
public class TextMateScopeMapping(
    /** Scope-prefix overrides merged over the default mapping. */
    public val overrides: Map<String, TokenKind> = emptyMap(),
) {
    private val table: Map<String, TokenKind> = DEFAULTS + overrides
    private val cache = HashMap<String, TokenKind?>()

    /**
     * Kind for [scope], or null when the scope is transparent.
     * Results are cached per scope name: grammars repeat the same
     * few dozen scopes for every token.
     */
    public fun kindFor(scope: String): TokenKind? {
        if (cache.containsKey(scope)) return cache[scope]
        var candidate: String? = scope
        var result: TokenKind? = null
        while (candidate != null) {
            val kind = table[candidate]
            if (kind != null) {
                result = kind
                break
            }
            val dot = candidate.lastIndexOf('.')
            candidate = if (dot < 0) null else candidate.substring(0, dot)
        }
        cache[scope] = result
        return result
    }

    public companion object {
        private val DEFAULTS: Map<String, TokenKind> = mapOf(
            "comment" to TokenKind.COMMENT,
            "string" to TokenKind.STRING,
            "constant.numeric" to TokenKind.NUMBER,
            "constant.character.escape" to TokenKind.CONSTANT,
            "constant" to TokenKind.CONSTANT,
            "support.constant" to TokenKind.CONSTANT,
            "entity.name.constant" to TokenKind.CONSTANT,
            "variable.other.constant" to TokenKind.CONSTANT,
            "variable.language" to TokenKind.CONSTANT,
            "keyword.operator" to TokenKind.OPERATOR,
            "keyword" to TokenKind.KEYWORD,
            "storage" to TokenKind.KEYWORD,
            "storage.type.annotation" to TokenKind.ANNOTATION,
            "entity.name.annotation" to TokenKind.ANNOTATION,
            "meta.annotation" to TokenKind.ANNOTATION,
            "entity.name.type" to TokenKind.TYPE,
            "entity.name.class" to TokenKind.TYPE,
            "entity.name.interface" to TokenKind.TYPE,
            "entity.name.enum" to TokenKind.TYPE,
            "entity.name.struct" to TokenKind.TYPE,
            "entity.name.namespace" to TokenKind.TYPE,
            "entity.name.module" to TokenKind.TYPE,
            "support.type" to TokenKind.TYPE,
            "support.class" to TokenKind.TYPE,
            "entity.name.function" to TokenKind.FUNCTION,
            "entity.name.method" to TokenKind.FUNCTION,
            "support.function" to TokenKind.FUNCTION,
            "property" to TokenKind.PROPERTY,
            "entity.name.tag" to TokenKind.TAG,
            "entity.other.attribute-name" to TokenKind.ATTRIBUTE,
            "punctuation" to TokenKind.PUNCTUATION,
            "meta.preprocessor" to TokenKind.PREPROCESSOR,
            "preprocessor" to TokenKind.PREPROCESSOR,
            "markup.heading" to TokenKind.KEYWORD,
            "markup.underline.link" to TokenKind.FUNCTION,
            // Semantic precision: parameters and variables are not
            // properties, and definition punctuation inherits the
            // construct it delimits instead of generic punctuation.
            "variable.parameter" to TokenKind.PARAMETER,
            "entity.name.variable.parameter" to TokenKind.PARAMETER,
            "meta.parameter" to TokenKind.PARAMETER,
            "variable.other.property" to TokenKind.PROPERTY,
            "variable.other.object.property" to TokenKind.PROPERTY,
            "variable.function" to TokenKind.FUNCTION,
            "variable.other" to TokenKind.VARIABLE,
            "variable" to TokenKind.VARIABLE,
            "entity.name.variable" to TokenKind.VARIABLE,
            "meta.definition.variable" to TokenKind.VARIABLE,
            "support.variable" to TokenKind.VARIABLE,
            "punctuation.definition.string" to TokenKind.STRING,
            "punctuation.definition.comment" to TokenKind.COMMENT,
            "punctuation.definition.tag" to TokenKind.TAG,
            "punctuation.definition.annotation" to TokenKind.ANNOTATION,
            "punctuation.definition.preprocessor" to TokenKind.PREPROCESSOR,
            "invalid" to TokenKind.INVALID,
            "markup.deleted" to TokenKind.INVALID,
            "markup.inserted" to TokenKind.STRING,
            "markup.changed" to TokenKind.ANNOTATION,
            "markup.raw" to TokenKind.STRING,
            "markup.bold" to TokenKind.KEYWORD,
            "markup.italic" to TokenKind.ANNOTATION,
            "markup.list" to TokenKind.OPERATOR,
            "markup.quote" to TokenKind.COMMENT,
            "entity.name.section" to TokenKind.TYPE,
            "entity.name.label" to TokenKind.CONSTANT,
            "entity.name.function.constructor" to TokenKind.TYPE,
            "support.type.property-name" to TokenKind.PROPERTY,
            "constant.language" to TokenKind.CONSTANT,
            "keyword.control" to TokenKind.KEYWORD,
            "storage.modifier" to TokenKind.KEYWORD,
            "storage.type.function" to TokenKind.KEYWORD,
            "storage.type.class" to TokenKind.KEYWORD,
        )

        /** Default scope mapping; see docs/TEXTMATE.md for the table. */
        public val Default: TextMateScopeMapping = TextMateScopeMapping()

    }
}

/**
 * TextMate highlighting for SweetEditor: a host-supplied grammar
 * ([TextMateGrammar]) producing [SyntaxSpan]s the view feeds to the
 * compiled core, as an alternative to the built-in lexers in
 * `:sweeteditor-syntax` for languages they do not cover. Why an own
 * engine instead of a library: no maintained KMP TextMate engine
 * exists, and the editor needs spans on every target (JS/Wasm/iOS
 * included) with incremental re-lexing — see docs/TEXTMATE.md for
 * the design and the regex subset.
 *
 * ```
 * val grammar = TextMateGrammar.parse(grammarJson)
 * val highlighter = TextMateHighlighter(grammar)
 * val provider = highlighter.provider() // SyntaxProvider for the view
 * ```
 */
public class TextMateHighlighter(
    /** Grammar this highlighter applies. */
    public val grammar: TextMateGrammar,
    /** Scope-to-kind mapping; defaults to [TextMateScopeMapping.Default]. */
    public val scopeMapping: TextMateScopeMapping = TextMateScopeMapping.Default,
) {
    /** Full highlight of [text] from scratch. */
    public fun highlight(text: String): List<SyntaxSpan> =
        TextMateIncrementalHighlighter(grammar, scopeMapping).update(text.split("\n"))

    /** Full highlight of [doc] from scratch. */
    public fun highlight(doc: EditorDocument): List<SyntaxSpan> =
        TextMateIncrementalHighlighter(grammar, scopeMapping).update(doc.lines)

    /**
     * A stateful incremental [SyntaxProvider] for the view: re-lexes
     * only from the first changed line until the rule stack
     * resynchronizes, so typing in a large file does not re-lex it.
     * The returned type exposes `lastUpdateLinesLexed`.
     */
    public fun provider(): TextMateIncrementalHighlighter =
        TextMateIncrementalHighlighter(grammar, scopeMapping)
}

/**
 * Incremental TextMate highlighting over a line list. Caches each
 * line's start state (the stack of open begin/end and begin/while
 * rules, with resolved end patterns) and spans; [update] diffs old
 * vs new lines, re-lexes from the first changed line, and stops
 * when a line's start state equals the cached state for the
 * corresponding old line. Not thread-safe: one instance per
 * document, like the syntax module's incremental highlighter.
 */
public class TextMateIncrementalHighlighter(
    /** Grammar this instance applies. */
    public val grammar: TextMateGrammar,
    /** Scope-to-kind mapping this instance applies. */
    public val scopeMapping: TextMateScopeMapping = TextMateScopeMapping.Default,
) : SyntaxProvider {
    private val engine = TextMateEngine(grammar, scopeMapping)
    private var lines: List<String> = emptyList()
    private var startStates: List<TmState> = emptyList()
    private var endStates: List<TmState> = emptyList()
    private var spansByLine: List<List<SyntaxSpan>> = emptyList()

    /** Flattened spans of the last update, spliced instead of rebuilt. */
    private var flatSpans: List<SyntaxSpan> = emptyList()

    /** Start index of each line's spans inside [flatSpans], plus total. */
    private var lineSpanOffsets: IntArray = intArrayOf(0)

    /** Lines actually lexed by the last [update] call. */
    public var lastUpdateLinesLexed: Int = 0
        private set

    override fun spans(doc: EditorDocument): List<SyntaxSpan> = update(doc.lines)

    /** Highlights [newLines], reusing cached lines outside the edit. */
    public fun update(newLines: List<String>): List<SyntaxSpan> {
        val oldLines = lines
        var first = 0
        val common = minOf(oldLines.size, newLines.size)
        while (first < common && oldLines[first] == newLines[first]) first++
        var oldLast = oldLines.size - 1
        var newLast = newLines.size - 1
        while (oldLast >= first && newLast >= first &&
            oldLines[oldLast] == newLines[newLast]
        ) {
            oldLast--
            newLast--
        }
        val delta = newLines.size - oldLines.size
        val newStartStates = ArrayList<TmState>(newLines.size)
        val newEndStates = ArrayList<TmState>(newLines.size)
        val newSpans = ArrayList<List<SyntaxSpan>>(newLines.size)
        for (i in 0 until first) {
            newStartStates += startStates[i]
            newEndStates += endStates[i]
            newSpans += spansByLine[i]
        }
        var state: TmState = if (first == 0) emptyList() else endStates[first - 1]
        var lexed = 0
        var i = first
        while (i < newLines.size) {
            // Resync: beyond the edited region, if this line's start
            // state equals the cached start state of the corresponding
            // old line, every following line highlights identically.
            val oldIndex = i - delta
            if (i > newLast && oldIndex in oldLines.indices &&
                startStates.getOrNull(oldIndex) == state &&
                oldLines[oldIndex] == newLines[i]
            ) {
                for (j in i until newLines.size) {
                    newStartStates += startStates[j - delta]
                    newEndStates += endStates[j - delta]
                    // Same line numbers when delta == 0: reuse the
                    // cached span lists instead of copying every span
                    // below the edit (the old edit-path hot spot).
                    newSpans += if (delta == 0) {
                        spansByLine[j - delta]
                    } else {
                        spansByLine[j - delta].map { it.copy(line = j) }
                    }
                }
                break
            }
            newStartStates += state
            val result = engine.lexLine(newLines[i], i, state)
            lexed++
            newEndStates += result.endState
            newSpans += result.spans
            state = result.endState
            i++
        }
        // Splice the flattened list: prefix and resynced suffix are
        // reused, only the re-lexed region is new. Flattening every
        // span on every keystroke was O(document) allocations.
        val resyncLine = i
        val oldResyncLine = resyncLine - delta
        val spliced = ArrayList<SyntaxSpan>(
            flatSpans.size + (newLines.size - oldLines.size).coerceAtLeast(0) * 8,
        )
        val prefixEnd = if (first < lineSpanOffsets.size) {
            lineSpanOffsets[first]
        } else {
            flatSpans.size
        }
        spliced.addAll(flatSpans.subList(0, prefixEnd))
        for (j in first until resyncLine) spliced.addAll(newSpans[j])
        if (oldResyncLine in 0 until lineSpanOffsets.size) {
            val suffix = flatSpans.subList(lineSpanOffsets[oldResyncLine], flatSpans.size)
            if (delta == 0) {
                spliced.addAll(suffix)
            } else {
                for (span in suffix) spliced += span.copy(line = span.line + delta)
            }
        }
        val offsets = IntArray(newLines.size + 1)
        for (j in newSpans.indices) offsets[j + 1] = offsets[j] + newSpans[j].size
        lines = newLines.toList()
        startStates = newStartStates
        endStates = newEndStates
        spansByLine = newSpans
        flatSpans = spliced
        lineSpanOffsets = offsets
        lastUpdateLinesLexed = lexed
        return spliced
    }
}

/**
 * One open begin/end or begin/while rule on the stack. Equality is
 * the incremental resync key, so it holds only cheap comparable
 * data: the rule (reference equality), the resolved end/while
 * pattern sources (backreferences already substituted), and scopes
 * inherited from containers. Compiled patterns are cached in the
 * grammar, never in the state.
 */
internal data class TmFrame(
    val rule: TmRule,
    val endSource: String?,
    val whileSource: String?,
    val extraScopes: List<String>,
)

/** Lexer state between lines: the stack of open rules, outermost first. */
internal typealias TmState = List<TmFrame>

internal class LexedLine(val spans: List<SyntaxSpan>, val endState: TmState)

/**
 * Per-line TextMate engine. At each position the candidate patterns
 * (children of the innermost open rule, plus its end pattern) are
 * tried with earliest-match wins and pattern order breaking ties —
 * the TextMate semantics — but each candidate first passes its
 * prefilter (literal prefix / first-character set / line anchor),
 * so most patterns never run their regex at a given position.
 * Scoped segments are painted into per-character arrays by priority
 * (innermost scope wins) and merged into non-overlapping spans.
 */
internal class TextMateEngine(
    private val grammar: TextMateGrammar,
    private val mapping: TextMateScopeMapping,
) {
    private class Segment(val start: Int, val end: Int, val kind: TokenKind, val priority: Int)

    private class LineWork(val line: String, val lineIndex: Int) {
        val segments = ArrayList<Segment>()
    }

    fun lexLine(line: String, lineIndex: Int, startState: TmState): LexedLine {
        val work = LineWork(line, lineIndex)
        val stack = ArrayList(startState)
        val pos = continueWhileRules(work, stack)
        lexSegment(
            work = work,
            from = pos,
            to = line.length,
            rootEntries = grammar.entries(),
            stack = stack,
            priorityBase = 0,
        )
        return LexedLine(resolve(work), stack.toList())
    }

    /**
     * Begin/while rules must re-match at the start of each following
     * line (block quotes, continuation comments). Frames are checked
     * outermost first, each consuming its prefix; a failure pops that
     * frame and everything above it. A leading `^` in the while
     * pattern anchors at the current position, so nested quotes work.
     */
    private fun continueWhileRules(work: LineWork, stack: ArrayList<TmFrame>): Int {
        var pos = 0
        var index = 0
        while (index < stack.size) {
            val frame = stack[index]
            val whileSource = frame.whileSource
            if (whileSource == null) {
                index++
                continue
            }
            val pattern = grammar.compiledContinuation(frame.rule, "while", whileSource)
            val match = pattern.matchAt(work.line, pos)
                ?: whileMatchWithoutAnchor(frame, whileSource, work.line, pos)
            if (match == null) {
                while (stack.size > index) stack.removeAt(stack.lastIndex)
                break
            }
            val end = match.range.last + 1
            emitBaseScopes(work, pos, end, stack, upToFrame = index, contentFrame = index - 1)
            emitScope(work, pos, end, frame.rule.name, framePriority(index) + 2)
            emitCaptures(
                work, pattern, match, frame.rule.whileCaptures,
                framePriority(index) + 3,
            )
            pos = end
            index++
        }
        return pos
    }

    private fun whileMatchWithoutAnchor(
        frame: TmFrame,
        whileSource: String,
        line: String,
        pos: Int,
    ): MatchResult? {
        if (pos == 0 || !whileSource.startsWith("^")) return null
        val stripped = grammar.compiledContinuation(
            frame.rule,
            "while-unanchored",
            whileSource.substring(1),
        )
        return stripped.matchAt(line, pos)
    }

    private fun framePriority(depth: Int): Int = depth * 4 + 4

    /**
     * Lexes [from]..[to] with [stack] as the open-rule stack (mutated:
     * begin pushes, end pops) and [rootEntries] as candidates when the
     * stack is empty at this level. Used for whole lines and, with a
     * fresh stack, for capture sub-patterns.
     */
    private fun lexSegment(
        work: LineWork,
        from: Int,
        to: Int,
        rootEntries: List<TmEntry>,
        stack: ArrayList<TmFrame>,
        priorityBase: Int,
    ) {
        val line = work.line
        var pos = from
        var iterations = 0
        val maxIterations = MAX_ITERATIONS_BASE + (to - from + 1) * 32
        while (pos < to) {
            if (++iterations > maxIterations || stack.size > MAX_STACK_DEPTH) {
                // Pathological grammar (empty begin/end ping-pong):
                // stop lexing this line rather than hang the editor.
                emitBaseScopes(work, pos, to, stack, priorityBase = priorityBase)
                return
            }
            val top = stack.lastOrNull()
            val entries = if (top == null) rootEntries else grammar.entries(top.rule)
            val endPattern = top?.endSource?.let {
                grammar.compiledContinuation(top.rule, "end", it)
            }
            // Earliest match wins; ties go to the end pattern unless
            // applyEndPatternLast, then to pattern order.
            var bestEntry: TmEntry? = null
            var bestPattern: CompiledPattern? = null
            var bestMatch: MatchResult? = null
            var bestStart = Int.MAX_VALUE
            var bestIsEnd = false
            if (endPattern != null && top?.rule?.applyEndPatternLast != true) {
                val match = endPattern.find(line, pos)
                if (match != null && match.range.first < to) {
                    bestPattern = endPattern
                    bestMatch = match
                    bestStart = match.range.first
                    bestIsEnd = true
                }
            }
            for (entry in entries) {
                val pattern = entry.rule.match ?: entry.rule.begin ?: continue
                // Prefilter inside find(): a candidate that cannot
                // match strictly before bestStart loses the tie to
                // the earlier pattern, so its regex never runs.
                val limit = if (bestMatch == null) Int.MAX_VALUE else bestStart - 1
                val match = pattern.find(line, pos, limit) ?: continue
                val start = match.range.first
                if (start >= to) continue
                if (start < bestStart) {
                    bestEntry = entry
                    bestPattern = pattern
                    bestMatch = match
                    bestStart = start
                    bestIsEnd = false
                    if (start == pos && !bestIsEnd) {
                        // Cannot do better than matching here; but an
                        // end pattern with applyEndPatternLast could
                        // still tie, handled below.
                        if (endPattern == null || top?.rule?.applyEndPatternLast != true) {
                            break
                        }
                    }
                }
            }
            if (endPattern != null && top?.rule?.applyEndPatternLast == true) {
                val limit = if (bestMatch == null) Int.MAX_VALUE else bestStart - 1
                val match = endPattern.find(line, pos, limit)
                if (match != null && match.range.first < to &&
                    match.range.first < bestStart
                ) {
                    bestEntry = null
                    bestPattern = endPattern
                    bestMatch = match
                    bestStart = match.range.first
                    bestIsEnd = true
                }
            }
            val match = bestMatch
            if (match == null) {
                emitBaseScopes(work, pos, to, stack, priorityBase = priorityBase)
                return
            }
            val matchStart = match.range.first
            val matchEnd = minOf(match.range.last + 1, to)
            if (matchStart > pos) {
                emitBaseScopes(work, pos, matchStart, stack, priorityBase = priorityBase)
            }
            val depth = stack.size
            when {
                bestIsEnd && top != null -> {
                    emitBaseScopes(
                        work, matchStart, matchEnd, stack,
                        upToFrame = depth - 1, contentFrame = depth - 2,
                        priorityBase = priorityBase,
                    )
                    emitScope(
                        work, matchStart, matchEnd, top.rule.name,
                        priorityBase + framePriority(depth - 1) + 2,
                    )
                    emitCaptures(
                        work, bestPattern, match, top.rule.endCaptures,
                        priorityBase + framePriority(depth - 1) + 3,
                    )
                    stack.removeAt(stack.lastIndex)
                    pos = if (matchEnd > matchStart) matchEnd else matchStart
                    if (matchEnd == matchStart && pos < to && stack.isEmpty() &&
                        rootEntries.isEmpty()
                    ) {
                        pos++
                    }
                }
                bestEntry != null && bestEntry.rule.begin != null -> {
                    val rule = bestEntry.rule
                    emitBaseScopes(work, matchStart, matchEnd, stack, priorityBase = priorityBase)
                    for (scope in bestEntry.extraScopes) {
                        emitScope(
                            work, matchStart, matchEnd, scope,
                            priorityBase + framePriority(depth) + 1,
                        )
                    }
                    emitScope(
                        work, matchStart, matchEnd, rule.name,
                        priorityBase + framePriority(depth) + 2,
                    )
                    emitCaptures(
                        work, bestPattern, match, rule.beginCaptures,
                        priorityBase + framePriority(depth) + 3,
                    )
                    stack += TmFrame(
                        rule = rule,
                        endSource = rule.endSource?.let {
                            substituteBackreferences(it, match, rule.begin!!)
                        },
                        whileSource = rule.whileSource?.let {
                            substituteBackreferences(it, match, rule.begin!!)
                        },
                        extraScopes = bestEntry.extraScopes,
                    )
                    // Empty begin: push without advancing; the
                    // iteration cap guards against ping-pong.
                    pos = matchEnd
                }
                bestEntry != null -> {
                    val rule = bestEntry.rule
                    emitBaseScopes(work, matchStart, matchEnd, stack, priorityBase = priorityBase)
                    for (scope in bestEntry.extraScopes) {
                        emitScope(
                            work, matchStart, matchEnd, scope,
                            priorityBase + framePriority(depth) + 1,
                        )
                    }
                    emitScope(
                        work, matchStart, matchEnd, rule.name,
                        priorityBase + framePriority(depth) + 2,
                    )
                    emitCaptures(
                        work, bestPattern, match, rule.captures,
                        priorityBase + framePriority(depth) + 3,
                    )
                    pos = if (matchEnd > matchStart) {
                        matchEnd
                    } else {
                        // Empty match: emit its scopes, advance one
                        // char so the loop always makes progress.
                        if (matchStart < to) {
                            emitBaseScopes(
                                work, matchStart, matchStart + 1, stack,
                                priorityBase = priorityBase,
                            )
                        }
                        matchStart + 1
                    }
                }
                else -> {
                    emitBaseScopes(work, pos, to, stack, priorityBase = priorityBase)
                    return
                }
            }
        }
    }

    /** Scopes of the open frames (and root scope) over a text range. */
    private fun emitBaseScopes(
        work: LineWork,
        start: Int,
        end: Int,
        stack: List<TmFrame>,
        upToFrame: Int = stack.lastIndex,
        contentFrame: Int = stack.lastIndex,
        priorityBase: Int = 0,
    ) {
        if (start >= end) return
        emitScope(work, start, end, grammar.scopeName, priorityBase)
        val last = minOf(upToFrame, stack.lastIndex)
        for (index in 0..last) {
            val frame = stack[index]
            for (scope in frame.extraScopes) {
                emitScope(work, start, end, scope, priorityBase + framePriority(index) + 1)
            }
            emitScope(work, start, end, frame.rule.name, priorityBase + framePriority(index) + 2)
            // contentName applies inside the region, not to its
            // begin/end/while delimiters; delimiter callers pass a
            // contentFrame below the closing frame. Inside, it
            // outranks the frame name but not inner rules.
            if (index <= contentFrame) {
                emitScope(
                    work, start, end, frame.rule.contentName,
                    priorityBase + framePriority(index) + 3,
                )
            }
        }
    }

    private fun emitScope(
        work: LineWork,
        start: Int,
        end: Int,
        scope: String?,
        priority: Int,
    ) {
        if (scope == null || start >= end) return
        val kind = mapping.kindFor(scope) ?: return
        work.segments += Segment(start, end, kind, priority)
    }

    private fun emitCaptures(
        work: LineWork,
        pattern: CompiledPattern?,
        match: MatchResult,
        captures: Map<Int, TmCapture>,
        priority: Int,
    ) {
        if (captures.isEmpty()) return
        val placed = HashMap<Int, IntRange>()
        for ((index, capture) in captures.entries.sortedBy { it.key }) {
            val range = if (index == 0) {
                match.range
            } else {
                pattern?.captureRange(work.line, match, index, placed)
            } ?: continue
            placed[index] = range
            val start = range.first
            val end = range.last + 1
            emitScope(work, start, end, capture.name, priority)
            if (capture.patterns.isNotEmpty() && start < end) {
                lexSegment(
                    work = work,
                    from = start,
                    to = end,
                    rootEntries = grammar.entries(capture),
                    stack = ArrayList(),
                    priorityBase = priority + 1,
                )
            }
        }
    }

    /** Paints segments by priority and merges runs into spans. */
    private fun resolve(work: LineWork): List<SyntaxSpan> {
        val length = work.line.length
        if (length == 0 || work.segments.isEmpty()) return emptyList()
        val kinds = arrayOfNulls<TokenKind>(length)
        val priorities = IntArray(length) { -1 }
        for (segment in work.segments) {
            val from = maxOf(segment.start, 0)
            val to = minOf(segment.end, length)
            for (i in from until to) {
                if (segment.priority > priorities[i]) {
                    priorities[i] = segment.priority
                    kinds[i] = segment.kind
                }
            }
        }
        val spans = ArrayList<SyntaxSpan>()
        var i = 0
        while (i < length) {
            val kind = kinds[i]
            if (kind == null || kind == TokenKind.PLAIN) {
                i++
                continue
            }
            var j = i + 1
            while (j < length && kinds[j] == kind) j++
            spans += SyntaxSpan(work.lineIndex, i, j, kind)
            i = j
        }
        return spans
    }

    private companion object {
        const val MAX_ITERATIONS_BASE: Int = 10_000
        const val MAX_STACK_DEPTH: Int = 512
    }
}

/**
 * Substitutes `\1`..`\9` and `\k<name>` in an end/while pattern with
 * the literal text the begin match captured (heredoc delimiters,
 * matching tag names). The captured text is regex-escaped: it is
 * data, not pattern.
 */
internal fun substituteBackreferences(
    source: String,
    beginMatch: MatchResult,
    beginPattern: CompiledPattern,
): String {
    if (!source.contains('\\')) return source
    val sb = StringBuilder(source.length)
    var i = 0
    while (i < source.length) {
        val c = source[i]
        if (c == '\\' && i + 1 < source.length && source[i + 1] in '1'..'9') {
            val value = beginMatch.groupValues.getOrNull(source[i + 1] - '0') ?: ""
            appendEscapedLiteral(sb, value)
            i += 2
        } else if (c == '\\' && i + 2 < source.length && source[i + 1] == 'k' &&
            (source[i + 2] == '<' || source[i + 2] == '\'')
        ) {
            val terminator = if (source[i + 2] == '<') '>' else '\''
            val close = source.indexOf(terminator, i + 3)
            if (close < 0) {
                sb.append(c)
                i++
            } else {
                val name = source.substring(i + 3, close)
                val index = beginPattern.namedGroups[name]
                val value = index?.let { beginMatch.groupValues.getOrNull(it) } ?: ""
                appendEscapedLiteral(sb, value)
                i = close + 1
            }
        } else {
            sb.append(c)
            i++
        }
    }
    return sb.toString()
}

private fun appendEscapedLiteral(sb: StringBuilder, value: String) {
    for (c in value) {
        if (c in "\\.^$|?*+()[]{}#&~- " || c == '\t') sb.append('\\')
        sb.append(c)
    }
}

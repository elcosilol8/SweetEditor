package io.github.rotalexdev.sweeteditor.core

/**
 * What one [DiffChange] does to the document: lines only added, only
 * removed, or removed lines replaced by added lines.
 */
public enum class DiffKind { ADDED, REMOVED, MODIFIED }

/**
 * Intra-line emphasis inside one line of a [DiffChange].
 *
 * [lineIndex] is relative to the change (index into
 * [DiffChange.removedLines] for removed spans, into
 * [DiffChange.addedLines] for added spans), so a span can never point
 * at a line outside its own hunk. [start]/[end] are UTF-16 column
 * offsets, matching Kotlin [String] indexing and the native core.
 * [styleId] is host-registered through the session's
 * `registerTextStyle`, like every other span family. [layer] defaults
 * to [SpanLayer.OVERLAY] because intra-line emphasis is meant to win
 * over syntax highlighting; use [SpanLayer.SYNTAX] when the span *is*
 * the syntax highlighting of a removed line (the core keeps removed
 * lines out of the document, so their syntax spans travel with the
 * diff instead of the normal span batches).
 */
public data class DiffSpan(
    public val lineIndex: Int,
    public val start: Int,
    public val end: Int,
    public val styleId: Int,
    public val layer: SpanLayer = SpanLayer.OVERLAY,
)

/**
 * Style ids [EditorDiff.compute] stamps on generated intra-line spans.
 * The host registers what they look like (typically a stronger
 * added/removed background); the diff only decides where they go.
 */
public data class DiffIntraLineStyles(
    public val removedStyleId: Int,
    public val addedStyleId: Int,
    public val layer: SpanLayer = SpanLayer.OVERLAY,
)

/**
 * One normalized line-level hunk between an original document and the
 * current document.
 *
 * [currentStartLine] is the 0-based current-document line where the
 * hunk starts, or the insertion boundary when [addedLines] is empty
 * (pure removal: the removed rows render above that line, or at end of
 * file when it equals the current line count). [originalStartLine] is
 * the corresponding 0-based line in the original document.
 * [addedLines]/[removedLines] carry the line bodies without line
 * endings; the removed text must travel with the hunk because those
 * lines no longer exist in the current document, so nothing else can
 * render them.
 *
 * Invariants the native core enforces (and `encodeDiffChanges`
 * validates before anything reaches it): changes are sorted by
 * [currentStartLine], do not overlap in either document, the unchanged
 * gap between consecutive changes has the same length in both
 * documents, the first change starts at the same line in both, and a
 * change is never empty on both sides. [EditorDiff.compute] produces
 * hunks that satisfy all of them by construction.
 */
public data class DiffChange(
    public val currentStartLine: Int,
    public val addedLines: List<String>,
    public val originalStartLine: Int,
    public val removedLines: List<String>,
    public val removedSpans: List<DiffSpan> = emptyList(),
    public val addedSpans: List<DiffSpan> = emptyList(),
) {
    /** Current-document lines this hunk adds or replaces. */
    public val currentLineCount: Int get() = addedLines.size

    /** One past the last current-document line of this hunk. */
    public val currentEndLine: Int get() = currentStartLine + addedLines.size

    /** Original-document lines this hunk removes or replaces. */
    public val originalLineCount: Int get() = removedLines.size

    /** One past the last original-document line of this hunk. */
    public val originalEndLine: Int get() = originalStartLine + removedLines.size

    /** Whether this hunk only adds, only removes, or replaces lines. */
    public val kind: DiffKind
        get() = when {
            removedLines.isEmpty() -> DiffKind.ADDED
            addedLines.isEmpty() -> DiffKind.REMOVED
            else -> DiffKind.MODIFIED
        }
}

/**
 * A complete line-level diff snapshot: the hunks that turn the
 * original document into the current one, in document order.
 *
 * This is the value [EditorDecorations.diff] carries and the native
 * session forwards to the core, which renders added lines with the
 * added background and removed lines as read-only rows above their
 * hunk. Build it with [compute] from the two texts, or by hand from
 * an external diff (for example `git diff`) as long as the
 * [DiffChange] invariants hold.
 */
public data class EditorDiff(
    public val changes: List<DiffChange> = emptyList(),
) {
    /** True when the two documents are line-identical. */
    public val isEmpty: Boolean get() = changes.isEmpty()

    /** Total added/replaced current-document lines across all hunks. */
    public val addedLineCount: Int get() = changes.sumOf { it.addedLines.size }

    /** Total removed/replaced original-document lines across all hunks. */
    public val removedLineCount: Int get() = changes.sumOf { it.removedLines.size }

    /**
     * [DiffChange.addedSpans] as ordinary [LayerSpan]s on current
     * lines, in hunk order.
     *
     * Why this exists: the core has a dedicated span channel only for
     * removed lines (they are not in the document); added lines are
     * document lines, so their intra-line emphasis is a normal span
     * batch. The native session's `applyDecorations` merges these into
     * the overlay batch; hosts rendering without the session can draw
     * them the same way.
     */
    public fun addedLayerSpans(): List<LayerSpan> {
        val out = ArrayList<LayerSpan>()
        for (change in changes) {
            for (span in change.addedSpans) {
                require(span.lineIndex in change.addedLines.indices) {
                    "Added diff span lineIndex ${span.lineIndex} outside hunk at " +
                        "current line ${change.currentStartLine} (${change.addedLines.size} added lines)"
                }
                val lineLength = change.addedLines[span.lineIndex].length
                require(span.start >= 0 && span.end > span.start && span.end <= lineLength) {
                    "Invalid added diff span $span for line of length $lineLength"
                }
                require(span.styleId >= 0) { "Diff span style id must be non-negative: $span" }
                out += LayerSpan(
                    layer = span.layer,
                    line = change.currentStartLine + span.lineIndex,
                    start = span.start,
                    end = span.end,
                    styleId = span.styleId,
                )
            }
        }
        return out
    }

    public companion object {
        /** The empty diff: original and current are line-identical. */
        public val Empty: EditorDiff = EditorDiff()

        /**
         * Computes the line diff from [originalText] to [currentText].
         *
         * Pure Kotlin and deterministic: common prefix/suffix lines are
         * trimmed, the changed middle is diffed with Myers' algorithm,
         * and consecutive edits group into one [DiffChange] per hunk.
         * Line splitting and equality mirror the native core (split on
         * LF/CRLF/CR, a trailing terminator leaves a final empty line,
         * and a final line that only gains or loses its terminator
         * next to inserted/removed neighbours is unchanged), so this
         * result matches what the core computes from the same
         * original text.
         *
         * Bounds: the Myers trace is capped (see `MAX_TRACE_CELLS`);
         * a changed middle beyond the cap degrades to a single
         * replace-everything hunk instead of allocating without limit.
         * The result is still a valid diff, just not minimal.
         *
         * When [intraLineStyles] is given, removed/added lines are
         * paired by index inside each hunk and their differing
         * character runs become [DiffChange.removedSpans] /
         * [DiffChange.addedSpans] with those style ids. Pairs whose
         * combined length exceeds the same trace cap get no spans
         * rather than an unbounded computation.
         */
        public fun compute(
            originalText: String,
            currentText: String,
            intraLineStyles: DiffIntraLineStyles? = null,
        ): EditorDiff {
            val original = splitLines(originalText)
            val current = splitLines(currentText)

            var prefix = 0
            while (prefix < original.size && prefix < current.size &&
                linesEqual(original[prefix], current[prefix])
            ) {
                prefix++
            }
            var suffix = 0
            while (suffix < original.size - prefix && suffix < current.size - prefix &&
                linesEqual(original[original.size - 1 - suffix], current[current.size - 1 - suffix])
            ) {
                suffix++
            }

            val originalMiddle = original.size - prefix - suffix
            val currentMiddle = current.size - prefix - suffix
            if (originalMiddle == 0 && currentMiddle == 0) return Empty

            val ops = myersOps(originalMiddle, currentMiddle) { i, j ->
                linesEqual(original[prefix + i], current[prefix + j])
            } ?: (List(originalMiddle) { DiffOp.DELETE } + List(currentMiddle) { DiffOp.INSERT })

            val changes = ArrayList<DiffChange>()
            var originalLine = prefix
            var currentLine = prefix
            var removed = ArrayList<String>()
            var added = ArrayList<String>()
            var hunkOriginalStart = prefix
            var hunkCurrentStart = prefix

            fun flush() {
                if (removed.isEmpty() && added.isEmpty()) return
                changes += DiffChange(
                    currentStartLine = hunkCurrentStart,
                    addedLines = added,
                    originalStartLine = hunkOriginalStart,
                    removedLines = removed,
                )
                removed = ArrayList()
                added = ArrayList()
            }

            for (op in ops) {
                when (op) {
                    DiffOp.EQUAL -> {
                        flush()
                        originalLine++
                        currentLine++
                        hunkOriginalStart = originalLine
                        hunkCurrentStart = currentLine
                    }
                    DiffOp.DELETE -> {
                        if (removed.isEmpty() && added.isEmpty()) {
                            hunkOriginalStart = originalLine
                            hunkCurrentStart = currentLine
                        }
                        removed += original[originalLine].text
                        originalLine++
                    }
                    DiffOp.INSERT -> {
                        if (removed.isEmpty() && added.isEmpty()) {
                            hunkOriginalStart = originalLine
                            hunkCurrentStart = currentLine
                        }
                        added += current[currentLine].text
                        currentLine++
                    }
                }
            }
            flush()

            val result = EditorDiff(changes)
            return if (intraLineStyles == null) result else result.withIntraLineSpans(intraLineStyles)
        }
    }
}

/** Pairs removed/added lines by index and stamps their differing runs. */
private fun EditorDiff.withIntraLineSpans(styles: DiffIntraLineStyles): EditorDiff {
    require(styles.removedStyleId >= 0 && styles.addedStyleId >= 0) {
        "Intra-line style ids must be non-negative: $styles"
    }
    return EditorDiff(
        changes.map { change ->
            val pairs = minOf(change.removedLines.size, change.addedLines.size)
            if (pairs == 0) return@map change
            val removedSpans = ArrayList<DiffSpan>()
            val addedSpans = ArrayList<DiffSpan>()
            for (index in 0 until pairs) {
                val (removedRuns, addedRuns) = differingRuns(
                    change.removedLines[index],
                    change.addedLines[index],
                ) ?: continue
                for ((start, end) in removedRuns) {
                    removedSpans += DiffSpan(index, start, end, styles.removedStyleId, styles.layer)
                }
                for ((start, end) in addedRuns) {
                    addedSpans += DiffSpan(index, start, end, styles.addedStyleId, styles.layer)
                }
            }
            change.copy(removedSpans = removedSpans, addedSpans = addedSpans)
        },
    )
}

/**
 * Differing UTF-16 runs between two lines, as (removed runs, added
 * runs), or null when the pair exceeds the trace cap. Diffing runs
 * over code points so a span boundary never splits a surrogate pair;
 * offsets are mapped back to UTF-16 columns.
 */
private fun differingRuns(removed: String, added: String): Pair<List<Pair<Int, Int>>, List<Pair<Int, Int>>>? {
    val removedPoints = codePoints(removed)
    val addedPoints = codePoints(added)
    val ops = myersOps(removedPoints.size, addedPoints.size) { i, j ->
        removedPoints[i] == addedPoints[j]
    } ?: return null

    val removedRuns = ArrayList<Pair<Int, Int>>()
    val addedRuns = ArrayList<Pair<Int, Int>>()
    var removedIndex = 0
    var addedIndex = 0
    var removedRunStart = -1
    var addedRunStart = -1

    fun closeRemoved() {
        if (removedRunStart >= 0) {
            removedRuns += removedRunStart to utf16Offset(removed, removedIndex)
            removedRunStart = -1
        }
    }

    fun closeAdded() {
        if (addedRunStart >= 0) {
            addedRuns += addedRunStart to utf16Offset(added, addedIndex)
            addedRunStart = -1
        }
    }

    for (op in ops) {
        when (op) {
            DiffOp.EQUAL -> {
                closeRemoved()
                closeAdded()
                removedIndex++
                addedIndex++
            }
            DiffOp.DELETE -> {
                if (removedRunStart < 0) removedRunStart = utf16Offset(removed, removedIndex)
                removedIndex++
            }
            DiffOp.INSERT -> {
                if (addedRunStart < 0) addedRunStart = utf16Offset(added, addedIndex)
                addedIndex++
            }
        }
    }
    closeRemoved()
    closeAdded()
    return removedRuns to addedRuns
}

/** Code points of [text] in order; lone surrogates pass through as-is. */
private fun codePoints(text: String): IntArray {
    val out = ArrayList<Int>(text.length)
    var i = 0
    while (i < text.length) {
        val c = text[i]
        if (c.isHighSurrogate() && i + 1 < text.length && text[i + 1].isLowSurrogate()) {
            out += 0x10000 + ((c.code - 0xD800) shl 10) + (text[i + 1].code - 0xDC00)
            i += 2
        } else {
            out += c.code
            i++
        }
    }
    return IntArray(out.size) { out[it] }
}

/** UTF-16 offset of the [codePointIndex]-th code point in [text]. */
private fun utf16Offset(text: String, codePointIndex: Int): Int {
    var offset = 0
    var seen = 0
    while (seen < codePointIndex && offset < text.length) {
        offset += if (
            text[offset].isHighSurrogate() &&
            offset + 1 < text.length && text[offset + 1].isLowSurrogate()
        ) {
            2
        } else {
            1
        }
        seen++
    }
    return offset
}

private enum class LineEnding { NONE, LF, CRLF, CR }

private class RawLine(val text: String, val ending: LineEnding)

/**
 * Splits like the native core: LF, CRLF and CR all terminate a line,
 * and the text after the last terminator (possibly empty) is always a
 * final line, so `""` is one empty line and `"a\n"` is two lines.
 */
private fun splitLines(text: String): List<RawLine> {
    val lines = ArrayList<RawLine>()
    var start = 0
    var i = 0
    while (i < text.length) {
        when (text[i]) {
            '\r' -> {
                val crlf = i + 1 < text.length && text[i + 1] == '\n'
                lines += RawLine(text.substring(start, i), if (crlf) LineEnding.CRLF else LineEnding.CR)
                i += if (crlf) 2 else 1
                start = i
            }
            '\n' -> {
                lines += RawLine(text.substring(start, i), LineEnding.LF)
                i++
                start = i
            }
            else -> i++
        }
    }
    lines += RawLine(text.substring(start), LineEnding.NONE)
    return lines
}

/**
 * Core line equality: same body, and either the same terminator or one
 * side unterminated (a final line gaining/losing its terminator when
 * neighbours are inserted or removed is structural, not a change).
 * A real terminator-style change (LF vs CRLF) is a replacement.
 */
private fun linesEqual(a: RawLine, b: RawLine): Boolean =
    a.text == b.text &&
        (a.ending == b.ending || a.ending == LineEnding.NONE || b.ending == LineEnding.NONE)

private enum class DiffOp { EQUAL, DELETE, INSERT }

/**
 * Cap on Myers trace cells (`(2 * (n + m) + 1) * (n + m + 1)` ints),
 * mirroring the native core's bound so the Kotlin computation never
 * allocates more than the core would for the same input.
 */
private const val MAX_TRACE_CELLS: Long = 8L * 1024 * 1024

/**
 * Myers O(ND) edit script turning the first sequence into the second,
 * or null when the trace would exceed [MAX_TRACE_CELLS]. Deterministic:
 * at each step a deletion is preferred over an insertion when both
 * reach equally far, which groups a replacement's removed lines before
 * its added lines inside a hunk.
 */
private fun myersOps(
    originalCount: Int,
    currentCount: Int,
    equal: (originalIndex: Int, currentIndex: Int) -> Boolean,
): List<DiffOp>? {
    if (originalCount == 0) return List(currentCount) { DiffOp.INSERT }
    if (currentCount == 0) return List(originalCount) { DiffOp.DELETE }
    val max = originalCount + currentCount
    if ((2L * max + 1) * (max + 1) > MAX_TRACE_CELLS) return null

    val offset = max
    val frontier = IntArray(2 * max + 1)
    val trace = ArrayList<IntArray>(max + 1)
    var solvedDistance = -1
    for (distance in 0..max) {
        trace += frontier.copyOf()
        var diagonal = -distance
        while (diagonal <= distance) {
            var x = if (
                diagonal == -distance ||
                (diagonal != distance &&
                    frontier[offset + diagonal - 1] < frontier[offset + diagonal + 1])
            ) {
                frontier[offset + diagonal + 1]
            } else {
                frontier[offset + diagonal - 1] + 1
            }
            var y = x - diagonal
            while (x < originalCount && y < currentCount && equal(x, y)) {
                x++
                y++
            }
            frontier[offset + diagonal] = x
            if (x >= originalCount && y >= currentCount) {
                solvedDistance = distance
                break
            }
            diagonal += 2
        }
        if (solvedDistance >= 0) break
    }
    check(solvedDistance >= 0) { "Myers diff did not converge for $originalCount/$currentCount" }

    val reversed = ArrayList<DiffOp>()
    var x = originalCount
    var y = currentCount
    for (distance in solvedDistance downTo 1) {
        val previous = trace[distance]
        val diagonal = x - y
        val previousDiagonal = if (
            diagonal == -distance ||
            (diagonal != distance &&
                previous[offset + diagonal - 1] < previous[offset + diagonal + 1])
        ) {
            diagonal + 1
        } else {
            diagonal - 1
        }
        val previousX = previous[offset + previousDiagonal]
        val previousY = previousX - previousDiagonal
        while (x > previousX && y > previousY) {
            reversed += DiffOp.EQUAL
            x--
            y--
        }
        if (x == previousX) {
            reversed += DiffOp.INSERT
            y--
        } else {
            reversed += DiffOp.DELETE
            x--
        }
    }
    while (x > 0 && y > 0) {
        reversed += DiffOp.EQUAL
        x--
        y--
    }
    while (x > 0) {
        reversed += DiffOp.DELETE
        x--
    }
    while (y > 0) {
        reversed += DiffOp.INSERT
        y--
    }
    reversed.reverse()
    return reversed
}

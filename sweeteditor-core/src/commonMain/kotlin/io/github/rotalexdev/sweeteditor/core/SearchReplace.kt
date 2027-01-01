package io.github.rotalexdev.sweeteditor.core

/**
 * Options for one search. Immutable; copy to change, then start a new
 * [SearchSession] — a session never changes its own options, so its
 * matches always describe exactly the query and options it reports.
 */
public data class SearchOptions(
    /** Match regardless of letter case, in both literal and regex mode. */
    public val ignoreCase: Boolean = false,
    /**
     * Only match when the characters directly before and after the match
     * are not word characters (letter, digit or `_`, the same definition
     * [SweetEditorState.wordRangeAt] uses). Applies in both modes.
     */
    public val wholeWord: Boolean = false,
    /**
     * Treat the query as a Kotlin [Regex] instead of literal text.
     * The dialect is the platform regex engine's; `^` and `$` anchor at
     * line boundaries, and `.` does not cross a line break.
     */
    public val regex: Boolean = false,
)

/**
 * Outcome of starting a search. Why a result type instead of an
 * exception: an invalid regex is ordinary user input while typing a
 * query, so the host renders [InvalidPattern] inline instead of
 * catching. An empty query is not an error; it yields a session with
 * no matches.
 */
public sealed interface SearchResult {
    /** The search ran; [session] holds its matches and active match. */
    public data class Success(public val session: SearchSession) : SearchResult

    /** The regex query did not compile; [message] is the engine's reason, if any. */
    public data class InvalidPattern(
        public val query: String,
        public val message: String?,
    ) : SearchResult
}

/**
 * Outcome of a replace. Why it returns text instead of editing: the
 * compiled core session owns the document, so the host applies [text]
 * through that session (one undo step) and adopts [session], which is
 * already recomputed over [text]. Nothing here mutates a document.
 */
public data class ReplaceResult(
    /** Full document text after the replacement. */
    public val text: String,
    /** How many matches were replaced; 0 means [text] is unchanged. */
    public val replacementCount: Int,
    /**
     * The last inserted replacement as a selection in [text], so the
     * host can reveal what changed; null when nothing was replaced.
     */
    public val selection: Selection?,
    /**
     * Session recomputed over [text] with the same query and options.
     * Its active match is the first match starting at or after the end
     * of the last inserted replacement, wrapping to the first match.
     */
    public val session: SearchSession,
)

/**
 * One immutable search over a document snapshot: query, options,
 * matches and which match is active.
 *
 * Why immutable and pure: the compiled core owns editing, so search
 * only ever reads a snapshot and hands replacement text back for the
 * host to apply through the core. [next]/[previous] return a new
 * session instead of moving a cursor inside this one, which keeps the
 * session safe to hoist as UI state. If the document changes outside
 * [replaceCurrent]/[replaceAll], start a new session; this one's
 * offsets describe its own [document] snapshot only.
 *
 * Matches are non-overlapping, left to right, in UTF-16 offsets —
 * the same [SearchMatch] coordinates [SweetEditorState.search] returns.
 */
public class SearchSession internal constructor(
    /** Snapshot this session searched; offsets refer to its text. */
    public val document: EditorDocument,
    /** Query as given, literal or regex depending on [options]. */
    public val query: String,
    /** Options this session searched with. */
    public val options: SearchOptions,
    private val rawMatches: List<RawMatch>,
    /** Index into [matches] of the active match, or -1 when there are none. */
    public val activeIndex: Int,
) {
    /** All matches, in document order. */
    public val matches: List<SearchMatch> = rawMatches.map { SearchMatch(it.start, it.end) }

    /** Number of matches; 0 for an empty query or no hits. */
    public val matchCount: Int get() = matches.size

    /** The active match, or null when there are no matches. */
    public val activeMatch: SearchMatch? get() = matches.getOrNull(activeIndex)

    /**
     * The active match as a line/column [Selection], ready to hand to
     * the core session to reveal and select; null when no matches.
     */
    public val activeSelection: Selection?
        get() = activeMatch?.let { selectionOf(document, it.start, it.end) }

    /**
     * Session with the following match active, wrapping from the last
     * match back to the first. Returns this session when there are no
     * matches, so hosts can call it unconditionally from a key binding.
     */
    public fun next(): SearchSession =
        if (rawMatches.isEmpty()) this
        else SearchSession(document, query, options, rawMatches, (activeIndex + 1) % rawMatches.size)

    /** Session with the preceding match active, wrapping to the last. */
    public fun previous(): SearchSession =
        if (rawMatches.isEmpty()) this
        else SearchSession(
            document, query, options, rawMatches,
            (activeIndex - 1 + rawMatches.size) % rawMatches.size,
        )

    /**
     * Replace only the active match. In regex mode [replacement] may
     * reference groups: `$1`–`$9`, `${name}` or `${12}` for named and
     * higher groups, `$0` for the whole match, `$$` for a literal `$`.
     * A group that exists but did not participate expands to nothing;
     * a reference to a group that does not exist is left as written,
     * so a typo stays visible instead of silently deleting text. In
     * literal mode [replacement] is inserted verbatim.
     */
    public fun replaceCurrent(replacement: String): ReplaceResult {
        val raw = rawMatches.getOrNull(activeIndex)
            ?: return ReplaceResult(document.text, 0, null, this)
        val inserted = expand(replacement, raw)
        val newText = document.text.replaceRange(raw.start, raw.end, inserted)
        return replaced(newText, count = 1, lastStart = raw.start, lastEnd = raw.start + inserted.length)
    }

    /**
     * Replace every match in one pass, with the same [replacement]
     * expansion rules as [replaceCurrent]. Matches are taken from this
     * session's snapshot, so replacement text is never re-scanned
     * during the pass even when it contains the query.
     */
    public fun replaceAll(replacement: String): ReplaceResult {
        if (rawMatches.isEmpty()) return ReplaceResult(document.text, 0, null, this)
        val text = document.text
        val out = StringBuilder(text.length)
        var copiedUntil = 0
        var lastStart = 0
        var lastEnd = 0
        for (raw in rawMatches) {
            out.append(text, copiedUntil, raw.start)
            val inserted = expand(replacement, raw)
            lastStart = out.length
            out.append(inserted)
            lastEnd = out.length
            copiedUntil = raw.end
        }
        out.append(text, copiedUntil, text.length)
        return replaced(out.toString(), count = rawMatches.size, lastStart = lastStart, lastEnd = lastEnd)
    }

    override fun toString(): String =
        "SearchSession(query=$query, options=$options, matches=${matches.size}, activeIndex=$activeIndex)"

    /** Build the [ReplaceResult] with a session recomputed over [newText]. */
    private fun replaced(newText: String, count: Int, lastStart: Int, lastEnd: Int): ReplaceResult {
        val newDocument = EditorDocument(newText, document.languageId, document.version + 1)
        // The pattern compiled once for this session, so it compiles again.
        val raw = findRawMatches(newText, query, options, compile(query, options))
        val active = raw.indexOfFirst { it.start >= lastEnd }.let { if (it >= 0) it else if (raw.isEmpty()) -1 else 0 }
        val session = SearchSession(newDocument, query, options, raw, active)
        return ReplaceResult(newText, count, selectionOf(newDocument, lastStart, lastEnd), session)
    }

    /** Inserted text for [raw]: group expansion in regex mode, verbatim otherwise. */
    private fun expand(replacement: String, raw: RawMatch): String =
        if (options.regex) expandGroups(replacement, raw) else replacement

    public companion object {
        /**
         * Search [document] for [query]. The active match is the first
         * match that does not end at or before [fromOffset] (UTF-16
         * units, typically the caret), wrapping to the first match;
         * -1 when there are no matches. Returns
         * [SearchResult.InvalidPattern] instead of throwing when a
         * regex query does not compile.
         */
        public fun search(
            document: EditorDocument,
            query: String,
            options: SearchOptions = SearchOptions(),
            fromOffset: Int = 0,
        ): SearchResult {
            val regex = try {
                compile(query, options)
            } catch (e: Throwable) {
                // Throwable, not Exception: on JS/Wasm an invalid
                // pattern surfaces as a JS SyntaxError, which is not a
                // Kotlin Exception subclass.
                return SearchResult.InvalidPattern(query, e.message)
            }
            val raw = findRawMatches(document.text, query, options, regex)
            val from = fromOffset.coerceIn(0, document.text.length)
            val active = raw.indexOfFirst { it.end > from }
                .let { if (it >= 0) it else if (raw.isEmpty()) -1 else 0 }
            return SearchResult.Success(SearchSession(document, query, options, raw, active))
        }

        /** Search raw [text]; same contract as the [EditorDocument] overload. */
        public fun search(
            text: String,
            query: String,
            options: SearchOptions = SearchOptions(),
            fromOffset: Int = 0,
        ): SearchResult = search(EditorDocument(text), query, options, fromOffset)
    }
}

/**
 * Start a search over this state's snapshot, with the match at or
 * after the caret active. Why here: the snapshot and caret are what a
 * find bar needs, and both already live on [SweetEditorState]; the
 * search itself stays a pure function of that snapshot.
 */
public fun SweetEditorState.searchSession(
    query: String,
    options: SearchOptions = SearchOptions(),
): SearchResult = SearchSession.search(document, query, options, caretOffset())

/** One match plus its regex groups, kept internal so the public surface stays offsets. */
internal class RawMatch(
    val start: Int,
    val end: Int,
    /** Group values by index; index 0 is the whole match, null = did not participate. */
    val groups: List<String?>,
    /** Group values by name; only names the pattern actually declares. */
    val namedGroups: Map<String, String?>,
)

/** Compile [query] when regex mode is on; null in literal mode. Throws on a bad pattern. */
private fun compile(query: String, options: SearchOptions): Regex? {
    if (!options.regex || query.isEmpty()) return null
    val flags = mutableSetOf(RegexOption.MULTILINE)
    if (options.ignoreCase) flags.add(RegexOption.IGNORE_CASE)
    return Regex(query, flags)
}

private fun isWordChar(c: Char): Boolean = c.isLetterOrDigit() || c == '_'

private fun isWholeWord(text: String, start: Int, end: Int): Boolean =
    (start == 0 || !isWordChar(text[start - 1])) &&
        (end == text.length || !isWordChar(text[end]))

private fun findRawMatches(
    text: String,
    query: String,
    options: SearchOptions,
    regex: Regex?,
): List<RawMatch> {
    if (query.isEmpty() || text.isEmpty()) return emptyList()
    val out = mutableListOf<RawMatch>()
    if (regex != null) {
        val names = namedGroupNames(query)
        for (match in regex.findAll(text)) {
            val start = match.range.first
            val end = match.range.last + 1
            if (options.wholeWord && !isWholeWord(text, start, end)) continue
            val named = names.mapNotNull { name ->
                // A name the scanner guessed but the engine does not know
                // must not fail the search; it simply never expands.
                val group = try {
                    match.groups[name]
                } catch (e: Throwable) {
                    return@mapNotNull null
                }
                name to group?.value
            }.toMap()
            out.add(RawMatch(start, end, match.groups.map { it?.value }, named))
        }
        return out
    }
    var from = 0
    while (from <= text.length - query.length) {
        val idx = text.indexOf(query, from, options.ignoreCase)
        if (idx < 0) break
        val end = idx + query.length
        if (options.wholeWord && !isWholeWord(text, idx, end)) {
            // Advance by one, not past the candidate: a valid match may
            // overlap a rejected one.
            from = idx + 1
            continue
        }
        out.add(RawMatch(idx, end, listOf(text.substring(idx, end)), emptyMap()))
        from = end
    }
    return out
}

/**
 * Names declared as `(?<name>...)` in [pattern]. Why scan instead of
 * asking the engine: Kotlin's common [MatchGroupCollection] can look a
 * name up but cannot enumerate names, and `${name}` expansion needs to
 * tell a declared group from a typo.
 */
private fun namedGroupNames(pattern: String): List<String> {
    val names = mutableListOf<String>()
    var i = 0
    while (i < pattern.length) {
        when {
            pattern[i] == '\\' -> i += 2
            pattern[i] == '[' -> {
                i++
                if (i < pattern.length && pattern[i] == '^') i++
                if (i < pattern.length && pattern[i] == ']') i++
                while (i < pattern.length && pattern[i] != ']') {
                    if (pattern[i] == '\\') i++
                    i++
                }
                i++
            }
            pattern.startsWith("(?<", i) && i + 3 < pattern.length &&
                pattern[i + 3] != '=' && pattern[i + 3] != '!' -> {
                val close = pattern.indexOf('>', i + 3)
                if (close < 0) break
                names.add(pattern.substring(i + 3, close))
                i = close + 1
            }
            else -> i++
        }
    }
    return names
}

/** Expand `$` group references in [replacement] against [raw]; see [SearchSession.replaceCurrent]. */
private fun expandGroups(replacement: String, raw: RawMatch): String {
    if ('$' !in replacement) return replacement
    val out = StringBuilder(replacement.length)
    var i = 0
    while (i < replacement.length) {
        val c = replacement[i]
        if (c != '$' || i == replacement.lastIndex) {
            out.append(c)
            i++
            continue
        }
        val next = replacement[i + 1]
        when {
            next == '$' -> {
                out.append('$')
                i += 2
            }
            next.isDigit() -> {
                val index = next - '0'
                if (index < raw.groups.size) out.append(raw.groups[index] ?: "")
                else out.append('$').append(next)
                i += 2
            }
            next == '{' -> {
                val close = replacement.indexOf('}', i + 2)
                if (close < 0) {
                    out.append(c)
                    i++
                    continue
                }
                val key = replacement.substring(i + 2, close)
                val index = key.toIntOrNull()
                when {
                    index != null && index in raw.groups.indices ->
                        out.append(raw.groups[index] ?: "")
                    index == null && key in raw.namedGroups ->
                        out.append(raw.namedGroups[key] ?: "")
                    else -> out.append(replacement, i, close + 1)
                }
                i = close + 1
            }
            else -> {
                out.append(c)
                i++
            }
        }
    }
    return out.toString()
}

private fun selectionOf(document: EditorDocument, start: Int, end: Int): Selection {
    val a = document.cursorAt(start)
    val b = document.cursorAt(end)
    return Selection(a.line, a.col, b.line, b.col)
}

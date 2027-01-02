package io.github.rotalexdev.sweeteditor.textmate

/**
 * Oniguruma-to-Kotlin regex translation. TextMate grammars are written
 * for Oniguruma; Kotlin [Regex] is JVM regex on JVM/Android, JS
 * `RegExp` on JS/Wasm and ICU on iOS, none of which accept Oniguruma
 * syntax verbatim (JS even throws on `(?i)`). Patterns are translated
 * once, at grammar parse time, and anything that cannot be translated
 * faithfully fails loudly there with the pattern named — a pattern
 * must never silently match the wrong text. See docs/TEXTMATE.md for
 * the exact supported/unsupported lists.
 */

/** Span of one capturing group inside the translated pattern text. */
internal class GroupSpan(val open: Int, val close: Int)

/** Result of translating one Oniguruma pattern. */
internal class TranslatedPattern(
    val pattern: String,
    val options: Set<RegexOption>,
    /** True when the pattern started with `\G`: match only at the search position. */
    val anchoredAtSearchStart: Boolean,
    /** Group spans indexed by group number; index 0 is always null. */
    val groupSpans: List<GroupSpan?>,
    val namedGroups: Map<String, Int>,
    /** Groups that can capture more than once (quantified, or inside a quantified group). */
    val repeatedGroups: Set<Int>,
)

/**
 * One compiled grammar pattern: translated once, reused for every
 * line. Carries the prefilters the engine uses to avoid running every
 * pattern at every position: a literal prefix (found with
 * [String.indexOf]), a first-character set (scanned for directly), or
 * a line-start anchor. A null prefilter means "can match anywhere",
 * never "matches nothing".
 */
internal class CompiledPattern private constructor(
    val source: String,
    private val translated: TranslatedPattern,
    val regex: Regex,
    /** Possible first characters of a match, or null when unconstrained. */
    val firstChars: Set<Char>?,
    /** Literal text every match starts with, or null. */
    val literalPrefix: String?,
    /** True when every alternative is anchored with `^` (line start only). */
    val anchoredLineStart: Boolean,
) {
    // ASCII lookup table for firstChars: set membership per scanned
    // character was the hot spot of the prefilter.
    private val firstCharTable: BooleanArray? = firstChars?.let { chars ->
        BooleanArray(128).also { table ->
            for (c in chars) if (c.code < 128) table[c.code] = true
        }
    }

    val anchoredAtSearchStart: Boolean get() = translated.anchoredAtSearchStart
    val namedGroups: Map<String, Int> get() = translated.namedGroups

    private val auxCache = HashMap<Int, Regex?>()

    /**
     * Earliest match at or after [pos], or null. [bestStart] is the
     * best match start found so far by the caller: when the prefilter
     * proves this pattern cannot match at or before it, the regex is
     * not run at all. That is what keeps earliest-match selection
     * cheap with grammars of hundreds of patterns.
     */
    fun find(line: String, pos: Int, bestStart: Int = Int.MAX_VALUE): MatchResult? {
        if (anchoredLineStart && pos > 0) return null
        if (anchoredAtSearchStart) {
            if (pos > bestStart) return null
            return regex.matchAt(line, pos)
        }
        val earliest = earliestPossible(line, pos) ?: return null
        if (earliest > bestStart) return null
        return regex.find(line, pos)
    }

    /** Match anchored exactly at [pos] (while patterns), or null. */
    fun matchAt(line: String, pos: Int): MatchResult? = regex.matchAt(line, pos)

    private fun earliestPossible(line: String, pos: Int): Int? {
        val prefix = literalPrefix
        if (prefix != null) {
            val index = line.indexOf(prefix, pos)
            return if (index < 0) null else index
        }
        val first = firstChars ?: return pos
        val table = firstCharTable
        var i = pos
        while (i < line.length) {
            val c = line[i]
            val hit = if (table != null && c.code < 128) table[c.code] else c in first
            if (hit) return i
            i++
        }
        return null
    }

    /**
     * Range of capture [group] in [match], or null when the group did
     * not participate or matched empty. Common Kotlin exposes capture
     * values but not their ranges, so the range is recovered with an
     * auxiliary pattern: the translated pattern cut at the group's
     * opening (resp. closing) parenthesis, with the remainder required
     * by lookahead to reach the match end. Backtracking then finds
     * the same split the original match used. Groups inside repeated
     * constructs fall back to searching for the captured value, which
     * can misplace a capture when the same text repeats inside the
     * match; that limit is documented in docs/TEXTMATE.md.
     */
    fun captureRange(
        line: String,
        match: MatchResult,
        group: Int,
        placed: Map<Int, IntRange>,
    ): IntRange? {
        if (group == 0) return match.range
        val value = match.groupValues.getOrNull(group) ?: return null
        if (value.isEmpty()) return null
        val matchStart = match.range.first
        val matchEnd = match.range.last + 1
        // Fast path: a value occurring once inside the match is
        // unambiguous, no auxiliary pattern needed. Most captures
        // (names, keywords) are unique within their match.
        val firstOccurrence = line.indexOf(value, matchStart)
        val secondOccurrence = if (firstOccurrence < 0) {
            -1
        } else {
            line.indexOf(value, firstOccurrence + 1)
        }
        if (firstOccurrence in matchStart..(matchEnd - value.length) &&
            (secondOccurrence < 0 || secondOccurrence > matchEnd - value.length)
        ) {
            return firstOccurrence until firstOccurrence + value.length
        }
        val span = translated.groupSpans.getOrNull(group)
        if (span != null && group !in translated.repeatedGroups) {
            val start = auxBoundary(line, matchStart, matchEnd, span.open)
            var endCut = span.close
            // A quantifier on the group belongs to the prefix side:
            // the capture ends after the last repetition it allows.
            endCut += quantifierLengthAt(translated.pattern, endCut)
            val end = auxBoundary(line, matchStart, matchEnd, endCut)
            if (start != null && end != null && start <= end &&
                line.substring(start, end) == value
            ) {
                return start until end
            }
        }
        return searchValue(line, value, matchStart, matchEnd, group, placed)
    }

    private fun searchValue(
        line: String,
        value: String,
        matchStart: Int,
        matchEnd: Int,
        group: Int,
        placed: Map<Int, IntRange>,
    ): IntRange? {
        if (group in translated.repeatedGroups) {
            // A repeated group holds its last iteration's text.
            val index = line.lastIndexOf(value, matchEnd - value.length)
            return if (index >= matchStart) index until index + value.length else null
        }
        // Nested capture: search inside the smallest earlier capture
        // that strictly contains the value; otherwise continue after
        // the last earlier capture (sequential groups).
        var floor = matchStart
        var container: IntRange? = null
        for ((_, range) in placed) {
            val length = range.last - range.first + 1
            if (length > value.length &&
                line.indexOf(value, range.first) in range.first..(range.last - value.length + 1)
            ) {
                if (container == null || length < container.last - container.first + 1) {
                    container = range
                }
            }
        }
        if (container != null) {
            floor = container.first
        } else {
            for ((_, range) in placed) {
                if (range.last + 1 > floor) floor = range.last + 1
            }
            if (floor > matchEnd - value.length) floor = matchStart
        }
        val index = line.indexOf(value, floor)
        return if (index in matchStart..(matchEnd - value.length)) {
            index until index + value.length
        } else {
            null
        }
    }

    /** Position where the pattern prefix ending at [cut] stops matching. */
    private fun auxBoundary(line: String, matchStart: Int, matchEnd: Int, cut: Int): Int? {
        val aux = auxCache.getOrPut(cut) { buildAux(cut) } ?: return null
        // Match against the line up to the match end so `$` in the
        // lookahead means "end of the original match" while lookbehind
        // and `\b` still see the text before the match.
        val input = line.substring(0, matchEnd)
        val auxMatch = aux.matchAt(input, matchStart) ?: return null
        return auxMatch.range.last + 1
    }

    private fun buildAux(cut: Int): Regex? {
        val pattern = translated.pattern
        val prefix = pattern.substring(0, cut)
        val rest = cleanRest(pattern.substring(cut))
        val closedPrefix = prefix + ")".repeat(openGroupDepth(prefix))
        val auxSource = "(?:$closedPrefix)(?=(?:$rest)$)"
        return try {
            Regex(auxSource, translated.options)
        } catch (e: Throwable) {
            null
        }
    }

    companion object {
        /** Translates and compiles [source]; [context] names it in errors. */
        fun compile(source: String, context: String): CompiledPattern {
            val translated = OnigurumaTranslator(source, context).translate()
            val regex = try {
                Regex(translated.pattern, translated.options)
            } catch (e: Throwable) {
                throw TextMateException(
                    "invalid regex in $context: /$source/ (${e.message})",
                )
            }
            val ignoreCase = RegexOption.IGNORE_CASE in translated.options
            val analysis = FirstSetAnalyzer(translated.pattern, ignoreCase)
            return CompiledPattern(
                source = source,
                translated = translated,
                regex = regex,
                firstChars = analysis.firstChars(),
                literalPrefix = if (ignoreCase) null else analysis.literalPrefix(),
                anchoredLineStart = analysis.anchoredLineStart(),
            )
        }
    }
}

/** Length of a quantifier token starting at [index] in [pattern], else 0. */
internal fun quantifierLengthAt(pattern: String, index: Int): Int {
    if (index >= pattern.length) return 0
    var length = when (pattern[index]) {
        '*', '+', '?' -> 1
        '{' -> {
            val close = pattern.indexOf('}', index)
            if (close < 0) return 0
            val body = pattern.substring(index + 1, close)
            if (body.all { it.isDigit() || it == ',' } && body.any { it.isDigit() }) {
                close - index + 1
            } else {
                return 0
            }
        }
        else -> return 0
    }
    if (index + length < pattern.length && pattern[index + length] == '?') length++
    return length
}

/** Number of groups left open at the end of a pattern fragment. */
internal fun openGroupDepth(fragment: String): Int {
    var depth = 0
    var i = 0
    var inClass = false
    while (i < fragment.length) {
        val c = fragment[i]
        when {
            c == '\\' -> i++
            inClass -> if (c == ']') inClass = false
            c == '[' -> inClass = true
            c == '(' -> depth++
            c == ')' -> if (depth > 0) depth--
        }
        i++
    }
    return depth
}

/**
 * Removes closing parentheses in [rest] that close groups opened
 * before the cut (plus any quantifier on them), so the remainder is a
 * standalone pattern for the auxiliary lookahead.
 */
internal fun cleanRest(rest: String): String {
    val sb = StringBuilder(rest.length)
    var depth = 0
    var i = 0
    var inClass = false
    while (i < rest.length) {
        val c = rest[i]
        when {
            c == '\\' && i + 1 < rest.length -> {
                sb.append(c)
                sb.append(rest[i + 1])
                i += 2
            }
            inClass -> {
                sb.append(c)
                if (c == ']') inClass = false
                i++
            }
            c == '[' -> {
                inClass = true
                sb.append(c)
                i++
            }
            c == '(' -> {
                depth++
                sb.append(c)
                i++
            }
            c == ')' && depth == 0 -> {
                // Closes a group from before the cut: drop it and a
                // quantifier applying to that group.
                i++
                i += quantifierLengthAt(rest, i)
            }
            c == ')' -> {
                depth--
                sb.append(c)
                i++
            }
            else -> {
                sb.append(c)
                i++
            }
        }
    }
    return sb.toString()
}

/**
 * Conservative first-character analysis of a translated pattern, for
 * the engine prefilter. Anything it cannot prove becomes null
 * (unconstrained), so the prefilter can only skip work, never matches.
 */
internal class FirstSetAnalyzer(
    private val pattern: String,
    private val ignoreCase: Boolean,
) {
    private var pos: Int = 0

    /** First characters of any match, or null when unconstrained/empty-matchable. */
    fun firstChars(): Set<Char>? {
        pos = 0
        val result = alternation(stopAtParen = false)
        if (result.canMatchEmpty) return null
        val chars = result.chars ?: return null
        return if (chars.size > MAX_FIRST_CHARS) null else chars
    }

    /** True when every top-level alternative starts with `^`. */
    fun anchoredLineStart(): Boolean {
        var depth = 0
        var inClass = false
        var branchStart = true
        var i = 0
        while (i < pattern.length) {
            val c = pattern[i]
            when {
                c == '\\' -> {
                    if (branchStart && depth == 0) return false
                    i++
                }
                inClass -> if (c == ']') inClass = false
                c == '[' -> {
                    if (branchStart && depth == 0) return false
                    inClass = true
                }
                c == '(' -> {
                    if (branchStart && depth == 0) return false
                    depth++
                }
                c == ')' -> depth--
                c == '|' && depth == 0 -> branchStart = true
                branchStart && depth == 0 -> {
                    if (c != '^') return false
                    branchStart = false
                }
            }
            i++
        }
        return true
    }

    /** Literal prefix shared by every match, or null. */
    fun literalPrefix(): String? {
        if (hasTopLevelAlternation()) return null
        var i = if (pattern.startsWith("^")) 1 else 0
        val sb = StringBuilder()
        while (i < pattern.length) {
            val c = pattern[i]
            val literal: Char
            var next: Int
            when {
                c == '\\' && i + 1 < pattern.length && !pattern[i + 1].isLetterOrDigit() -> {
                    literal = pattern[i + 1]
                    next = i + 2
                }
                c in META -> break
                else -> {
                    literal = c
                    next = i + 1
                }
            }
            val quantifier = quantifierLengthAt(pattern, next)
            if (quantifier > 0) {
                // Optional char is not part of the required prefix;
                // a required repetition still starts with the char.
                if (quantifierMin(pattern, next) >= 1) sb.append(literal)
                break
            }
            sb.append(literal)
            i = next
        }
        return if (sb.isEmpty()) null else sb.toString()
    }

    private fun hasTopLevelAlternation(): Boolean {
        var depth = 0
        var inClass = false
        var i = 0
        while (i < pattern.length) {
            val c = pattern[i]
            when {
                c == '\\' -> i++
                inClass -> if (c == ']') inClass = false
                c == '[' -> inClass = true
                c == '(' -> depth++
                c == ')' -> depth--
                c == '|' && depth == 0 -> return true
            }
            i++
        }
        return false
    }

    private class FirstResult(val chars: Set<Char>?, val canMatchEmpty: Boolean)

    private fun alternation(stopAtParen: Boolean): FirstResult {
        var union: MutableSet<Char>? = mutableSetOf()
        var canMatchEmpty = false
        while (true) {
            val branch = branch()
            canMatchEmpty = canMatchEmpty || branch.canMatchEmpty
            val branchChars = branch.chars
            if (branchChars == null) {
                union = null
            } else {
                union?.addAll(branchChars)
            }
            if (pos < pattern.length && pattern[pos] == '|') {
                pos++
                continue
            }
            break
        }
        if (stopAtParen && pos < pattern.length && pattern[pos] == ')') pos++
        return FirstResult(union, canMatchEmpty)
    }

    private fun branch(): FirstResult {
        val chars = mutableSetOf<Char>()
        var unconstrained = false
        var sawRequired = false
        while (pos < pattern.length && pattern[pos] != '|' && pattern[pos] != ')') {
            val atom = atom()
            val quantifier = quantifierLengthAt(pattern, pos)
            val min = if (quantifier > 0) quantifierMin(pattern, pos) else 1
            pos += quantifier
            if (atom == null) {
                // Transparent atom (anchor, boundary, lookaround):
                // it contributes no first character.
                continue
            }
            if (atom.unconstrained) unconstrained = true else chars.addAll(atom.chars)
            if (min >= 1) {
                sawRequired = true
                skipRestOfBranch()
                break
            }
            // Optional atom: the next atom can also start the match.
        }
        return FirstResult(
            chars = if (unconstrained) null else chars,
            canMatchEmpty = !sawRequired,
        )
    }

    private fun skipRestOfBranch() {
        var depth = 0
        var inClass = false
        while (pos < pattern.length) {
            val c = pattern[pos]
            when {
                c == '\\' -> pos++
                inClass -> if (c == ']') inClass = false
                c == '[' -> inClass = true
                c == '(' -> depth++
                c == ')' -> {
                    if (depth == 0) return
                    depth--
                }
                c == '|' && depth == 0 -> return
            }
            pos++
        }
    }

    private class AtomFirst(val chars: Set<Char>, val unconstrained: Boolean)

    /** First set of one atom, or null for a transparent atom. */
    private fun atom(): AtomFirst? {
        val c = pattern[pos]
        return when {
            c == '(' -> groupAtom()
            c == '[' -> classAtom()
            c == '.' -> {
                pos++
                AtomFirst(emptySet(), unconstrained = true)
            }
            c == '^' || c == '$' -> {
                pos++
                null
            }
            c == '\\' -> escapeAtom()
            else -> {
                pos++
                AtomFirst(literalChars(c), unconstrained = false)
            }
        }
    }

    private fun groupAtom(): AtomFirst? {
        // Lookarounds are transparent; other groups recurse.
        val lookaround = pattern.startsWith("(?=", pos) || pattern.startsWith("(?!", pos) ||
            pattern.startsWith("(?<=", pos) || pattern.startsWith("(?<!", pos)
        pos++ // '('
        if (pattern.startsWith("?:", pos) || pattern.startsWith("?=", pos) ||
            pattern.startsWith("?!", pos)
        ) {
            pos += 2
        } else if (pattern.startsWith("?<=", pos) || pattern.startsWith("?<!", pos)) {
            pos += 3
        }
        val inner = alternation(stopAtParen = true)
        if (lookaround) return null
        val chars = inner.chars
        // A group that can match empty lets the following atom start
        // the match too, which this analysis does not model — stay
        // unconstrained rather than risk skipping a real match.
        return if (chars == null || inner.canMatchEmpty) {
            AtomFirst(emptySet(), unconstrained = true)
        } else {
            AtomFirst(chars, unconstrained = false)
        }
    }

    private fun classAtom(): AtomFirst {
        pos++ // '['
        if (pos < pattern.length && pattern[pos] == '^') {
            skipClassBody()
            return AtomFirst(emptySet(), unconstrained = true)
        }
        val chars = mutableSetOf<Char>()
        var first = true
        while (pos < pattern.length && (pattern[pos] != ']' || first)) {
            first = false
            val low = classChar() ?: run {
                skipClassBody()
                return AtomFirst(emptySet(), unconstrained = true)
            }
            if (pos + 1 < pattern.length && pattern[pos] == '-' && pattern[pos + 1] != ']') {
                pos++ // '-'
                val high = classChar() ?: run {
                    skipClassBody()
                    return AtomFirst(emptySet(), unconstrained = true)
                }
                if (high - low > MAX_FIRST_CHARS) {
                    skipClassBody()
                    return AtomFirst(emptySet(), unconstrained = true)
                }
                for (code in low.code..high.code) chars.add(code.toChar())
            } else {
                chars.add(low)
            }
            if (chars.size > MAX_FIRST_CHARS) {
                skipClassBody()
                return AtomFirst(emptySet(), unconstrained = true)
            }
        }
        if (pos < pattern.length && pattern[pos] == ']') pos++
        if (ignoreCase) {
            val extra = chars.flatMap { literalChars(it) }
            chars.addAll(extra)
        }
        return AtomFirst(chars, unconstrained = false)
    }

    private fun skipClassBody() {
        while (pos < pattern.length && pattern[pos] != ']') {
            if (pattern[pos] == '\\') pos++
            pos++
        }
        if (pos < pattern.length) pos++
    }

    /** One literal character inside a class, or null for a class escape. */
    private fun classChar(): Char? {
        if (pos >= pattern.length) return null
        val c = pattern[pos]
        if (c != '\\') {
            pos++
            return c
        }
        if (pos + 1 >= pattern.length) return null
        return when (val e = pattern[pos + 1]) {
            'n' -> { pos += 2; '\n' }
            'r' -> { pos += 2; '\r' }
            't' -> { pos += 2; '\t' }
            'f' -> { pos += 2; '\u000C' }
            'v' -> { pos += 2; '\u000B' }
            'x' -> hexChar(2)
            'u' -> hexChar(4)
            else -> if (e.isLetterOrDigit()) {
                null
            } else {
                pos += 2
                e
            }
        }
    }

    private fun hexChar(digits: Int): Char? {
        val start = pos + 2
        if (start + digits > pattern.length) return null
        val value = pattern.substring(start, start + digits).toIntOrNull(16) ?: return null
        pos = start + digits
        return value.toChar()
    }

    private fun escapeAtom(): AtomFirst? {
        if (pos + 1 >= pattern.length) {
            pos++
            return AtomFirst(emptySet(), unconstrained = true)
        }
        return when (val e = pattern[pos + 1]) {
            'd' -> { pos += 2; AtomFirst(DIGITS, false) }
            'w' -> { pos += 2; AtomFirst(WORD_CHARS, false) }
            's' -> { pos += 2; AtomFirst(SPACE_CHARS, false) }
            'D', 'W', 'S' -> { pos += 2; AtomFirst(emptySet(), true) }
            'b', 'B' -> { pos += 2; null }
            'n' -> { pos += 2; AtomFirst(literalChars('\n'), false) }
            'r' -> { pos += 2; AtomFirst(literalChars('\r'), false) }
            't' -> { pos += 2; AtomFirst(literalChars('\t'), false) }
            'f' -> { pos += 2; AtomFirst(literalChars('\u000C'), false) }
            'v' -> { pos += 2; AtomFirst(literalChars('\u000B'), false) }
            'x' -> {
                val ch = hexChar(2)
                if (ch == null) AtomFirst(emptySet(), true)
                else AtomFirst(literalChars(ch), false)
            }
            'u' -> {
                val ch = hexChar(4)
                if (ch == null) AtomFirst(emptySet(), true)
                else AtomFirst(literalChars(ch), false)
            }
            else -> if (e.isLetterOrDigit()) {
                pos += 2
                AtomFirst(emptySet(), true)
            } else {
                pos += 2
                AtomFirst(literalChars(e), false)
            }
        }
    }

    private fun literalChars(c: Char): Set<Char> =
        if (ignoreCase && c.isLetter()) setOf(c.lowercaseChar(), c.uppercaseChar())
        else setOf(c)

    private companion object {
        const val MAX_FIRST_CHARS: Int = 256
        const val META: String = "\\.^$|?*+()[]{}"
        val DIGITS: Set<Char> = ('0'..'9').toSet()
        val WORD_CHARS: Set<Char> =
            (('a'..'z') + ('A'..'Z') + ('0'..'9') + '_').toSet()
        val SPACE_CHARS: Set<Char> = setOf(' ', '\t', '\n', '\u000B', '\u000C', '\r')
    }
}

/** Minimum repetitions of the quantifier at [index] (must be a quantifier). */
internal fun quantifierMin(pattern: String, index: Int): Int = when (pattern[index]) {
    '*', '?' -> 0
    '+' -> 1
    '{' -> pattern.substring(index + 1, pattern.indexOf('}', index))
        .substringBefore(',').toIntOrNull() ?: 0
    else -> 1
}

package io.github.rotalexdev.sweeteditor.textmate

/**
 * Translates one Oniguruma pattern (the regex dialect TextMate
 * grammars are written in) to a Kotlin [Regex] pattern that behaves
 * the same on JVM, JS/Wasm and iOS. Supported and unsupported
 * constructs are listed in docs/TEXTMATE.md; unsupported ones throw
 * [TextMateException] naming the pattern, at grammar parse time.
 */
internal class OnigurumaTranslator(
    private val source: String,
    private val context: String,
) {
    private val out = StringBuilder(source.length + 16)
    private var pos: Int = 0
    private var groupCount: Int = 0
    private val groupSpans = ArrayList<GroupSpan?>().apply { add(null) }
    private val namedGroups = LinkedHashMap<String, Int>()
    private val directlyRepeated = HashSet<Int>()
    private var anchoredAtSearchStart: Boolean = false
    private var groupDepth: Int = 0

    private class Flags(val ignoreCase: Boolean, val extended: Boolean)

    fun translate(): TranslatedPattern {
        var options = emptySet<RegexOption>()
        var flags = Flags(ignoreCase = false, extended = false)
        val leading = leadingDirective()
        if (leading != null) {
            // A lone leading (?i)/(?m)/(?s) becomes a RegexOption:
            // platform case folding, no per-literal expansion.
            pos = leading.second
            if ('i' in leading.first) options = setOf(RegexOption.IGNORE_CASE)
        }
        sequence(flags)
        if (pos != source.length) {
            fail("unbalanced ')' at offset $pos")
        }
        // Groups inside a repeated group capture repeatedly too.
        val repeated = HashSet(directlyRepeated)
        for (index in 1..groupCount) {
            val span = groupSpans.getOrNull(index) ?: continue
            for (outer in directlyRepeated) {
                val outerSpan = groupSpans.getOrNull(outer) ?: continue
                if (span.open > outerSpan.open && span.close < outerSpan.close) {
                    repeated += index
                    break
                }
            }
        }
        return TranslatedPattern(
            pattern = out.toString(),
            options = options,
            anchoredAtSearchStart = anchoredAtSearchStart,
            groupSpans = groupSpans,
            namedGroups = namedGroups,
            repeatedGroups = repeated,
        )
    }

    private fun fail(reason: String): Nothing =
        throw TextMateException("unsupported regex in $context: /$source/ ($reason)")

    /**
     * A leading `(?flags)` with only i/m/s flags and no other flag
     * directive in the pattern, as (flags, endOffset). Anything more
     * complex goes through literal expansion instead, because JS
     * `RegExp` has no inline flags at all.
     */
    private fun leadingDirective(): Pair<String, Int>? {
        if (!source.startsWith("(?")) return null
        var i = 2
        while (i < source.length && source[i] in "imsxu-") i++
        if (i >= source.length || source[i] != ')') return null
        val flags = source.substring(2, i)
        if (flags.any { it !in "ims" }) return null
        // Another directive later would need expansion semantics.
        var j = i + 1
        var inClass = false
        while (j < source.length) {
            val c = source[j]
            when {
                c == '\\' -> j++
                inClass -> if (c == ']') inClass = false
                c == '[' -> inClass = true
                c == '(' && j + 2 < source.length && source[j + 1] == '?' &&
                    (source[j + 2].isLetter() || source[j + 2] == '-') -> return null
            }
            j++
        }
        return flags to i + 1
    }

    /**
     * Translates a sequence of atoms until `)` or end of pattern.
     * Flag directives update the flags for the rest of this sequence
     * only, matching Oniguruma scoping.
     */
    private fun sequence(initial: Flags) {
        var flags = initial
        while (pos < source.length && source[pos] != ')') {
            val c = source[pos]
            if (flags.extended && (c == ' ' || c == '\t' || c == '\n' || c == '\r' ||
                    c == '\u000B' || c == '\u000C')
            ) {
                pos++
                continue
            }
            if (flags.extended && c == '#') {
                while (pos < source.length && source[pos] != '\n') pos++
                continue
            }
            when {
                c == '(' -> flags = group(flags)
                c == '[' -> charClass(flags)
                c == '\\' -> escape(flags)
                c == '*' || c == '+' || c == '?' -> {
                    out.append(c)
                    pos++
                    quantifierSuffix()
                }
                c == '{' -> braceQuantifierOrLiteral(flags)
                c == '.' || c == '^' || c == '$' || c == '|' -> {
                    out.append(c)
                    pos++
                }
                else -> {
                    literal(c, flags)
                    pos++
                }
            }
        }
    }

    /** Lazy `?` is kept; possessive `+` after a quantifier is rejected. */
    private fun quantifierSuffix() {
        if (pos >= source.length) return
        when (source[pos]) {
            '?' -> {
                out.append('?')
                pos++
            }
            '+' -> fail("possessive quantifiers are not supported")
        }
    }

    private fun braceQuantifierOrLiteral(flags: Flags) {
        val close = source.indexOf('}', pos)
        if (close > pos) {
            val body = source.substring(pos + 1, close)
            val parts = body.split(',')
            val valid = parts.size in 1..2 &&
                parts[0].isNotEmpty() && parts[0].all { it.isDigit() } &&
                (parts.size == 1 || parts[1].all { it.isDigit() })
            if (valid) {
                out.append(source.substring(pos, close + 1))
                pos = close + 1
                quantifierSuffix()
                return
            }
        }
        literal('{', flags)
        pos++
    }

    private fun literal(c: Char, flags: Flags) {
        if (flags.ignoreCase && c.isLetter()) {
            val lower = c.lowercaseChar()
            val upper = c.uppercaseChar()
            if (lower != upper) {
                out.append('[').append(lower).append(upper).append(']')
                return
            }
        }
        if (c in META) out.append('\\')
        out.append(c)
    }

    /** Returns the flags in effect after the group (directives change them). */
    private fun group(flags: Flags): Flags {
        // source[pos] == '('
        val rest = source.substring(pos)
        when {
            rest.startsWith("(?:") -> plainGroup(flags, "(?:", 3)
            rest.startsWith("(?=") -> plainGroup(flags, "(?=", 3)
            rest.startsWith("(?!") -> plainGroup(flags, "(?!", 3)
            rest.startsWith("(?<=") -> plainGroup(flags, "(?<=", 4)
            rest.startsWith("(?<!") -> plainGroup(flags, "(?<!", 4)
            rest.startsWith("(?>") -> fail("atomic groups (?>...) are not supported")
            rest.startsWith("(?(") -> fail("conditional patterns (?(...)...) are not supported")
            rest.startsWith("(?&") || rest.startsWith("(?P>") || rest.startsWith("(?R") ||
                rest.startsWith("(?~") || rest.startsWith("(?|") ->
                fail("subroutine calls and branch reset are not supported")
            rest.startsWith("(?#") -> {
                val close = source.indexOf(')', pos)
                if (close < 0) fail("unterminated (?#...) comment")
                pos = close + 1
            }
            rest.startsWith("(?P=") -> {
                val close = source.indexOf(')', pos)
                if (close < 0) fail("unterminated (?P=name) backreference")
                val name = source.substring(pos + 4, close)
                val index = namedGroups[name]
                    ?: fail("backreference to unknown group '$name'")
                out.append('\\').append(index)
                pos = close + 1
            }
            rest.startsWith("(?P<") -> namedGroup(flags, pos + 4, '>')
            rest.startsWith("(?<") -> namedGroup(flags, pos + 3, '>')
            rest.startsWith("(?'") -> namedGroup(flags, pos + 3, '\'')
            rest.startsWith("(?") -> return flagGroup(flags)
            else -> capturingGroup(flags, name = null, consumeParen = true)
        }
        return flags
    }

    private fun plainGroup(flags: Flags, prefix: String, length: Int) {
        out.append(prefix)
        pos += length
        groupDepth++
        sequence(flags)
        groupDepth--
        closeGroup()
    }

    private fun capturingGroup(flags: Flags, name: String?, consumeParen: Boolean) {
        if (consumeParen) pos++ // '('
        groupCount++
        val index = groupCount
        if (name != null) namedGroups[name] = index
        while (groupSpans.size <= index) groupSpans.add(null)
        val open = out.length
        out.append('(')
        groupDepth++
        sequence(flags)
        groupDepth--
        closeGroup()
        groupSpans[index] = GroupSpan(open, out.length)
        // A following repetition quantifier means the capture holds
        // the last iteration, which the auxiliary-range trick cannot
        // locate; record it for the value-search fallback.
        if (pos < source.length) {
            val c = source[pos]
            val repeated = when (c) {
                '*', '+' -> true
                '{' -> {
                    val close = source.indexOf('}', pos)
                    if (close < 0) {
                        false
                    } else {
                        val body = source.substring(pos + 1, close)
                        val max = body.substringAfter(',', "")
                        body.contains(',') && (max.isEmpty() || (max.toIntOrNull() ?: 0) > 1)
                    }
                }
                else -> false
            }
            if (repeated) directlyRepeated += index
        }
    }

    private fun namedGroup(flags: Flags, nameStart: Int, terminator: Char) {
        val end = source.indexOf(terminator, nameStart)
        if (end < 0) fail("unterminated named group")
        val name = source.substring(nameStart, end)
        if (name.isEmpty() || !name.all { it.isLetterOrDigit() || it == '_' }) {
            fail("invalid group name '$name'")
        }
        pos = end + 1
        // Named groups become plain capturing groups: numbering (and
        // therefore grammar captures) is preserved on every target.
        capturingGroup(flags, name, consumeParen = false)
    }

    private fun flagGroup(flags: Flags): Flags {
        var i = pos + 2
        while (i < source.length && (source[i].isLetter() || source[i] == '-')) i++
        if (i >= source.length || (source[i] != ')' && source[i] != ':')) {
            fail("unsupported group construct at offset $pos")
        }
        val spec = source.substring(pos + 2, i)
        val updated = applyFlags(flags, spec)
        return if (source[i] == ')') {
            // Directive: no output; flags apply to the rest of the
            // enclosing sequence (literal expansion handles (?i)).
            pos = i + 1
            updated
        } else {
            out.append("(?:")
            pos = i + 1
            groupDepth++
            sequence(updated)
            groupDepth--
            closeGroup()
            flags
        }
    }

    private fun applyFlags(flags: Flags, spec: String): Flags {
        var ignoreCase = flags.ignoreCase
        var extended = flags.extended
        var negate = false
        for (c in spec) {
            when (c) {
                '-' -> negate = true
                'i' -> ignoreCase = !negate
                'x' -> extended = !negate
                // Oniguruma (?m) is dot-all and (?s) is accepted by
                // some grammars for the same; matching is per line
                // without the newline, so both are no-ops here.
                'm', 's' -> Unit
                // (?u) asks for Unicode properties; \w/\d/\s are
                // ASCII on JVM/JS and Unicode on iOS regardless, a
                // documented platform difference.
                'u' -> Unit
                'a', 'd', 'l', 'w' ->
                    fail("encoding option (?$c) is not supported")
                else -> fail("unknown regex flag '$c'")
            }
        }
        return Flags(ignoreCase, extended)
    }

    private fun closeGroup() {
        if (pos >= source.length || source[pos] != ')') {
            fail("unbalanced '(' in pattern")
        }
        out.append(')')
        pos++
    }

    private fun escape(flags: Flags) {
        // source[pos] == '\\'
        if (pos + 1 >= source.length) fail("trailing '\\' in pattern")
        val e = source[pos + 1]
        when (e) {
            'd', 'D', 's', 'S', 'w', 'W', 'f', 'v', 't', 'n', 'r' -> {
                out.append('\\').append(e)
                pos += 2
            }
            'b', 'B' -> {
                if (pos + 2 < source.length && source[pos + 2] == '{') {
                    fail("\\$e{...} boundaries are not supported")
                }
                out.append('\\').append(e)
                pos += 2
            }
            'A' -> {
                // Matching is per line: start of line is start of input.
                out.append('^')
                pos += 2
            }
            'z', 'Z' -> {
                out.append('$')
                pos += 2
            }
            'G' -> {
                if (out.isNotEmpty() || groupDepth > 0) {
                    fail("\\G is only supported at the start of a pattern")
                }
                anchoredAtSearchStart = true
                pos += 2
            }
            'h' -> {
                out.append("[0-9A-Fa-f]")
                pos += 2
            }
            'H' -> {
                out.append("[^0-9A-Fa-f]")
                pos += 2
            }
            'e' -> {
                out.append("\\x1B")
                pos += 2
            }
            'a' -> {
                out.append("\\x07")
                pos += 2
            }
            in '1'..'9' -> {
                // Backreference. Two digits only when that group
                // already exists, mirroring Oniguruma's reading.
                var digits = 1
                if (pos + 2 < source.length && source[pos + 2].isDigit()) {
                    val two = (e - '0') * 10 + (source[pos + 2] - '0')
                    if (two <= groupCount) digits = 2
                }
                out.append('\\')
                out.append(source.substring(pos + 1, pos + 1 + digits))
                pos += 1 + digits
            }
            '0' -> {
                // Octal escape (possibly just NUL).
                var i = pos + 1
                var value = 0
                var count = 0
                while (i < source.length && count < 3 && source[i] in '0'..'7') {
                    value = value * 8 + (source[i] - '0')
                    i++
                    count++
                }
                appendCodePoint(value, flags)
                pos = i
            }
            'x' -> {
                val (value, length) = hexEscape(pos + 2, bracedAllowed = true, maxDigits = 2)
                appendCodePoint(value, flags)
                pos += 2 + length
            }
            'u' -> {
                val (value, length) = hexEscape(pos + 2, bracedAllowed = true, maxDigits = 4)
                appendCodePoint(value, flags)
                pos += 2 + length
            }
            'o' -> {
                if (pos + 2 >= source.length || source[pos + 2] != '{') {
                    fail("\\o must be written \\o{...}")
                }
                val close = source.indexOf('}', pos)
                if (close < 0) fail("unterminated \\o{...}")
                val value = source.substring(pos + 3, close).toIntOrNull(8)
                    ?: fail("invalid octal escape")
                appendCodePoint(value, flags)
                pos = close + 1
            }
            'c' -> {
                if (pos + 2 >= source.length) fail("truncated \\c escape")
                appendCodePoint(source[pos + 2].code xor 0x40, flags)
                pos += 3
            }
            'C' -> {
                if (pos + 3 >= source.length || source[pos + 2] != '-') {
                    fail("\\C must be written \\C-x")
                }
                appendCodePoint(source[pos + 3].code xor 0x40, flags)
                pos += 4
            }
            'Q' -> {
                pos += 2
                while (pos < source.length &&
                    !(source[pos] == '\\' && pos + 1 < source.length && source[pos + 1] == 'E')
                ) {
                    literal(source[pos], flags)
                    pos++
                }
                if (pos < source.length) pos += 2 // \E
            }
            'k' -> {
                val (name, length) = namedReference(pos + 2)
                val index = namedGroups[name]
                    ?: fail("backreference to unknown group '$name'")
                out.append('\\').append(index)
                pos += 2 + length
            }
            'p', 'P' -> fail(
                "\\$e{...} Unicode properties are not supported " +
                    "(JS RegExp needs the u flag Kotlin does not set)",
            )
            'K' -> fail("\\K is not supported")
            'X' -> fail("\\X grapheme clusters are not supported")
            'R' -> fail("\\R line breaks are not supported (matching is per line)")
            'y' -> fail("\\y grapheme boundaries are not supported")
            'g' -> fail("subroutine calls \\g<...> are not supported")
            'M' -> fail("meta escapes \\M-x are not supported")
            'N' -> fail("\\N{...} Unicode names are not supported")
            'l', 'L', 'U', 'E' -> fail("case-conversion escape \\$e is not a pattern construct")
            else -> {
                if (e.isLetterOrDigit()) fail("unknown escape \\$e")
                // Escaped punctuation is that literal character.
                literal(e, flags)
                pos += 2
            }
        }
    }

    /** Parses `<name>` or `'name'` after \k; returns name and consumed length. */
    private fun namedReference(start: Int): Pair<String, Int> {
        if (start >= source.length) fail("truncated \\k escape")
        val terminator = when (source[start]) {
            '<' -> '>'
            '\'' -> '\''
            else -> fail("\\k must be written \\k<name> or \\k'name'")
        }
        val end = source.indexOf(terminator, start + 1)
        if (end < 0) fail("unterminated \\k reference")
        return source.substring(start + 1, end) to (end - start + 1)
    }

    /** Hex value and consumed length for \xHH, \x{...}, \uHHHH, \u{...}. */
    private fun hexEscape(start: Int, bracedAllowed: Boolean, maxDigits: Int): Pair<Int, Int> {
        if (bracedAllowed && start < source.length && source[start] == '{') {
            val close = source.indexOf('}', start)
            if (close < 0) fail("unterminated hex escape")
            val body = source.substring(start + 1, close)
            // Oniguruma allows several space-separated code points in
            // \u{...}; only the common single one is supported.
            val value = body.trim().toIntOrNull(16)
                ?: fail("invalid hex escape '{$body}'")
            return value to (close - start + 1)
        }
        var i = start
        var value = 0
        var count = 0
        while (i < source.length && count < maxDigits && source[i].digitToIntOrNull(16) != null) {
            value = value * 16 + source[i].digitToInt(16)
            i++
            count++
        }
        if (count == 0) fail("invalid hex escape")
        return value to count
    }

    private fun appendCodePoint(value: Int, flags: Flags) {
        when {
            value < 0 || value > 0x10FFFF -> fail("code point out of range: $value")
            value <= 0xFFFF -> literal(value.toChar(), flags)
            else -> {
                val v = value - 0x10000
                out.append("\\u").append((0xD800 + (v shr 10)).toString(16).padStart(4, '0'))
                out.append("\\u").append((0xDC00 + (v and 0x3FF)).toString(16).padStart(4, '0'))
            }
        }
    }

    private class ClassItem(
        val single: Char? = null,
        val rangeFrom: Char? = null,
        val rangeTo: Char? = null,
        val raw: String? = null,
    )

    private fun charClass(flags: Flags) {
        // source[pos] == '['
        pos++
        var negated = false
        if (pos < source.length && source[pos] == '^') {
            negated = true
            pos++
        }
        val items = ArrayList<ClassItem>()
        var first = true
        while (true) {
            if (pos >= source.length) fail("unterminated character class")
            if (source[pos] == ']' && !first) {
                pos++
                break
            }
            first = false
            if (source[pos] == '&' && pos + 1 < source.length && source[pos + 1] == '&') {
                fail("character class intersection && is not supported")
            }
            val low = classAtom()
            if (low.single != null && pos < source.length && source[pos] == '-' &&
                pos + 1 < source.length && source[pos + 1] != ']'
            ) {
                pos++ // '-'
                val high = classAtom()
                val highChar = high.single
                    ?: fail("invalid character class range endpoint")
                items += ClassItem(rangeFrom = low.single, rangeTo = highChar)
            } else {
                items += low
            }
        }
        out.append('[')
        if (negated) out.append('^')
        for (item in items) appendClassItem(item, flags)
        if (flags.ignoreCase) {
            for (item in items) {
                val single = item.single
                if (single != null && single.isLetter()) {
                    val other = if (single.isLowerCase()) {
                        single.uppercaseChar()
                    } else {
                        single.lowercaseChar()
                    }
                    if (other != single) appendClassChar(other)
                }
                val from = item.rangeFrom
                val to = item.rangeTo
                if (from != null && to != null && from.isLetter() && to.isLetter() &&
                    from.isLowerCase() == to.isLowerCase()
                ) {
                    val shift = if (from.isLowerCase()) {
                        'A' - 'a'
                    } else {
                        'a' - 'A'
                    }
                    appendClassChar((from.code + shift).toChar())
                    out.append('-')
                    appendClassChar((to.code + shift).toChar())
                }
            }
        }
        out.append(']')
    }

    private fun appendClassItem(item: ClassItem, flags: Flags) {
        when {
            item.raw != null -> out.append(item.raw)
            item.single != null -> appendClassChar(item.single)
            item.rangeFrom != null && item.rangeTo != null -> {
                appendClassChar(item.rangeFrom)
                out.append('-')
                appendClassChar(item.rangeTo)
            }
        }
    }

    private fun appendClassChar(c: Char) {
        if (c in "\\]^-[" ) out.append('\\')
        when (c) {
            '\n' -> out.append("\\n")
            '\r' -> out.append("\\r")
            '\t' -> out.append("\\t")
            '\u000C' -> out.append("\\f")
            '\u000B' -> out.append("\\v")
            else -> {
                if (c < ' ' || c == '\u007F') {
                    out.append("\\x").append(c.code.toString(16).padStart(2, '0'))
                } else {
                    out.append(c)
                }
            }
        }
    }

    /** One class member: a literal char, a raw escape, or a POSIX expansion. */
    private fun classAtom(): ClassItem {
        val c = source[pos]
        if (c == '[' && pos + 1 < source.length && source[pos + 1] == ':') {
            val close = source.indexOf(":]", pos + 2)
            if (close < 0) fail("unterminated POSIX class [:...:]")
            val name = source.substring(pos + 2, close)
            if (name.startsWith("^")) {
                fail("negated POSIX class [:^$name:] is not supported")
            }
            val expansion = POSIX_CLASSES[name]
                ?: fail("unknown POSIX class [:$name:]")
            pos = close + 2
            return ClassItem(raw = expansion)
        }
        if (c != '\\') {
            pos++
            return ClassItem(single = c)
        }
        if (pos + 1 >= source.length) fail("trailing '\\' in character class")
        val e = source[pos + 1]
        return when (e) {
            'd', 'D', 's', 'S', 'w', 'W' -> {
                pos += 2
                ClassItem(raw = "\\$e")
            }
            'h' -> {
                pos += 2
                ClassItem(raw = "0-9A-Fa-f")
            }
            'H' -> fail("\\H inside a character class is not supported")
            'p', 'P' -> fail("\\$e{...} Unicode properties are not supported")
            'b' -> {
                // Inside a class, \b is backspace in Oniguruma too.
                pos += 2
                ClassItem(single = '\b')
            }
            'n' -> { pos += 2; ClassItem(single = '\n') }
            'r' -> { pos += 2; ClassItem(single = '\r') }
            't' -> { pos += 2; ClassItem(single = '\t') }
            'f' -> { pos += 2; ClassItem(single = '\u000C') }
            'v' -> { pos += 2; ClassItem(single = '\u000B') }
            'e' -> { pos += 2; ClassItem(single = '\u001B') }
            'a' -> { pos += 2; ClassItem(single = '\u0007') }
            'x' -> {
                val (value, length) = hexEscape(pos + 2, bracedAllowed = true, maxDigits = 2)
                pos += 2 + length
                if (value > 0xFFFF) fail("code point too large for a character class")
                ClassItem(single = value.toChar())
            }
            'u' -> {
                val (value, length) = hexEscape(pos + 2, bracedAllowed = true, maxDigits = 4)
                pos += 2 + length
                if (value > 0xFFFF) fail("code point too large for a character class")
                ClassItem(single = value.toChar())
            }
            in '0'..'7' -> {
                var i = pos + 1
                var value = 0
                var count = 0
                while (i < source.length && count < 3 && source[i] in '0'..'7') {
                    value = value * 8 + (source[i] - '0')
                    i++
                    count++
                }
                pos = i
                ClassItem(single = value.toChar())
            }
            else -> {
                if (e.isLetterOrDigit()) fail("unknown escape \\$e in character class")
                pos += 2
                ClassItem(single = e)
            }
        }
    }

    private companion object {
        const val META: String = "\\.^$|?*+()[]{}"

        /** POSIX classes as class-body expansions (ASCII definitions). */
        val POSIX_CLASSES: Map<String, String> = mapOf(
            "alpha" to "A-Za-z",
            "digit" to "0-9",
            "alnum" to "A-Za-z0-9",
            "upper" to "A-Z",
            "lower" to "a-z",
            "xdigit" to "0-9A-Fa-f",
            "space" to "\\s",
            "blank" to " \\t",
            "word" to "A-Za-z0-9_",
            "punct" to "!-/:-@\\[-`{-~",
            "cntrl" to "\\x00-\\x1F\\x7F",
            "print" to "\\x20-\\x7E",
            "graph" to "\\x21-\\x7E",
            "ascii" to "\\x00-\\x7F",
        )
    }
}

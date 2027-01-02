package dev.rotalexdev.sweeteditor.grammars

import java.util.regex.Pattern
import java.util.regex.PatternSyntaxException

/** Validated TextMate grammar metadata, ready for registry generation. */
internal data class GrammarInfo(
    val scopeName: String,
    val name: String?,
    val fileTypes: List<String>,
    val firstLineMatch: String?,
    val resourceName: String,
)

/** Validated lexer definition from a host manifest. */
internal data class LexerInfo(
    val id: String,
    val extensions: List<String>,
    val keywords: List<String>,
)

/**
 * Build-time validation mirroring the runtime contract of
 * `:sweeteditor-textmate`: the same structural rules and the same
 * rejected Oniguruma constructs, checked when the grammar is built
 * instead of when the user types. A grammar that passes here parses
 * with `TextMateGrammar.parse`; a grammar that fails here names the
 * file and the rule path.
 */
internal object GrammarValidation {

    fun validateTextMate(json: String, source: String, resourceName: String): GrammarInfo {
        val root = GrammarJson.parse(json, source) as? JsonValue.Obj
            ?: fail(source, "grammar root must be a JSON object")
        val scopeName = root.stringOrNull("scopeName", source, "grammar")
            ?: fail(source, "grammar.scopeName is required for registry generation")
        if (!SCOPE_NAME.matches(scopeName)) {
            fail(source, "grammar.scopeName '$scopeName' is not a dotted scope name")
        }
        val fileTypes = root.stringList("fileTypes", source, "grammar")
        fileTypes.forEach { type ->
            if (type.isBlank() || type.startsWith(".")) {
                fail(source, "grammar.fileTypes entry '$type' must be an extension without a dot")
            }
        }
        val firstLineMatch = root.stringOrNull("firstLineMatch", source, "grammar")
        if (firstLineMatch != null) checkRegex(firstLineMatch, source, "grammar.firstLineMatch")
        root.stringOrNull("foldingStartMarker", source, "grammar")
            ?.let { checkRegex(it, source, "grammar.foldingStartMarker") }
        root.stringOrNull("foldingStopMarker", source, "grammar")
            ?.let { checkRegex(it, source, "grammar.foldingStopMarker") }
        val patterns = root.entries["patterns"]
            ?: fail(source, "grammar.patterns is required")
        validatePatterns(patterns, source, "grammar.patterns")
        (root.entries["repository"] as? JsonValue.Obj)?.entries?.forEach { (name, rule) ->
            validateRule(rule, source, "grammar.repository.$name")
        } ?: root.entries["repository"]?.let {
            fail(source, "grammar.repository must be an object")
        }
        return GrammarInfo(
            scopeName = scopeName,
            name = root.stringOrNull("name", source, "grammar"),
            fileTypes = fileTypes,
            firstLineMatch = firstLineMatch,
            resourceName = resourceName,
        )
    }

    fun validateLexerManifest(json: String, source: String): List<LexerInfo> {
        val root = GrammarJson.parse(json, source) as? JsonValue.Obj
            ?: fail(source, "lexer manifest root must be a JSON object")
        val lexers = root.entries["lexers"] as? JsonValue.Arr
            ?: fail(source, "lexers must be an array")
        val infos = lexers.items.mapIndexed { index, item ->
            val path = "lexers[$index]"
            val obj = item as? JsonValue.Obj ?: fail(source, "$path must be an object")
            val id = obj.stringOrNull("id", source, path)
                ?: fail(source, "$path.id is required")
            if (!LEXER_ID.matches(id)) {
                fail(source, "$path.id '$id' must be lowercase letters, digits and '-'")
            }
            val extensions = obj.stringList("extensions", source, path)
            if (extensions.isEmpty()) fail(source, "$path.extensions must not be empty")
            extensions.forEach { ext ->
                if (!EXTENSION.matches(ext)) {
                    fail(source, "$path.extensions entry '$ext' must be lowercase, no dot")
                }
            }
            val keywords = obj.stringList("keywords", source, path)
            if (keywords.any { it.isBlank() }) fail(source, "$path.keywords has a blank entry")
            if (keywords.size != keywords.toSet().size) {
                fail(source, "$path.keywords has duplicates")
            }
            LexerInfo(id, extensions, keywords)
        }
        val duplicateIds = infos.groupBy { it.id }.filterValues { it.size > 1 }.keys
        if (duplicateIds.isNotEmpty()) fail(source, "duplicate lexer ids: $duplicateIds")
        val extensionOwners = mutableMapOf<String, String>()
        infos.forEach { info ->
            info.extensions.forEach { ext ->
                val previous = extensionOwners.put(ext, info.id)
                if (previous != null) {
                    fail(source, "extension '$ext' claimed by both '$previous' and '${info.id}'")
                }
            }
        }
        return infos
    }

    private fun validatePatterns(value: JsonValue, source: String, path: String) {
        val patterns = value as? JsonValue.Arr
            ?: fail(source, "$path must be an array of rules")
        patterns.items.forEachIndexed { index, rule ->
            validateRule(rule, source, "$path[$index]")
        }
    }

    private fun validateRule(
        value: JsonValue,
        source: String,
        path: String,
        isCapture: Boolean = false,
    ) {
        val rule = value as? JsonValue.Obj ?: fail(source, "$path must be an object")
        val match = rule.stringOrNull("match", source, path)
        val begin = rule.stringOrNull("begin", source, path)
        val end = rule.stringOrNull("end", source, path)
        val whilePattern = rule.stringOrNull("while", source, path)
        val include = rule.stringOrNull("include", source, path)
        when {
            match != null -> checkRegex(match, source, "$path.match")
            begin != null -> {
                checkRegex(begin, source, "$path.begin")
                when {
                    end != null -> checkRegex(end, source, "$path.end")
                    whilePattern != null -> checkRegex(whilePattern, source, "$path.while")
                    else -> fail(source, "$path has begin without end or while")
                }
            }
            include != null -> Unit // resolved against the registry at runtime
            rule.entries.containsKey("patterns") -> Unit // grouping rule
            // A capture that only names its group is a complete rule.
            isCapture && rule.entries.containsKey("name") -> Unit
            else -> fail(source, "$path needs one of match, begin, include or patterns")
        }
        listOf("captures", "beginCaptures", "endCaptures", "whileCaptures").forEach { key ->
            (rule.entries[key] as? JsonValue.Obj)?.entries?.forEach { (group, capture) ->
                if (group.toIntOrNull() == null) {
                    fail(source, "$path.$key key '$group' is not a capture group number")
                }
                validateRule(capture, source, "$path.$key.$group", isCapture = true)
            } ?: rule.entries[key]?.let { fail(source, "$path.$key must be an object") }
        }
        rule.entries["patterns"]?.let { validatePatterns(it, source, "$path.patterns") }
        (rule.entries["repository"] as? JsonValue.Obj)?.entries?.forEach { (name, nested) ->
            validateRule(nested, source, "$path.repository.$name")
        }
    }

    /**
     * Rejects the Oniguruma constructs the runtime translator rejects
     * (atomic groups, possessive quantifiers, conditionals,
     * subroutines, `\K`/`\X`/`\R`, Unicode properties), then compiles
     * the translated pattern so a malformed regex fails the build.
     */
    internal fun checkRegex(pattern: String, source: String, path: String) {
        var i = 0
        var inClass = false
        while (i < pattern.length) {
            val c = pattern[i]
            when {
                c == '\\' && i + 1 < pattern.length -> {
                    val escaped = pattern[i + 1]
                    if (!inClass && escaped in "KXR") {
                        fail(source, "$path uses unsupported Oniguruma escape '\\$escaped'")
                    }
                    if (escaped == 'p' || escaped == 'P') {
                        fail(source, "$path uses unsupported Unicode property '\\$escaped{...}'")
                    }
                    if (escaped == 'g') {
                        fail(source, "$path uses unsupported subroutine call '\\g'")
                    }
                    i += 2
                }
                c == '[' -> {
                    inClass = true
                    i++
                }
                c == ']' -> {
                    inClass = false
                    i++
                }
                !inClass && pattern.startsWith("(?>", i) ->
                    fail(source, "$path uses unsupported atomic group '(?>'")
                !inClass && pattern.startsWith("(?(", i) ->
                    fail(source, "$path uses unsupported conditional '(?('")
                !inClass && (pattern.startsWith("(?&", i) || pattern.startsWith("(?R", i)) ->
                    fail(source, "$path uses unsupported subroutine call")
                !inClass && c in "*+?" && i + 1 < pattern.length && pattern[i + 1] == '+' &&
                    (i == 0 || pattern[i - 1] != '(') ->
                    fail(source, "$path uses unsupported possessive quantifier '$c+'")
                else -> i++
            }
        }
        val translated = translateForJava(pattern)
        try {
            Pattern.compile(translated)
        } catch (e: PatternSyntaxException) {
            fail(source, "$path is not a compilable regex: ${e.description}")
        }
    }

    /** The small Oniguruma-to-Java surface the build check needs. */
    private fun translateForJava(pattern: String): String {
        var out = pattern
            .replace("\\h", "[0-9A-Fa-f]")
            .replace("\\H", "[^0-9A-Fa-f]")
            .replace("\\G", "")
        POSIX_CLASSES.forEach { (posix, java) -> out = out.replace(posix, java) }
        // Backreferences in end/while patterns are substituted with
        // the captured literal at runtime; compile-check them as a
        // permissive group instead.
        out = BACKREF.replace(out, "(?:.*?)")
        return out
    }

    private fun JsonValue.Obj.stringOrNull(key: String, source: String, path: String): String? {
        val value = entries[key] ?: return null
        return (value as? JsonValue.Str)?.value
            ?: fail(source, "$path.$key must be a string")
    }

    private fun JsonValue.Obj.stringList(key: String, source: String, path: String): List<String> {
        val value = entries[key] ?: return emptyList()
        val array = value as? JsonValue.Arr
            ?: fail(source, "$path.$key must be an array of strings")
        return array.items.map { item ->
            (item as? JsonValue.Str)?.value
                ?: fail(source, "$path.$key must be an array of strings")
        }
    }

    private fun fail(source: String, reason: String): Nothing =
        throw GrammarJsonException("$source: $reason")

    private val SCOPE_NAME = Regex("[A-Za-z][A-Za-z0-9_-]*(\\.[A-Za-z0-9_-]+)+")
    private val LEXER_ID = Regex("[a-z][a-z0-9-]*")
    private val EXTENSION = Regex("[a-z0-9]+")
    private val BACKREF = Regex("\\\\[1-9]")
    private val POSIX_CLASSES = mapOf(
        "[:alpha:]" to "a-zA-Z",
        "[:digit:]" to "0-9",
        "[:alnum:]" to "a-zA-Z0-9",
        "[:space:]" to "\\s",
        "[:upper:]" to "A-Z",
        "[:lower:]" to "a-z",
        "[:xdigit:]" to "0-9A-Fa-f",
        "[:punct:]" to "!-/:-@\\[-`{-~",
        "[:word:]" to "a-zA-Z0-9_",
        "[:blank:]" to " \\t",
        "[:cntrl:]" to "\\x00-\\x1F\\x7F",
        "[:graph:]" to "!-~",
        "[:print:]" to " -~",
    )
}

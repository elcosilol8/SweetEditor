package io.github.rotalexdev.sweeteditor.textmate

/**
 * Failure to parse a TextMate grammar: invalid JSON, an invalid rule
 * shape, an unknown include, or a regex construct this engine does
 * not support. Why a typed exception instead of degrading: a grammar
 * that half-loads highlights wrongly in silence, which is worse than
 * not loading; hosts can catch this and fall back to plain text or
 * the built-in lexers. [position] is the character offset for JSON
 * syntax errors, null for rule/regex errors (the message names the
 * rule path and pattern instead).
 */
public class TextMateException(
    message: String,
    /** Character offset of a JSON syntax error, or null for rule/regex errors. */
    public val position: Int? = null,
) : IllegalArgumentException(message)

/**
 * A parsed TextMate grammar (the JSON form: `patterns`, `repository`,
 * `match`/`begin`/`end`/`while` rules with captures and includes),
 * ready for [TextMateHighlighter]. The host supplies the grammar JSON
 * and is responsible for its license: this module bundles no grammars
 * (see docs/TEXTMATE.md). Parsing compiles every pattern once, so a
 * grammar is built once and reused across documents; create one
 * highlighter per document/thread, as pattern caches are not
 * synchronized.
 */
public class TextMateGrammar internal constructor(
    /** Grammar display name (`name`), when declared. */
    public val name: String?,
    /** Root scope name (`scopeName`, e.g. `source.kotlin`), when declared. */
    public val scopeName: String?,
    /** File extensions the grammar declares (`fileTypes`), possibly empty. */
    public val fileTypes: List<String>,
    internal val builder: GrammarBuilder,
    internal val rootPatterns: List<TmRule>,
) {
    private var rootEntries: List<TmEntry>? = null
    private val endPatternCache = HashMap<String, CompiledPattern>()

    /** Flattened candidate patterns at the root, computed once. */
    internal fun entries(): List<TmEntry> =
        rootEntries ?: builder.flatten(rootPatterns).also { rootEntries = it }

    /** Flattened candidate patterns inside [rule], computed once per rule. */
    internal fun entries(rule: TmRule): List<TmEntry> =
        rule.entriesCache ?: builder.flatten(rule.patterns).also { rule.entriesCache = it }

    /** Flattened candidate patterns inside a capture, computed once. */
    internal fun entries(capture: TmCapture): List<TmEntry> =
        capture.entriesCache ?: builder.flatten(capture.patterns).also {
            capture.entriesCache = it
        }

    /**
     * Compiled end/while pattern for [rule] after backreference
     * substitution, cached by resolved source: heredocs with the same
     * delimiter compile once, not per line.
     */
    internal fun compiledContinuation(
        rule: TmRule,
        kind: String,
        resolvedSource: String,
    ): CompiledPattern {
        val key = "${rule.id}|$kind|$resolvedSource"
        return endPatternCache.getOrPut(key) {
            CompiledPattern.compile(resolvedSource, "rule ${rule.name ?: rule.id} $kind")
        }
    }

    public companion object {
        /**
         * Parses [json] (a TextMate grammar in JSON form) and compiles
         * all its patterns. Throws [TextMateException] on invalid
         * JSON, invalid rule shapes, unknown includes, external
         * grammar includes (`source.other`, unsupported: no grammar
         * registry), and regex constructs outside the supported
         * subset — never a silently degraded grammar.
         */
        public fun parse(json: String): TextMateGrammar =
            GrammarBuilder(parseJson(json)).build()
    }
}

/** One capture assignment: a scope name and/or sub-patterns for the captured range. */
internal class TmCapture(
    val name: String?,
    val patterns: List<TmRule>,
) {
    var entriesCache: List<TmEntry>? = null
}

/** Where an `include` rule points. */
internal sealed interface TmInclude {
    /** `#name`: a repository entry, resolved in [scopes] order. */
    class Repository(val name: String, val scopes: List<RepositoryScope>) : TmInclude

    /** `$self` / `$base`: the grammar's root patterns. */
    object Self : TmInclude
}

/**
 * One grammar rule. Exactly one shape: match rule, begin/end or
 * begin/while rule, include, or patterns-only container.
 */
internal class TmRule(
    val id: Int,
    val name: String?,
    val contentName: String?,
    val match: CompiledPattern?,
    val captures: Map<Int, TmCapture>,
    val begin: CompiledPattern?,
    val endSource: String?,
    val whileSource: String?,
    val beginCaptures: Map<Int, TmCapture>,
    val endCaptures: Map<Int, TmCapture>,
    val whileCaptures: Map<Int, TmCapture>,
    val patterns: List<TmRule>,
    val applyEndPatternLast: Boolean,
    val include: TmInclude?,
) {
    var entriesCache: List<TmEntry>? = null
}

/** A matchable rule plus scopes inherited from enclosing containers. */
internal class TmEntry(val rule: TmRule, val extraScopes: List<String>)

/** A `repository` object plus the scopes it can see, with a build cache. */
internal class RepositoryScope(
    val entries: Map<String, JsonValue>,
    val path: String,
) {
    val built: HashMap<String, TmRule> = HashMap()
}

/**
 * Builds rules from grammar JSON. Repository entries and includes are
 * resolved lazily during flattening but forced eagerly at parse time,
 * so every regex compiles (and every unsupported construct fails)
 * before the first document is highlighted.
 */
internal class GrammarBuilder(private val root: JsonValue) {
    private var nextId: Int = 0
    private val allRules = ArrayList<TmRule>()
    private lateinit var rootPatterns: List<TmRule>
    private lateinit var rootScope: RepositoryScope

    fun build(): TextMateGrammar {
        val obj = root as? JsonValue.Obj
            ?: throw TextMateException("grammar JSON root must be an object")
        val repository = obj.entries["repository"]
        rootScope = RepositoryScope(
            entries = when (repository) {
                null -> emptyMap()
                is JsonValue.Obj -> repository.entries
                else -> throw TextMateException("grammar repository must be an object")
            },
            path = "repository",
        )
        rootPatterns = buildPatterns(
            obj.entries["patterns"],
            listOf(rootScope),
            "patterns",
        )
        // Force every repository entry and every include to resolve
        // now: parse-time failure beats first-keystroke failure.
        for (name in rootScope.entries.keys) {
            resolveRepository(name, listOf(rootScope), "repository.$name")
        }
        var index = 0
        while (index < allRules.size) {
            val rule = allRules[index++]
            flatten(rule.patterns)
            for (capture in rule.captures.values + rule.beginCaptures.values +
                rule.endCaptures.values + rule.whileCaptures.values) {
                flatten(capture.patterns)
            }
        }
        flatten(rootPatterns)
        return TextMateGrammar(
            name = obj.stringOrNull("name", "grammar"),
            scopeName = obj.stringOrNull("scopeName", "grammar"),
            fileTypes = obj.stringList("fileTypes", "grammar"),
            builder = this,
            rootPatterns = rootPatterns,
        )
    }

    /**
     * Expands includes and patterns-only containers into matchable
     * entries, preserving order (order breaks earliest-match ties).
     * The path set stops include cycles within one expansion; a rule
     * that includes itself through begin/end children is fine, since
     * that expansion happens again per nesting level at lex time.
     */
    fun flatten(patterns: List<TmRule>): List<TmEntry> {
        val out = ArrayList<TmEntry>()
        flattenInto(patterns, emptyList(), HashSet(), out)
        return out
    }

    private fun flattenInto(
        patterns: List<TmRule>,
        extraScopes: List<String>,
        path: MutableSet<Int>,
        out: MutableList<TmEntry>,
    ) {
        for (rule in patterns) {
            val include = rule.include
            when {
                include != null -> {
                    if (!path.add(rule.id)) continue
                    val targets = when (include) {
                        is TmInclude.Self -> rootPatterns
                        is TmInclude.Repository -> listOf(
                            resolveRepository(
                                include.name,
                                include.scopes,
                                "include #${include.name}",
                            ),
                        )
                    }
                    flattenInto(targets, extraScopes, path, out)
                    path.remove(rule.id)
                }
                rule.match == null && rule.begin == null -> {
                    if (!path.add(rule.id)) continue
                    val scopes = extraScopes +
                        listOfNotNull(rule.name, rule.contentName)
                    flattenInto(rule.patterns, scopes, path, out)
                    path.remove(rule.id)
                }
                else -> out += TmEntry(rule, extraScopes)
            }
        }
    }

    private fun resolveRepository(
        name: String,
        scopes: List<RepositoryScope>,
        context: String,
    ): TmRule {
        for (scope in scopes) {
            val json = scope.entries[name] ?: continue
            return scope.built.getOrPut(name) {
                buildRule(json, scopes, "${scope.path}.$name")
            }
        }
        throw TextMateException("unknown include #$name in $context")
    }

    private fun buildPatterns(
        json: JsonValue?,
        scopes: List<RepositoryScope>,
        path: String,
    ): List<TmRule> = when (json) {
        null -> emptyList()
        is JsonValue.Arr -> json.items.mapIndexed { index, item ->
            buildRule(item, scopes, "$path[$index]")
        }
        else -> throw TextMateException("$path must be an array of rules")
    }

    private fun buildRule(
        json: JsonValue,
        scopes: List<RepositoryScope>,
        path: String,
    ): TmRule {
        val obj = json as? JsonValue.Obj
            ?: throw TextMateException("$path must be a rule object")
        // A rule may carry its own repository; its entries shadow
        // outer ones for everything nested in this rule.
        val localRepository = obj.entries["repository"]
        val effectiveScopes = if (localRepository == null) {
            scopes
        } else {
            val entries = (localRepository as? JsonValue.Obj)?.entries
                ?: throw TextMateException("$path.repository must be an object")
            listOf(RepositoryScope(entries, "$path.repository")) + scopes
        }
        val includeText = obj.stringOrNull("include", path)
        val matchText = obj.stringOrNull("match", path)
        val beginText = obj.stringOrNull("begin", path)
        val endText = obj.stringOrNull("end", path)
        val whileText = obj.stringOrNull("while", path)
        if (matchText != null && beginText != null) {
            throw TextMateException("$path has both match and begin")
        }
        if (beginText != null && endText == null && whileText == null) {
            throw TextMateException("$path has begin without end or while")
        }
        if (beginText == null && (endText != null || whileText != null)) {
            throw TextMateException("$path has end/while without begin")
        }
        if (includeText != null && (matchText != null || beginText != null)) {
            throw TextMateException("$path has include together with match/begin")
        }
        // Validate end/while translatability now, with backreferences
        // replaced by a literal: the real pattern depends on the
        // begin match, but unsupported constructs must fail at parse.
        if (endText != null) validateContinuation(endText, "$path.end")
        if (whileText != null) validateContinuation(whileText, "$path.while")
        val captures = buildCaptures(obj.entries["captures"], effectiveScopes, "$path.captures")
        val whileCaptures = buildCaptures(
            obj.entries["whileCaptures"], effectiveScopes, "$path.whileCaptures",
        )
        val rule = TmRule(
            id = nextId++,
            name = obj.stringOrNull("name", path),
            contentName = obj.stringOrNull("contentName", path),
            match = matchText?.let { CompiledPattern.compile(it, "$path.match") },
            captures = captures,
            begin = beginText?.let { CompiledPattern.compile(it, "$path.begin") },
            endSource = endText,
            whileSource = whileText,
            beginCaptures = buildCaptures(
                obj.entries["beginCaptures"], effectiveScopes, "$path.beginCaptures",
            ).ifEmpty { captures }.ifEmpty { whileCaptures },
            endCaptures = buildCaptures(
                obj.entries["endCaptures"], effectiveScopes, "$path.endCaptures",
            ).ifEmpty { captures },
            whileCaptures = whileCaptures.ifEmpty { captures },
            patterns = buildPatterns(obj.entries["patterns"], effectiveScopes, "$path.patterns"),
            applyEndPatternLast = obj.boolOrFalse("applyEndPatternLast", path),
            include = includeText?.let { parseInclude(it, effectiveScopes, path) },
        )
        allRules += rule
        return rule
    }

    private fun parseInclude(
        text: String,
        scopes: List<RepositoryScope>,
        path: String,
    ): TmInclude = when {
        text == "\$self" || text == "\$base" -> TmInclude.Self
        text.startsWith("#") && text.length > 1 ->
            TmInclude.Repository(text.substring(1), scopes)
        else -> throw TextMateException(
            "unsupported include '$text' in $path: external grammar " +
                "includes need a grammar registry this module does not have",
        )
    }

    private fun buildCaptures(
        json: JsonValue?,
        scopes: List<RepositoryScope>,
        path: String,
    ): Map<Int, TmCapture> {
        if (json == null) return emptyMap()
        val obj = json as? JsonValue.Obj
            ?: throw TextMateException("$path must be an object")
        val result = LinkedHashMap<Int, TmCapture>()
        for ((key, value) in obj.entries) {
            val index = key.toIntOrNull()
            if (index == null || index < 0) {
                throw TextMateException("$path key '$key' is not a capture index")
            }
            val captureObj = value as? JsonValue.Obj
                ?: throw TextMateException("$path.$key must be an object")
            val localRepository = captureObj.entries["repository"]
            val effectiveScopes = if (localRepository == null) {
                scopes
            } else {
                val entries = (localRepository as? JsonValue.Obj)?.entries
                    ?: throw TextMateException("$path.$key.repository must be an object")
                listOf(RepositoryScope(entries, "$path.$key.repository")) + scopes
            }
            result[index] = TmCapture(
                name = captureObj.stringOrNull("name", "$path.$key"),
                patterns = buildPatterns(
                    captureObj.entries["patterns"],
                    effectiveScopes,
                    "$path.$key.patterns",
                ),
            )
        }
        return result
    }

    private fun validateContinuation(source: String, context: String) {
        // Replace \1..\9 and \k<name> with a literal so the pattern
        // compiles standalone; only translatability is checked here.
        val sb = StringBuilder(source.length)
        var i = 0
        while (i < source.length) {
            val c = source[i]
            if (c == '\\' && i + 1 < source.length && source[i + 1] in '1'..'9') {
                sb.append('x')
                i += 2
            } else if (c == '\\' && i + 2 < source.length && source[i + 1] == 'k' &&
                (source[i + 2] == '<' || source[i + 2] == '\'')
            ) {
                val terminator = if (source[i + 2] == '<') '>' else '\''
                val close = source.indexOf(terminator, i + 3)
                if (close < 0) {
                    throw TextMateException("unterminated \\k reference in $context: /$source/")
                }
                sb.append('x')
                i = close + 1
            } else {
                sb.append(c)
                i++
            }
        }
        CompiledPattern.compile(sb.toString(), context)
    }
}

private fun JsonValue.Obj.stringOrNull(key: String, path: String): String? =
    when (val value = entries[key]) {
        null -> null
        is JsonValue.Str -> value.value
        else -> throw TextMateException("$path.$key must be a string")
    }

private fun JsonValue.Obj.boolOrFalse(key: String, path: String): Boolean =
    when (val value = entries[key]) {
        null -> false
        is JsonValue.Bool -> value.value
        else -> throw TextMateException("$path.$key must be a boolean")
    }

private fun JsonValue.Obj.stringList(key: String, path: String): List<String> =
    when (val value = entries[key]) {
        null -> emptyList()
        is JsonValue.Arr -> value.items.map { item ->
            (item as? JsonValue.Str)?.value
                ?: throw TextMateException("$path.$key must be an array of strings")
        }
        else -> throw TextMateException("$path.$key must be an array of strings")
    }

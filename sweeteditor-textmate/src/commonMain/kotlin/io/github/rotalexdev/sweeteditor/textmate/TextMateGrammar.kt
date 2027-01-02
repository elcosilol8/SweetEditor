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
) {
    /**
     * Root patterns, filled by the builder before parse returns.
     * A grammar shell exists (and is visible to the registry) while
     * it is still building so mutually-including grammars (HTML
     * embedding JS, JS embedding HTML) can resolve each other;
     * [isBuilt] is false only inside that window.
     */
    internal var rootPatterns: List<TmRule> = emptyList()
    internal var isBuilt: Boolean = false

    /** Compiled `firstLineMatch`, when declared. */
    internal var firstLinePattern: CompiledPattern? = null

    /** Compiled `foldingStartMarker` / `foldingStopMarker`, when declared. */
    internal var foldingStartPattern: CompiledPattern? = null
    internal var foldingStopPattern: CompiledPattern? = null

    /**
     * True when this grammar declares a `firstLineMatch` and it
     * matches [line] (shebangs, `<?xml`, mode lines): how hosts
     * detect a language when the file name says nothing.
     */
    public fun matchesFirstLine(line: String): Boolean =
        firstLinePattern?.find(line, 0) != null

    /** True when the grammar declares both folding markers. */
    public val hasFoldingMarkers: Boolean
        get() = foldingStartPattern != null && foldingStopPattern != null

    private var rootEntries: List<TmEntry>? = null
    private val endPatternCache = HashMap<String, CompiledPattern>()

    /**
     * Flattened candidate patterns at the root, computed once. Not
     * cached while an external include still points at a grammar
     * that is mid-build (include cycle): the next call re-flattens.
     */
    internal fun entries(): List<TmEntry> {
        rootEntries?.let { return it }
        val flat = builder.flatten(rootPatterns)
        if (builder.lastFlattenComplete) rootEntries = flat
        return flat
    }

    /** Flattened candidate patterns inside [rule], computed once per rule. */
    internal fun entries(rule: TmRule): List<TmEntry> {
        rule.entriesCache?.let { return it }
        val flat = rule.owner.flatten(rule.patterns)
        if (rule.owner.lastFlattenComplete) rule.entriesCache = flat
        return flat
    }

    /** Flattened candidate patterns inside a capture, computed once. */
    internal fun entries(capture: TmCapture): List<TmEntry> {
        capture.entriesCache?.let { return it }
        val flat = capture.owner.flatten(capture.patterns)
        if (capture.owner.lastFlattenComplete) capture.entriesCache = flat
        return flat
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
        val key = "${rule.owner.builderId}:${rule.id}|$kind|$resolvedSource"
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
        public fun parse(json: String): TextMateGrammar = parse(json, null)

        /**
         * Parses [json] resolving external includes
         * (`include: "source.other"` or `"source.other#name"`)
         * through [registry]. Without a registry, an external
         * include fails at parse time naming the missing scope:
         * silently dropping an embedded language would highlight
         * it as plain text without anyone noticing.
         */
        public fun parse(
            json: String,
            registry: TextMateGrammarRegistry?,
        ): TextMateGrammar = GrammarBuilder(parseJson(json), registry).build()
    }
}

/** One capture assignment: a scope name and/or sub-patterns for the captured range. */
internal class TmCapture(
    val name: String?,
    val patterns: List<TmRule>,
    val owner: GrammarBuilder,
) {
    var entriesCache: List<TmEntry>? = null
}

/** Where an `include` rule points. */
internal sealed interface TmInclude {
    /** `#name`: a repository entry, resolved in [scopes] order. */
    class Repository(val name: String, val scopes: List<RepositoryScope>) : TmInclude

    /** `$self` / `$base`: the owning grammar's root patterns. */
    object Self : TmInclude

    /**
     * `source.other` / `source.other#name`: another grammar from
     * the registry, whole or one repository entry of it.
     */
    class External(val scopeName: String, val repositoryName: String?) : TmInclude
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
    /** Builder of the grammar this rule belongs to (external rules keep theirs). */
    val owner: GrammarBuilder,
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
internal class GrammarBuilder(
    private val root: JsonValue,
    private val registry: TextMateGrammarRegistry?,
) {
    /** Unique per grammar: rule ids restart at 0 in every grammar. */
    val builderId: Int = nextBuilderId++

    private var nextId: Int = 0
    private val allRules = ArrayList<TmRule>()
    private lateinit var rootPatterns: List<TmRule>
    private lateinit var rootScope: RepositoryScope

    /**
     * False after a flatten that skipped an external grammar still
     * mid-build (include cycle); such results must not be cached.
     */
    var lastFlattenComplete: Boolean = true
        private set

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
        // Shell first, registered before building patterns, so a
        // grammar that (transitively) includes this one resolves to
        // the shell instead of recursing forever.
        val grammar = TextMateGrammar(
            name = obj.stringOrNull("name", "grammar"),
            scopeName = obj.stringOrNull("scopeName", "grammar"),
            fileTypes = obj.stringList("fileTypes", "grammar"),
            builder = this,
        )
        grammar.firstLinePattern = obj.stringOrNull("firstLineMatch", "grammar")
            ?.let { CompiledPattern.compile(it, "grammar.firstLineMatch") }
        grammar.foldingStartPattern = obj.stringOrNull("foldingStartMarker", "grammar")
            ?.let { CompiledPattern.compile(it, "grammar.foldingStartMarker") }
        grammar.foldingStopPattern = obj.stringOrNull("foldingStopMarker", "grammar")
            ?.let { CompiledPattern.compile(it, "grammar.foldingStopMarker") }
        registry?.installShell(grammar)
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
        grammar.rootPatterns = rootPatterns
        grammar.isBuilt = true
        return grammar
    }

    /** Repository rule of this grammar by name, for external `#name` includes. */
    fun repositoryRule(name: String, context: String): TmRule =
        resolveRepository(name, listOf(rootScope), context)

    /**
     * Expands includes and patterns-only containers into matchable
     * entries, preserving order (order breaks earliest-match ties).
     * The path set stops include cycles within one expansion; a rule
     * that includes itself through begin/end children is fine, since
     * that expansion happens again per nesting level at lex time.
     */
    fun flatten(patterns: List<TmRule>): List<TmEntry> {
        lastFlattenComplete = true
        val out = ArrayList<TmEntry>()
        flattenInto(patterns, emptyList(), HashSet(), out)
        return out
    }

    private fun externalTargets(include: TmInclude.External): List<TmRule> {
        val registry = registry ?: throw TextMateException(
            "external include '${include.scopeName}' needs a " +
                "TextMateGrammarRegistry; parse with one or register the grammar",
        )
        val grammar = registry.grammar(include.scopeName)
            ?: throw TextMateException(
                "external include '${include.scopeName}' is not in the registry",
            )
        if (!grammar.isBuilt) {
            // Include cycle: the other grammar is still building.
            // Defer: entries re-flatten once it is built; caching
            // this partial result would lose the embedded language.
            lastFlattenComplete = false
            return emptyList()
        }
        val repositoryName = include.repositoryName
        return if (repositoryName == null) {
            grammar.rootPatterns
        } else {
            listOf(
                grammar.builder.repositoryRule(
                    repositoryName,
                    "include ${include.scopeName}#$repositoryName",
                ),
            )
        }
    }

    internal fun flattenInto(
        patterns: List<TmRule>,
        extraScopes: List<String>,
        path: MutableSet<TmRule>,
        out: MutableList<TmEntry>,
    ) {
        for (rule in patterns) {
            val include = rule.include
            when {
                include != null -> {
                    if (!path.add(rule)) continue
                    val targets = when (include) {
                        is TmInclude.Self -> rule.owner.rootPatterns
                        is TmInclude.Repository -> listOf(
                            resolveRepository(
                                include.name,
                                include.scopes,
                                "include #${include.name}",
                            ),
                        )
                        is TmInclude.External -> externalTargets(include)
                    }
                    // External targets flatten under their own owner
                    // so $self and repository scopes stay theirs.
                    val targetOwner = targets.firstOrNull()?.owner ?: this
                    targetOwner.flattenInto(targets, extraScopes, path, out)
                    if (!targetOwner.lastFlattenComplete) lastFlattenComplete = false
                    path.remove(rule)
                }
                rule.match == null && rule.begin == null -> {
                    if (!path.add(rule)) continue
                    val scopes = extraScopes +
                        listOfNotNull(rule.name, rule.contentName)
                    flattenInto(rule.patterns, scopes, path, out)
                    path.remove(rule)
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
            owner = this,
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
        text.isNotBlank() && !text.startsWith("$") -> {
            val hash = text.indexOf('#')
            if (hash < 0) {
                TmInclude.External(text, null)
            } else {
                val scope = text.substring(0, hash)
                val repository = text.substring(hash + 1)
                if (scope.isEmpty() || repository.isEmpty()) {
                    throw TextMateException("malformed include '$text' in $path")
                }
                TmInclude.External(scope, repository)
            }
        }
        else -> throw TextMateException("unsupported include '$text' in $path")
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
                owner = this,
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

private var nextBuilderId: Int = 0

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

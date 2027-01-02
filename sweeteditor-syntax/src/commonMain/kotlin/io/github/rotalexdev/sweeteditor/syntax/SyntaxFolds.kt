package io.github.rotalexdev.sweeteditor.syntax

import io.github.rotalexdev.sweeteditor.core.EditorDocument
import io.github.rotalexdev.sweeteditor.core.FoldProvider
import io.github.rotalexdev.sweeteditor.core.FoldRange
import io.github.rotalexdev.sweeteditor.core.TokenKind

/**
 * Fold ranges derived from the real lexers, not raw brace counting:
 * brackets inside strings/comments do not fold, heredoc bodies,
 * block comments, raw/triple strings and Markdown fences fold as
 * units, markup folds by tag nesting, Python/YAML/Haskell by
 * indentation, Markdown by heading section, and shell/Ruby/Lua
 * keyword blocks (`if`/`fi`, `def`/`end`, `function`/`end`, ...)
 * by keyword matching. The compiled
 * core still owns folded state and hidden-line layout; this only
 * supplies ranges, like every [FoldProvider].
 *
 * Language resolution matches [SyntaxHighlighter]: the document's
 * `languageId`, else [defaultLanguage], else no folds (never a
 * guessed language). Get one from
 * [SyntaxHighlighter.foldProvider] so highlighting and folding
 * always agree on the language.
 */
public class SyntaxFoldProvider(
    /** Language folded when a document does not name one. */
    public val defaultLanguage: SyntaxLanguage? = null,
) : FoldProvider {
    override fun folds(doc: EditorDocument): List<FoldRange> {
        val language = SyntaxLanguage.fromId(doc.languageId) ?: defaultLanguage
            ?: return emptyList()
        return syntaxFolds(doc.lines, language)
    }

    /** Fold ranges for [text] as [language]. */
    public fun folds(text: String, language: SyntaxLanguage): List<FoldRange> =
        syntaxFolds(text.split("\n"), language)
}

/** A [SyntaxFoldProvider] sharing this highlighter's default language. */
public fun SyntaxHighlighter.foldProvider(): SyntaxFoldProvider =
    SyntaxFoldProvider(defaultLanguage)

/** One lexed line: spans plus the states around it. */
private class LexedLine(
    val spans: List<io.github.rotalexdev.sweeteditor.core.SyntaxSpan>,
    val startState: LexState,
    val endState: LexState,
)

internal fun syntaxFolds(lines: List<String>, language: SyntaxLanguage): List<FoldRange> {
    if (lines.size < 2) return emptyList()
    val lexer = lexerFor(language)
    val lexed = ArrayList<LexedLine>(lines.size)
    var state = LexState.Initial
    for (i in lines.indices) {
        val result = lexer.lex(lines[i], i, state)
        lexed += LexedLine(result.spans, state, result.endState)
        state = result.endState
    }
    val out = mutableListOf<FoldRange>()
    stateRegionFolds(lines, lexed, out)
    when (language) {
        SyntaxLanguage.XML, SyntaxLanguage.HTML -> markupFolds(lines, lexed, out)
        SyntaxLanguage.MARKDOWN -> markdownFolds(lines, out)
        SyntaxLanguage.PYTHON, SyntaxLanguage.YAML, SyntaxLanguage.HASKELL ->
            indentFolds(lines, out)
        SyntaxLanguage.SHELL -> keywordFolds(lines, lexed, SHELL_BLOCKS, out)
        SyntaxLanguage.RUBY -> keywordFolds(lines, lexed, RUBY_BLOCKS, out)
        SyntaxLanguage.LUA -> keywordFolds(lines, lexed, LUA_BLOCKS, out)
        SyntaxLanguage.JSON, SyntaxLanguage.TOML, SyntaxLanguage.CSS ->
            bracketFolds(lines, lexed, out, brackets = "{}[]")
        else -> bracketFolds(lines, lexed, out, brackets = "{}[]()")
    }
    if (language == SyntaxLanguage.PYTHON || language == SyntaxLanguage.HASKELL) {
        bracketFolds(lines, lexed, out, brackets = "[](){}")
    }
    return out
        .filter { it.endLine > it.startLine }
        .distinct()
        .sortedWith(compareBy({ it.startLine }, { -it.endLine }))
}

/**
 * Cross-line lexer regions (heredoc, block comment, raw/triple
 * string, fence, CDATA, markup comment) fold from the line that
 * opened them to the line that closed them. Derived purely from
 * start/end states, so it cannot disagree with highlighting.
 */
private fun stateRegionFolds(
    lines: List<String>,
    lexed: List<LexedLine>,
    out: MutableList<FoldRange>,
) {
    var openLine = -1
    var openMode: LexState.Mode? = null
    for (i in lines.indices) {
        val end = lexed[i].endState
        if (openMode == null && end.mode in REGION_MODES) {
            openLine = i
            openMode = end.mode
        } else if (openMode != null && end.mode != openMode) {
            // Region closed on this line (or handed over to another).
            out += FoldRange(openLine, i)
            openMode = if (end.mode in REGION_MODES) end.mode else null
            openLine = i
        }
    }
    if (openMode != null && lines.lastIndex > openLine) {
        out += FoldRange(openLine, lines.lastIndex)
    }
}

private val REGION_MODES = setOf(
    LexState.Mode.HEREDOC,
    LexState.Mode.BLOCK_COMMENT,
    LexState.Mode.RAW_STRING,
    LexState.Mode.TEXT_BLOCK,
    LexState.Mode.FENCE,
    LexState.Mode.CDATA,
    LexState.Mode.MARKUP_COMMENT,
    LexState.Mode.CSS_COMMENT,
)

/** True when [column] on this line is inside a string/comment span. */
private fun LexedLine.masked(column: Int): Boolean = spans.any { span ->
    column in span.start until span.end &&
        (span.kind == TokenKind.STRING || span.kind == TokenKind.COMMENT ||
            span.kind == TokenKind.PREPROCESSOR)
}

/** Bracket matching over unmasked code only. */
private fun bracketFolds(
    lines: List<String>,
    lexed: List<LexedLine>,
    out: MutableList<FoldRange>,
    brackets: String,
) {
    val openers = brackets.filterIndexed { index, _ -> index % 2 == 0 }.toSet()
    val closerOf = brackets.chunked(2).associate { it[1] to it[0] }
    val stack = mutableListOf<Pair<Char, Int>>()
    for (i in lines.indices) {
        val line = lines[i]
        for (col in line.indices) {
            val c = line[col]
            if (c !in brackets || lexed[i].masked(col)) continue
            if (c in openers) {
                stack += c to i
            } else {
                val want = closerOf[c]
                val at = stack.indexOfLast { it.first == want }
                if (at >= 0) {
                    val startLine = stack[at].second
                    // Drop the match and anything unclosed inside it.
                    while (stack.size > at) stack.removeAt(stack.lastIndex)
                    if (i > startLine) out += FoldRange(startLine, i)
                }
            }
        }
    }
}

/** Tag nesting for XML/HTML; void/self-closing tags never open. */
private fun markupFolds(
    lines: List<String>,
    lexed: List<LexedLine>,
    out: MutableList<FoldRange>,
) {
    val stack = mutableListOf<Pair<String, Int>>()
    val tagPattern = Regex("""<(/?)([A-Za-z][A-Za-z0-9._:-]*)((?:[^>"']|"[^"]*"|'[^']*')*?)(/?)>""")
    for (i in lines.indices) {
        for (match in tagPattern.findAll(lines[i])) {
            if (lexed[i].masked(match.range.first)) continue
            val closing = match.groupValues[1] == "/"
            val name = match.groupValues[2].lowercase()
            val selfClosing = match.groupValues[4] == "/" || name in VOID_TAGS
            when {
                closing -> {
                    val at = stack.indexOfLast { it.first == name }
                    if (at >= 0) {
                        val startLine = stack[at].second
                        while (stack.size > at) stack.removeAt(stack.lastIndex)
                        if (i > startLine) out += FoldRange(startLine, i)
                    }
                }
                !selfClosing -> stack += name to i
            }
        }
    }
}

private val VOID_TAGS = setOf(
    "area", "base", "br", "col", "embed", "hr", "img", "input",
    "link", "meta", "param", "source", "track", "wbr",
)

/** Heading sections; fences already fold via lexer state. */
private fun markdownFolds(lines: List<String>, out: MutableList<FoldRange>) {
    val headings = mutableListOf<Pair<Int, Int>>() // line to level
    var inFence = false
    for (i in lines.indices) {
        val trimmed = lines[i].trimStart()
        if (trimmed.startsWith("```") || trimmed.startsWith("~~~")) {
            inFence = !inFence
            continue
        }
        if (inFence) continue
        val level = trimmed.takeWhile { it == '#' }.length
        if (level in 1..6 && trimmed.getOrNull(level) == ' ') headings += i to level
    }
    for ((index, heading) in headings.withIndex()) {
        val (line, level) = heading
        var end = lines.lastIndex
        for (next in headings.drop(index + 1)) {
            if (next.second <= level) {
                end = next.first - 1
                break
            }
        }
        while (end > line && lines[end].isBlank()) end--
        if (end > line) out += FoldRange(line, end)
    }
}

/** Indentation blocks (Python/YAML): a line folds its deeper block. */
private fun indentFolds(lines: List<String>, out: MutableList<FoldRange>) {
    fun indentOf(line: String): Int {
        var count = 0
        for (c in line) {
            when (c) {
                ' ' -> count++
                '\t' -> count += 4
                else -> return count
            }
        }
        return count
    }
    for (i in lines.indices) {
        if (lines[i].isBlank()) continue
        val base = indentOf(lines[i])
        var end = -1
        var j = i + 1
        while (j < lines.size) {
            if (lines[j].isNotBlank()) {
                if (indentOf(lines[j]) <= base) break
                end = j
            }
            j++
        }
        if (end > i) out += FoldRange(i, end)
    }
}

private val SHELL_BLOCKS = mapOf(
    "if" to "fi", "for" to "done", "while" to "done",
    "until" to "done", "case" to "esac", "select" to "done",
)
private val RUBY_BLOCKS = mapOf(
    "def" to "end", "class" to "end", "module" to "end", "if" to "end",
    "unless" to "end", "case" to "end", "begin" to "end", "do" to "end",
    "while" to "end", "until" to "end", "for" to "end",
)
// No "do": `for ... do` / `while ... do` share one `end` with the
// loop opener, so counting `do` would leave the loop unclosed. A
// standalone `do ... end` block simply does not fold.
private val LUA_BLOCKS = mapOf(
    "function" to "end", "if" to "end", "for" to "end",
    "while" to "end", "repeat" to "until",
)

/**
 * Keyword blocks over unmasked words. A closer matches the nearest
 * opener expecting it; one-liners (`if x; then y; fi`, `def f; end`)
 * produce no fold because start and end share a line.
 */
private fun keywordFolds(
    lines: List<String>,
    lexed: List<LexedLine>,
    blocks: Map<String, String>,
    out: MutableList<FoldRange>,
) {
    val closers = blocks.values.toSet()
    val stack = mutableListOf<Pair<String, Int>>() // expected closer to line
    val wordPattern = Regex("""[A-Za-z_][A-Za-z0-9_]*""")
    for (i in lines.indices) {
        for (match in wordPattern.findAll(lines[i])) {
            if (lexed[i].masked(match.range.first)) continue
            val word = match.value
            when {
                word in blocks -> stack += blocks.getValue(word) to i
                word in closers -> {
                    val at = stack.indexOfLast { it.first == word }
                    if (at >= 0) {
                        val startLine = stack[at].second
                        while (stack.size > at) stack.removeAt(stack.lastIndex)
                        if (i > startLine) out += FoldRange(startLine, i)
                    }
                }
            }
        }
    }
    // Shell functions / Ruby blocks also use braces in places.
    bracketFolds(lines, lexed, out, brackets = "{}")
}

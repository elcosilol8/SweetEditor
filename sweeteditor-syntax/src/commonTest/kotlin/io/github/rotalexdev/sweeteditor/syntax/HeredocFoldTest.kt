package io.github.rotalexdev.sweeteditor.syntax

import io.github.rotalexdev.sweeteditor.core.EditorDocument
import io.github.rotalexdev.sweeteditor.core.FoldRange
import io.github.rotalexdev.sweeteditor.core.TokenKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Heredocs, syntax-derived folding and the Swift/Dart/PHP/Ruby/TOML lexers. */
class HeredocFoldTest {

    private fun spans(
        language: SyntaxLanguage,
        text: String,
    ): List<Triple<Int, TokenKind, String>> {
        val lines = text.split("\n")
        return SyntaxHighlighter.of(language).highlight(text, language)
            .map { Triple(it.line, it.kind, lines[it.line].substring(it.start, it.end)) }
    }

    private fun folds(language: SyntaxLanguage, text: String): List<FoldRange> =
        SyntaxFoldProvider(language).folds(EditorDocument(text, language.id))

    @Test
    fun shellHeredocBodyIsStringWithExpansion() {
        val text = "cat <<EOF\nhello \$name and \${other}\nEOF\necho done"
        val spans = spans(SyntaxLanguage.SHELL, text)
        assertTrue(Triple(0, TokenKind.STRING, "<<EOF") in spans, spans.toString())
        assertTrue(Triple(1, TokenKind.PROPERTY, "\$name") in spans, spans.toString())
        assertTrue(Triple(1, TokenKind.PROPERTY, "\${other}") in spans, spans.toString())
        assertTrue(Triple(2, TokenKind.STRING, "EOF") in spans, spans.toString())
        // Line after the terminator lexes as shell again.
        assertTrue(Triple(3, TokenKind.KEYWORD, "echo") in spans, spans.toString())
    }

    @Test
    fun shellQuotedHeredocDoesNotExpandAndStripsTabs() {
        val text = "cat <<-'END'\n\tno \$expansion here\n\tEND\necho ok"
        val spans = spans(SyntaxLanguage.SHELL, text)
        assertTrue(spans.none { it.second == TokenKind.PROPERTY }, spans.toString())
        assertTrue(Triple(3, TokenKind.KEYWORD, "echo") in spans, spans.toString())
    }

    @Test
    fun shellMultipleHeredocsQueueInOrder() {
        val text = "cat <<A <<B\nbody a\nA\nbody b\nB\necho end"
        val spans = spans(SyntaxLanguage.SHELL, text)
        assertTrue(Triple(1, TokenKind.STRING, "body a") in spans, spans.toString())
        assertTrue(Triple(3, TokenKind.STRING, "body b") in spans, spans.toString())
        assertTrue(Triple(5, TokenKind.KEYWORD, "echo") in spans, spans.toString())
    }

    @Test
    fun shellShiftAndHerestringAreNotHeredocs() {
        val text = "echo \$((1 << 2))\ngrep x <<<\"\$word\"\necho after"
        val spans = spans(SyntaxLanguage.SHELL, text)
        assertTrue(Triple(2, TokenKind.KEYWORD, "echo") in spans, spans.toString())
        assertTrue(spans.none { it.first == 1 && it.third == "body" }, spans.toString())
    }

    @Test
    fun rubySquigglyHeredocAndNowdocPhp() {
        val ruby = "query = <<~SQL\n  select * from t where id = #{id}\nSQL\nputs query"
        val rubySpans = spans(SyntaxLanguage.RUBY, ruby)
        assertTrue(Triple(1, TokenKind.PROPERTY, "#{id}") in rubySpans, rubySpans.toString())
        assertTrue(Triple(3, TokenKind.KEYWORD, "puts") in rubySpans, rubySpans.toString())

        val php = "<?php\n\$x = <<<'TXT'\nno \$expansion\nTXT;\necho \$x;"
        val phpSpans = spans(SyntaxLanguage.PHP, php)
        assertTrue(Triple(0, TokenKind.PREPROCESSOR, "<?php") in phpSpans, phpSpans.toString())
        assertTrue(phpSpans.none { it.first == 2 && it.second == TokenKind.PROPERTY }, phpSpans.toString())
        assertTrue(Triple(4, TokenKind.KEYWORD, "echo") in phpSpans, phpSpans.toString())
    }

    @Test
    fun rubyAppendIsNotHeredoc() {
        val text = "items << item\nitems << other\nputs items.size"
        val spans = spans(SyntaxLanguage.RUBY, text)
        assertTrue(Triple(2, TokenKind.KEYWORD, "puts") in spans, spans.toString())
        assertTrue(spans.none { it.second == TokenKind.STRING }, spans.toString())
    }

    @Test
    fun heredocEditResynchronizesIncrementally() {
        val highlighter = IncrementalHighlighter(SyntaxLanguage.SHELL)
        val before = listOf("cat <<EOF", "hello", "EOF", "echo done")
        highlighter.update(before)
        val after = listOf("cat <<EOF", "hello world", "EOF", "echo done")
        val incremental = highlighter.update(after)
        val fresh = SyntaxHighlighter.of(SyntaxLanguage.SHELL)
            .highlight(after.joinToString("\n"), SyntaxLanguage.SHELL)
        assertEquals(fresh, incremental)
        assertTrue(highlighter.lastUpdateLinesLexed <= 2, "lexed ${highlighter.lastUpdateLinesLexed}")
    }

    @Test
    fun foldsIgnoreBracesInStringsAndComments() {
        val text = "fun f() {\n    val s = \"}\"\n    // }\n    return\n}"
        assertEquals(listOf(FoldRange(0, 4)), folds(SyntaxLanguage.KOTLIN, text))
    }

    @Test
    fun foldsHeredocAndKeywordBlocks() {
        val text = "if true; then\n  cat <<EOF\n  body\nEOF\nfi"
        val folds = folds(SyntaxLanguage.SHELL, text)
        assertTrue(FoldRange(1, 3) in folds, folds.toString())
        assertTrue(FoldRange(0, 4) in folds, folds.toString())
    }

    @Test
    fun foldsMarkupByTagNesting() {
        val text = "<div>\n  <p>hi<br>there</p>\n  <span>x</span>\n</div>"
        val folds = folds(SyntaxLanguage.HTML, text)
        assertEquals(listOf(FoldRange(0, 3)), folds)
    }

    @Test
    fun foldsPythonByIndentation() {
        val text = "def f():\n    if x:\n        return 1\n    return 0\n\nprint(f())"
        val folds = folds(SyntaxLanguage.PYTHON, text)
        assertTrue(FoldRange(0, 3) in folds, folds.toString())
        assertTrue(FoldRange(1, 2) in folds, folds.toString())
    }

    @Test
    fun foldsMarkdownHeadingsAndFences() {
        val text = "# Title\nintro\n## Code\n```kotlin\nval x = 1\n```\n## Next\nend"
        val folds = folds(SyntaxLanguage.MARKDOWN, text)
        assertTrue(FoldRange(3, 5) in folds, folds.toString())
        assertTrue(FoldRange(2, 5) in folds, folds.toString())
        assertTrue(FoldRange(0, 7) in folds, folds.toString())
    }

    @Test
    fun foldsRubyDefEndAndBlockComment() {
        val text = "=begin\nnotes\n=end\ndef greet(name)\n  \"hi #{name}\"\nend"
        val folds = folds(SyntaxLanguage.RUBY, text)
        assertTrue(FoldRange(0, 2) in folds, folds.toString())
        assertTrue(FoldRange(3, 5) in folds, folds.toString())
    }

    @Test
    fun swiftGolden() {
        val text = "struct Greeter {\n    func greet(name: String) -> String { \"hi \\(name)\" }\n}"
        val spans = spans(SyntaxLanguage.SWIFT, text)
        assertTrue(Triple(0, TokenKind.KEYWORD, "struct") in spans, spans.toString())
        assertTrue(Triple(1, TokenKind.FUNCTION, "greet") in spans, spans.toString())
        assertTrue(Triple(1, TokenKind.TYPE, "String") in spans, spans.toString())
        assertTrue(spans.any { it.second == TokenKind.PARAMETER && it.third == "name" }, spans.toString())
    }

    @Test
    fun dartGolden() {
        val text = "class Greeter {\n  String greet(String name) => 'hi \$name';\n}"
        val spans = spans(SyntaxLanguage.DART, text)
        assertTrue(Triple(0, TokenKind.KEYWORD, "class") in spans, spans.toString())
        assertTrue(Triple(1, TokenKind.TYPE, "String") in spans, spans.toString())
        assertTrue(Triple(1, TokenKind.PROPERTY, "\$name") in spans, spans.toString())
    }

    @Test
    fun phpGolden() {
        val text = "<?php\nfunction greet(string \$name): string { return \"hi \$name\"; }"
        val spans = spans(SyntaxLanguage.PHP, text)
        assertTrue(Triple(1, TokenKind.KEYWORD, "function") in spans, spans.toString())
        assertTrue(Triple(1, TokenKind.FUNCTION, "greet") in spans, spans.toString())
        assertTrue(spans.any { it.second == TokenKind.PROPERTY && it.third == "\$name" }, spans.toString())
    }

    @Test
    fun rubyGolden() {
        val text = "class Greeter\n  def greet(name = :world)\n    @count = 1 # bump\n  end\nend"
        val spans = spans(SyntaxLanguage.RUBY, text)
        assertTrue(Triple(0, TokenKind.KEYWORD, "class") in spans, spans.toString())
        assertTrue(Triple(1, TokenKind.CONSTANT, ":world") in spans, spans.toString())
        assertTrue(Triple(2, TokenKind.PROPERTY, "@count") in spans, spans.toString())
        assertTrue(Triple(2, TokenKind.COMMENT, "# bump") in spans, spans.toString())
    }

    @Test
    fun tomlGolden() {
        val text = "[package]\nname = \"sweeteditor\"\nversion = 1\nstable = true # yes"
        val spans = spans(SyntaxLanguage.TOML, text)
        assertTrue(Triple(0, TokenKind.TYPE, "[package]") in spans, spans.toString())
        assertTrue(Triple(1, TokenKind.PROPERTY, "name") in spans, spans.toString())
        assertTrue(Triple(1, TokenKind.STRING, "\"sweeteditor\"") in spans, spans.toString())
        assertTrue(Triple(2, TokenKind.NUMBER, "1") in spans, spans.toString())
        assertTrue(Triple(3, TokenKind.CONSTANT, "true") in spans, spans.toString())
    }

    @Test
    fun languageDetectionForNewLanguages() {
        assertEquals(SyntaxLanguage.SWIFT, SyntaxLanguage.detect("App.swift"))
        assertEquals(SyntaxLanguage.DART, SyntaxLanguage.detect("main.dart"))
        assertEquals(SyntaxLanguage.PHP, SyntaxLanguage.detect("index.php"))
        assertEquals(SyntaxLanguage.RUBY, SyntaxLanguage.detect("Gemfile"))
        assertEquals(SyntaxLanguage.TOML, SyntaxLanguage.detect("Cargo.toml"))
        assertEquals(SyntaxLanguage.RUBY, SyntaxLanguage.fromId("rb"))
    }
}

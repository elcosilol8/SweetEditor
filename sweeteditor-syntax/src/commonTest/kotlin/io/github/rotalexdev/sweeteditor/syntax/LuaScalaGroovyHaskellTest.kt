package io.github.rotalexdev.sweeteditor.syntax

import io.github.rotalexdev.sweeteditor.core.EditorDocument
import io.github.rotalexdev.sweeteditor.core.FoldRange
import io.github.rotalexdev.sweeteditor.core.TokenKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Golden spans + folds for the Lua, Scala, Groovy and Haskell lexers. */
class LuaScalaGroovyHaskellTest {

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
    fun luaGolden() {
        val text = "local Greeter = {}\n-- greeting\n" +
            "function Greeter.greet(name)\n" +
            "  local msg = \"hi \" .. name\n" +
            "  return msg\nend"
        val spans = spans(SyntaxLanguage.LUA, text)
        assertTrue(Triple(0, TokenKind.KEYWORD, "local") in spans, spans.toString())
        assertTrue(Triple(1, TokenKind.COMMENT, "-- greeting") in spans, spans.toString())
        assertTrue(Triple(2, TokenKind.KEYWORD, "function") in spans, spans.toString())
        assertTrue(Triple(2, TokenKind.FUNCTION, "greet") in spans, spans.toString())
        assertTrue(Triple(3, TokenKind.STRING, "\"hi \"") in spans, spans.toString())
        assertTrue(Triple(3, TokenKind.OPERATOR, "..") in spans, spans.toString())
        assertTrue(Triple(4, TokenKind.KEYWORD, "return") in spans, spans.toString())
        assertTrue(Triple(5, TokenKind.KEYWORD, "end") in spans, spans.toString())
    }

    @Test
    fun luaLongCommentAndLongStringLevels() {
        val text = "--[==[\n]] does not close this\n]==]\n" +
            "local text = [[\nhello\n]]\n" +
            "local level = [==[a ]] b]==]\nprint(text)"
        val spans = spans(SyntaxLanguage.LUA, text)
        assertTrue(
            Triple(1, TokenKind.COMMENT, "]] does not close this") in spans,
            spans.toString(),
        )
        assertTrue(Triple(3, TokenKind.KEYWORD, "local") in spans, spans.toString())
        assertTrue(Triple(4, TokenKind.STRING, "hello") in spans, spans.toString())
        assertTrue(
            Triple(6, TokenKind.STRING, "[==[a ]] b]==]") in spans,
            spans.toString(),
        )
        assertTrue(Triple(7, TokenKind.FUNCTION, "print") in spans, spans.toString())
    }

    @Test
    fun luaConstantsNumbersAndIndexingIsNotLongString() {
        val text = "local ok = true and nil == nil\nlocal mask = 0xFF\n" +
            "local v = t[1] + u[idx[2]]\nfor i = 1, 10 do print(i) end"
        val spans = spans(SyntaxLanguage.LUA, text)
        assertTrue(Triple(0, TokenKind.CONSTANT, "true") in spans, spans.toString())
        assertTrue(Triple(0, TokenKind.CONSTANT, "nil") in spans, spans.toString())
        assertTrue(Triple(0, TokenKind.KEYWORD, "and") in spans, spans.toString())
        assertTrue(Triple(1, TokenKind.NUMBER, "0xFF") in spans, spans.toString())
        assertTrue(spans.none { it.first == 2 && it.second == TokenKind.STRING }, spans.toString())
        assertTrue(Triple(3, TokenKind.KEYWORD, "for") in spans, spans.toString())
        assertTrue(Triple(3, TokenKind.KEYWORD, "do") in spans, spans.toString())
        assertTrue(Triple(3, TokenKind.KEYWORD, "end") in spans, spans.toString())
    }

    @Test
    fun luaFoldsKeywordBlocksAndTables() {
        val text = "function greet(name)\n  if name then\n    return \"hi\"\n  end\n" +
            "  return \"?\"\nend"
        val folds = folds(SyntaxLanguage.LUA, text)
        assertTrue(FoldRange(0, 5) in folds, folds.toString())
        assertTrue(FoldRange(1, 3) in folds, folds.toString())

        // `for ... do` shares one `end`: exactly one fold, not two.
        assertEquals(
            listOf(FoldRange(0, 2)),
            folds(SyntaxLanguage.LUA, "for i = 1, 3 do\n  print(i)\nend"),
        )
        val table = "local t = {\n  1,\n  2,\n}\nrepeat\n  print(t)\nuntil true"
        val tableFolds = folds(SyntaxLanguage.LUA, table)
        assertTrue(FoldRange(0, 3) in tableFolds, tableFolds.toString())
        assertTrue(FoldRange(4, 6) in tableFolds, tableFolds.toString())
    }

    @Test
    fun luaLongCommentEditResynchronizesIncrementally() {
        val highlighter = IncrementalHighlighter(SyntaxLanguage.LUA)
        val before = listOf("--[[", "hello", "]]", "print(1)")
        highlighter.update(before)
        val after = listOf("--[[", "hello world", "]]", "print(1)")
        val incremental = highlighter.update(after)
        val fresh = SyntaxHighlighter.of(SyntaxLanguage.LUA)
            .highlight(after.joinToString("\n"), SyntaxLanguage.LUA)
        assertEquals(fresh, incremental)
        assertTrue(highlighter.lastUpdateLinesLexed <= 2, "lexed ${highlighter.lastUpdateLinesLexed}")
    }

    @Test
    fun scalaGolden() {
        val text = "package demo\nobject Greeter {\n" +
            "  def greet(name: String): String = s\"hi \$name and \${name.length}\"\n}"
        val spans = spans(SyntaxLanguage.SCALA, text)
        assertTrue(Triple(0, TokenKind.KEYWORD, "package") in spans, spans.toString())
        assertTrue(Triple(1, TokenKind.KEYWORD, "object") in spans, spans.toString())
        assertTrue(Triple(1, TokenKind.TYPE, "Greeter") in spans, spans.toString())
        assertTrue(Triple(2, TokenKind.KEYWORD, "def") in spans, spans.toString())
        assertTrue(Triple(2, TokenKind.FUNCTION, "greet") in spans, spans.toString())
        assertTrue(Triple(2, TokenKind.TYPE, "String") in spans, spans.toString())
        assertTrue(Triple(2, TokenKind.PROPERTY, "\$name") in spans, spans.toString())
        assertTrue(Triple(2, TokenKind.PROPERTY, "length") in spans, spans.toString())
        assertTrue(
            spans.any { it.second == TokenKind.STRING && it.third.contains("hi") },
            spans.toString(),
        )
    }

    @Test
    fun scalaNestedCommentAndPlainStringDoesNotInterpolate() {
        val text = "/* outer /* inner */ still comment */ val x = 1\n" +
            "val plain = \"cost \$name\"\n" +
            "val raw = raw\"cost \$name\"\n" +
            "val triple = \"\"\"hi \$name\"\"\"\n" +
            "val interp = s\"\"\"hi \$name\"\"\""
        val spans = spans(SyntaxLanguage.SCALA, text)
        assertEquals(
            listOf(Triple(0, TokenKind.COMMENT, "/* outer /* inner */ still comment */")),
            spans.filter { it.second == TokenKind.COMMENT },
        )
        assertTrue(Triple(0, TokenKind.KEYWORD, "val") in spans, spans.toString())
        assertTrue(Triple(1, TokenKind.STRING, "\"cost \$name\"") in spans, spans.toString())
        assertTrue(spans.none { it.first == 1 && it.second == TokenKind.PROPERTY }, spans.toString())
        assertTrue(Triple(2, TokenKind.PROPERTY, "\$name") in spans, spans.toString())
        assertTrue(spans.none { it.first == 3 && it.second == TokenKind.PROPERTY }, spans.toString())
        assertTrue(Triple(4, TokenKind.PROPERTY, "\$name") in spans, spans.toString())
    }

    @Test
    fun scalaSymbolBacktickCharEnumGiven() {
        val text = "@deprecated(\"x\")\nval sym = 'name\nval ch = 'a'\n" +
            "val `type` = 1\nenum Color { case Red, Green }\n" +
            "given ordering: Ordering[Int] with"
        val spans = spans(SyntaxLanguage.SCALA, text)
        assertTrue(Triple(0, TokenKind.ANNOTATION, "@deprecated") in spans, spans.toString())
        assertTrue(Triple(1, TokenKind.CONSTANT, "'name") in spans, spans.toString())
        assertTrue(Triple(2, TokenKind.STRING, "'a'") in spans, spans.toString())
        assertTrue(spans.none { it.second == TokenKind.KEYWORD && it.third == "type" }, spans.toString())
        assertTrue(Triple(3, TokenKind.NUMBER, "1") in spans, spans.toString())
        assertTrue(Triple(4, TokenKind.KEYWORD, "enum") in spans, spans.toString())
        assertTrue(Triple(4, TokenKind.KEYWORD, "case") in spans, spans.toString())
        assertTrue(Triple(5, TokenKind.KEYWORD, "given") in spans, spans.toString())
        assertTrue(Triple(5, TokenKind.TYPE, "Ordering") in spans, spans.toString())
        assertTrue(Triple(5, TokenKind.TYPE, "Int") in spans, spans.toString())
    }

    @Test
    fun scalaFoldsBraces() {
        val text = "object Greeter {\n  def greet(name: String): String = {\n" +
            "    s\"hi \$name\"\n  }\n}"
        assertEquals(
            listOf(FoldRange(0, 4), FoldRange(1, 3)),
            folds(SyntaxLanguage.SCALA, text),
        )
    }

    @Test
    fun groovyGolden() {
        val text = "class Greeter {\n  String greet(String name) {\n" +
            "    return \"hi \$name and \${name.toUpperCase()}\"\n  }\n}"
        val spans = spans(SyntaxLanguage.GROOVY, text)
        assertTrue(Triple(0, TokenKind.KEYWORD, "class") in spans, spans.toString())
        assertTrue(Triple(0, TokenKind.TYPE, "Greeter") in spans, spans.toString())
        assertTrue(Triple(1, TokenKind.TYPE, "String") in spans, spans.toString())
        assertTrue(Triple(1, TokenKind.FUNCTION, "greet") in spans, spans.toString())
        assertTrue(Triple(2, TokenKind.KEYWORD, "return") in spans, spans.toString())
        assertTrue(Triple(2, TokenKind.PROPERTY, "\$name") in spans, spans.toString())
        assertTrue(Triple(2, TokenKind.FUNCTION, "toUpperCase") in spans, spans.toString())
    }

    @Test
    fun groovyGStringChainsAndSingleQuoteIsPlain() {
        val text = "def msg = \"hi \$person.name\"\ndef plain = 'hi \$name'\n" +
            "def triple = \"\"\"hi \$name\"\"\"\ndef raw = '''hi \$name'''"
        val spans = spans(SyntaxLanguage.GROOVY, text)
        assertTrue(Triple(0, TokenKind.KEYWORD, "def") in spans, spans.toString())
        assertTrue(Triple(0, TokenKind.PROPERTY, "\$person.name") in spans, spans.toString())
        assertTrue(Triple(1, TokenKind.STRING, "'hi \$name'") in spans, spans.toString())
        assertTrue(spans.none { it.first == 1 && it.second == TokenKind.PROPERTY }, spans.toString())
        assertTrue(Triple(2, TokenKind.PROPERTY, "\$name") in spans, spans.toString())
        assertTrue(spans.none { it.first == 3 && it.second == TokenKind.PROPERTY }, spans.toString())
    }

    @Test
    fun groovySlashyDollarSlashyAndDivision() {
        val text = "def pattern = /ab+c\\/d/\ndef quotient = total / count / 2\n" +
            "def path = \$/temp/\$name/\$\nprintln pattern"
        val spans = spans(SyntaxLanguage.GROOVY, text)
        assertTrue(Triple(0, TokenKind.STRING, "/ab+c\\/d/") in spans, spans.toString())
        assertTrue(spans.none { it.first == 1 && it.second == TokenKind.STRING }, spans.toString())
        assertTrue(Triple(2, TokenKind.PROPERTY, "\$name") in spans, spans.toString())
        assertTrue(Triple(3, TokenKind.FUNCTION, "println") in spans, spans.toString())
    }

    @Test
    fun groovyMultilineTripleStringAndNumberSuffixes() {
        val text = "def text = \"\"\"\nhello\n\"\"\"\ndef price = 1.5G\ndef big = 10I\nprintln text"
        val spans = spans(SyntaxLanguage.GROOVY, text)
        assertTrue(Triple(1, TokenKind.STRING, "hello") in spans, spans.toString())
        assertTrue(Triple(3, TokenKind.NUMBER, "1.5G") in spans, spans.toString())
        assertTrue(Triple(4, TokenKind.NUMBER, "10I") in spans, spans.toString())
        assertTrue(Triple(5, TokenKind.FUNCTION, "println") in spans, spans.toString())
        assertTrue(FoldRange(0, 2) in folds(SyntaxLanguage.GROOVY, text), spans.toString())
    }

    @Test
    fun groovyTraitAndClosureFolds() {
        val text = "trait Greeter {\n  String greet()\n}\n" +
            "def names = [\"a\"].collect {\n  it.toUpperCase()\n}"
        val spans = spans(SyntaxLanguage.GROOVY, text)
        assertTrue(Triple(0, TokenKind.KEYWORD, "trait") in spans, spans.toString())
        val folds = folds(SyntaxLanguage.GROOVY, text)
        assertTrue(FoldRange(0, 2) in folds, folds.toString())
        assertTrue(FoldRange(3, 5) in folds, folds.toString())
    }

    @Test
    fun haskellGolden() {
        val text = "module Main where\n-- greeting\n" +
            "greet :: String -> String\n" +
            "greet name = \"hi \" ++ name\n" +
            "main = putStrLn (greet \"world\")"
        val spans = spans(SyntaxLanguage.HASKELL, text)
        assertTrue(Triple(0, TokenKind.KEYWORD, "module") in spans, spans.toString())
        assertTrue(Triple(0, TokenKind.KEYWORD, "where") in spans, spans.toString())
        assertTrue(Triple(1, TokenKind.COMMENT, "-- greeting") in spans, spans.toString())
        assertTrue(Triple(2, TokenKind.OPERATOR, "::") in spans, spans.toString())
        assertTrue(Triple(2, TokenKind.TYPE, "String") in spans, spans.toString())
        assertTrue(Triple(2, TokenKind.OPERATOR, "->") in spans, spans.toString())
        assertTrue(Triple(3, TokenKind.STRING, "\"hi \"") in spans, spans.toString())
        assertTrue(Triple(4, TokenKind.FUNCTION, "putStrLn") in spans, spans.toString())
    }

    @Test
    fun haskellPragmaAndNestedBlockComment() {
        val text = "{-# LANGUAGE OverloadedStrings #-}\n" +
            "{- outer {- inner -} still comment -}\nx = 1"
        val spans = spans(SyntaxLanguage.HASKELL, text)
        assertTrue(
            Triple(0, TokenKind.PREPROCESSOR, "{-# LANGUAGE OverloadedStrings #-}") in spans,
            spans.toString(),
        )
        assertEquals(
            listOf(Triple(1, TokenKind.COMMENT, "{- outer {- inner -} still comment -}")),
            spans.filter { it.second == TokenKind.COMMENT },
        )
        assertTrue(Triple(2, TokenKind.NUMBER, "1") in spans, spans.toString())
    }

    @Test
    fun haskellCharPrimeBacktickAndDashOperator() {
        val text = "initial = 'a'\nnewline = '\\n'\n" +
            "folded = foldl' (+) 0 [1, 2]\n" +
            "total = 10 `div` 3\narrow = a --> b\n-- comment\nx = 1"
        val spans = spans(SyntaxLanguage.HASKELL, text)
        assertTrue(Triple(0, TokenKind.STRING, "'a'") in spans, spans.toString())
        assertTrue(Triple(1, TokenKind.STRING, "'\\n'") in spans, spans.toString())
        assertTrue(Triple(2, TokenKind.FUNCTION, "foldl'") in spans, spans.toString())
        assertTrue(Triple(3, TokenKind.OPERATOR, "`div`") in spans, spans.toString())
        assertTrue(Triple(4, TokenKind.OPERATOR, "-->") in spans, spans.toString())
        assertTrue(spans.none { it.first == 4 && it.second == TokenKind.COMMENT }, spans.toString())
        assertTrue(Triple(5, TokenKind.COMMENT, "-- comment") in spans, spans.toString())
    }

    @Test
    fun haskellDataAndConstructors() {
        val text = "data Shape = Circle Double | Square Double\n" +
            "area (Circle r) = 3.14 * r * r\nresult = Just True"
        val spans = spans(SyntaxLanguage.HASKELL, text)
        assertTrue(Triple(0, TokenKind.KEYWORD, "data") in spans, spans.toString())
        assertTrue(Triple(0, TokenKind.TYPE, "Shape") in spans, spans.toString())
        assertTrue(Triple(0, TokenKind.TYPE, "Double") in spans, spans.toString())
        assertTrue(Triple(1, TokenKind.NUMBER, "3.14") in spans, spans.toString())
        assertTrue(Triple(2, TokenKind.CONSTANT, "Just") in spans, spans.toString())
        assertTrue(Triple(2, TokenKind.CONSTANT, "True") in spans, spans.toString())
    }

    @Test
    fun haskellFoldsIndentationAndBrackets() {
        val text = "main = do\n  putStrLn \"hi\"\n  print [1,\n         2]"
        val folds = folds(SyntaxLanguage.HASKELL, text)
        assertTrue(FoldRange(0, 3) in folds, folds.toString())
        assertTrue(FoldRange(2, 3) in folds, folds.toString())

        val where = "greet name = message\n  where\n    message = \"hi\""
        val whereFolds = folds(SyntaxLanguage.HASKELL, where)
        assertTrue(FoldRange(0, 2) in whereFolds, whereFolds.toString())
        assertTrue(FoldRange(1, 2) in whereFolds, whereFolds.toString())
    }

    @Test
    fun languageDetectionForNewLanguages() {
        assertEquals(SyntaxLanguage.LUA, SyntaxLanguage.detect("main.lua"))
        assertEquals(SyntaxLanguage.SCALA, SyntaxLanguage.detect("Main.scala"))
        assertEquals(SyntaxLanguage.SCALA, SyntaxLanguage.detect("build.sbt"))
        assertEquals(SyntaxLanguage.GROOVY, SyntaxLanguage.detect("build.gradle"))
        assertEquals(SyntaxLanguage.GROOVY, SyntaxLanguage.detect("Main.groovy"))
        assertEquals(SyntaxLanguage.HASKELL, SyntaxLanguage.detect("Main.hs"))
        assertEquals(SyntaxLanguage.HASKELL, SyntaxLanguage.detect("notes.lhs"))
        assertEquals(SyntaxLanguage.LUA, SyntaxLanguage.fromId("lua"))
        assertEquals(SyntaxLanguage.SCALA, SyntaxLanguage.fromId("scala"))
        assertEquals(SyntaxLanguage.GROOVY, SyntaxLanguage.fromId("groovy"))
        assertEquals(SyntaxLanguage.HASKELL, SyntaxLanguage.fromId("hs"))
    }

    @Test
    fun markdownFencesLexNewLanguages() {
        val spans = spans(
            SyntaxLanguage.MARKDOWN,
            "```lua\nlocal x = 1\n```\n```haskell\nmain = print 1\n```",
        )
        assertTrue(Triple(1, TokenKind.KEYWORD, "local") in spans, spans.toString())
        assertTrue(Triple(4, TokenKind.FUNCTION, "print") in spans, spans.toString())
    }
}

package io.github.rotalexdev.sweeteditor.syntax

import io.github.rotalexdev.sweeteditor.core.EditorDocument
import io.github.rotalexdev.sweeteditor.core.TokenKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Golden spans per language: kind + exact text slice, in order. */
class SyntaxGoldenTest {

    private fun golden(language: SyntaxLanguage, text: String): List<Pair<TokenKind, String>> {
        val lines = text.split("\n")
        return SyntaxHighlighter.of(language).highlight(text, language)
            .map { it.kind to lines[it.line].substring(it.start, it.end) }
    }

    @Test
    fun kotlinGolden() {
        val spans = golden(
            SyntaxLanguage.KOTLIN,
            """
            package demo
            // comment
            @Deprecated("x")
            fun greet(name: String): String {
                val count = 42
                return "Hi ${'$'}name and ${'$'}{count + 1}"
            }
            """.trimIndent(),
        )
        assertTrue(TokenKind.KEYWORD to "package" in spans, spans.toString())
        assertTrue(TokenKind.COMMENT to "// comment" in spans, spans.toString())
        assertTrue(TokenKind.ANNOTATION to "@Deprecated" in spans, spans.toString())
        assertTrue(TokenKind.FUNCTION to "greet" in spans, spans.toString())
        assertTrue(TokenKind.PARAMETER to "name" in spans, spans.toString())
        assertTrue(TokenKind.VARIABLE to "count" in spans, spans.toString())
        assertTrue(TokenKind.TYPE to "String" in spans, spans.toString())
        assertTrue(TokenKind.NUMBER to "42" in spans, spans.toString())
        assertTrue(spans.any { it.first == TokenKind.STRING && it.second.contains("Hi") }, spans.toString())
        assertTrue(TokenKind.PROPERTY to "${'$'}name" in spans, spans.toString())
    }

    @Test
    fun multilineParameterLists() {
        // Continuation lines classify like the declarer's line, in
        // both lexer families; a call inside a default value and a
        // plain call argument stay variables.
        val kotlin = golden(
            SyntaxLanguage.KOTLIN,
            """
            fun greet(
                name: String,
                count: Int = compute(seed),
                val label: String,
            ): String {
                return render(name)
            }
            class User(
                val id: Int,
                name: String,
            )
            """.trimIndent(),
        )
        assertTrue(TokenKind.PARAMETER to "name" in kotlin, kotlin.toString())
        assertTrue(TokenKind.PARAMETER to "count" in kotlin, kotlin.toString())
        assertTrue(TokenKind.PARAMETER to "label" in kotlin, kotlin.toString())
        assertTrue(TokenKind.PARAMETER to "id" in kotlin, kotlin.toString())
        assertTrue(TokenKind.VARIABLE to "seed" in kotlin, kotlin.toString())
        assertTrue(TokenKind.PARAMETER to "seed" !in kotlin, kotlin.toString())

        val python = golden(
            SyntaxLanguage.PYTHON,
            "def greet(\n    name,\n    count=3,\n):\n    return render(name)\n",
        )
        assertTrue(TokenKind.PARAMETER to "name" in python, python.toString())
        assertTrue(TokenKind.PARAMETER to "count" in python, python.toString())

        val rust = golden(
            SyntaxLanguage.RUST,
            "fn greet(\n    name: &str,\n    count: i32,\n) -> i32 {\n    count\n}\n",
        )
        assertTrue(TokenKind.PARAMETER to "name" in rust, rust.toString())
        assertTrue(TokenKind.PARAMETER to "count" in rust, rust.toString())

        // No declarer, no parameter claim: multi-line call arguments
        // are variables on every line.
        val call = golden(
            SyntaxLanguage.KOTLIN,
            "val total = compute(\n    seed,\n    other,\n)\n",
        )
        assertTrue(TokenKind.PARAMETER to "seed" !in call, call.toString())
        assertTrue(TokenKind.VARIABLE to "seed" in call, call.toString())
        assertTrue(TokenKind.VARIABLE to "other" in call, call.toString())
    }

    @Test
    fun kotlinNestedBlockCommentAndRawString() {
        val spans = golden(
            SyntaxLanguage.KOTLIN,
            "/* outer /* inner */ still comment */\nval raw = \"\"\"a \"quoted\" b\"\"\"",
        )
        assertEquals(
            listOf(TokenKind.COMMENT to "/* outer /* inner */ still comment */"),
            spans.filter { it.first == TokenKind.COMMENT },
        )
        assertTrue(spans.any { it.first == TokenKind.STRING && it.second.startsWith("\"\"\"") })
    }

    @Test
    fun javaGolden() {
        val spans = golden(
            SyntaxLanguage.JAVA,
            "public class Main { public static void main(String[] args) { int x = 0xFF; } }",
        )
        assertTrue(TokenKind.KEYWORD to "public" in spans, spans.toString())
        assertTrue(TokenKind.TYPE to "Main" in spans, spans.toString())
        assertTrue(TokenKind.FUNCTION to "main" in spans, spans.toString())
        assertTrue(TokenKind.NUMBER to "0xFF" in spans, spans.toString())
    }

    @Test
    fun cppGolden() {
        val spans = golden(
            SyntaxLanguage.CPP,
            "#include <vector>\nstd::vector<int> v; auto s = R\"(raw \"text\")\"; auto p = nullptr;",
        )
        assertTrue(spans.any { it.first == TokenKind.PREPROCESSOR }, spans.toString())
        assertTrue(TokenKind.KEYWORD to "auto" in spans, spans.toString())
        assertTrue(TokenKind.CONSTANT to "nullptr" in spans, spans.toString())
        assertTrue(spans.any { it.first == TokenKind.STRING && it.second.contains("raw") }, spans.toString())
    }

    @Test
    fun cGolden() {
        val spans = golden(SyntaxLanguage.C, "static unsigned long n = 10UL; if (n == NULL) return;")
        assertTrue(TokenKind.KEYWORD to "static" in spans, spans.toString())
        assertTrue(TokenKind.TYPE to "unsigned" in spans, spans.toString())
        assertTrue(TokenKind.CONSTANT to "NULL" in spans, spans.toString())
    }

    @Test
    fun xmlGolden() {
        val spans = golden(
            SyntaxLanguage.XML,
            "<LinearLayout android:id=\"@+id/root\" android:layout_width=\"match_parent\">\n" +
                "    <!-- hi --><TextView android:text=\"x\">&amp;</TextView>\n</LinearLayout>",
        )
        assertTrue(TokenKind.TAG to "LinearLayout" in spans, spans.toString())
        assertTrue(TokenKind.ATTRIBUTE to "android:id" in spans, spans.toString())
        assertTrue(TokenKind.STRING to "\"@+id/root\"" in spans, spans.toString())
        assertTrue(TokenKind.COMMENT to "<!-- hi -->" in spans, spans.toString())
        assertTrue(TokenKind.CONSTANT to "&amp;" in spans, spans.toString())
    }

    @Test
    fun htmlGolden() {
        val spans = golden(SyntaxLanguage.HTML, "<div class=\"card\" data-count=3>Hi</div>")
        assertTrue(TokenKind.TAG to "div" in spans, spans.toString())
        assertTrue(TokenKind.ATTRIBUTE to "class" in spans, spans.toString())
        assertTrue(TokenKind.STRING to "\"card\"" in spans, spans.toString())
    }

    @Test
    fun jsonGolden() {
        val spans = golden(SyntaxLanguage.JSON, "{\"name\": \"sweet\", \"count\": 3, \"ok\": true, \"x\": null}")
        assertTrue(TokenKind.PROPERTY to "\"name\"" in spans, spans.toString())
        assertTrue(TokenKind.STRING to "\"sweet\"" in spans, spans.toString())
        assertTrue(TokenKind.NUMBER to "3" in spans, spans.toString())
        assertTrue(TokenKind.CONSTANT to "true" in spans, spans.toString())
        assertTrue(TokenKind.CONSTANT to "null" in spans, spans.toString())
    }

    @Test
    fun cssGolden() {
        val spans = golden(
            SyntaxLanguage.CSS,
            "@media (min-width: 600px) { .card { color: #fff; margin: 1.5rem; background: var(--bg); } }",
        )
        assertTrue(TokenKind.PREPROCESSOR to "@media" in spans, spans.toString())
        assertTrue(TokenKind.TAG to ".card" in spans, spans.toString())
        assertTrue(TokenKind.PROPERTY to "color" in spans, spans.toString())
        assertTrue(TokenKind.CONSTANT to "#fff" in spans, spans.toString())
        assertTrue(TokenKind.NUMBER to "1.5rem" in spans, spans.toString())
        assertTrue(TokenKind.FUNCTION to "var" in spans, spans.toString())
    }

    @Test
    fun markdownGolden() {
        val spans = golden(
            SyntaxLanguage.MARKDOWN,
            "# Title\n\n- item with **bold** and `code` and [link](https://example.com)\n\n```kotlin\nval x = 1\n```",
        )
        assertTrue(spans.any { it.first == TokenKind.KEYWORD && it.second == "# Title" }, spans.toString())
        assertTrue(TokenKind.CONSTANT to "**bold**" in spans, spans.toString())
        assertTrue(TokenKind.STRING to "`code`" in spans, spans.toString())
        assertTrue(TokenKind.FUNCTION to "[link]" in spans, spans.toString())
        assertTrue(TokenKind.TYPE to "kotlin" in spans, spans.toString())
        // Fence body lexes as embedded Kotlin, not a plain string.
        assertTrue(TokenKind.KEYWORD to "val" in spans, spans.toString())
        assertTrue(TokenKind.NUMBER to "1" in spans, spans.toString())
    }

    @Test
    fun javascriptGolden() {
        val spans = golden(
            SyntaxLanguage.JAVASCRIPT,
            "const re = /ab+c/gi; async function load(id) { return await fetch(`/u/${'$'}{id}`); }",
        )
        assertTrue(TokenKind.KEYWORD to "const" in spans, spans.toString())
        assertTrue(TokenKind.KEYWORD to "async" in spans, spans.toString())
        assertTrue(TokenKind.FUNCTION to "load" in spans, spans.toString())
        assertTrue(spans.any { it.first == TokenKind.STRING && it.second == "/ab+c/gi" }, spans.toString())
    }

    @Test
    fun typescriptGolden() {
        val spans = golden(
            SyntaxLanguage.TYPESCRIPT,
            "interface User { readonly name: string; age?: number } const u: User = load();",
        )
        assertTrue(TokenKind.KEYWORD to "interface" in spans, spans.toString())
        assertTrue(TokenKind.KEYWORD to "readonly" in spans, spans.toString())
        assertTrue(TokenKind.TYPE to "string" in spans, spans.toString())
        assertTrue(TokenKind.TYPE to "User" in spans, spans.toString())
    }

    @Test
    fun pythonGolden() {
        val spans = golden(
            SyntaxLanguage.PYTHON,
            "@dataclass\nclass User:\n    name: str = \"x\"  # who\n" +
                "    def greet(self): return f\"hi {self.name}\" if self.name else None",
        )
        assertTrue(TokenKind.ANNOTATION to "@dataclass" in spans, spans.toString())
        assertTrue(TokenKind.KEYWORD to "class" in spans, spans.toString())
        assertTrue(TokenKind.TYPE to "str" in spans, spans.toString())
        assertTrue(TokenKind.COMMENT to "# who" in spans, spans.toString())
        assertTrue(TokenKind.FUNCTION to "greet" in spans, spans.toString())
        assertTrue(TokenKind.CONSTANT to "None" in spans, spans.toString())
    }

    @Test
    fun rustGolden() {
        val spans = golden(
            SyntaxLanguage.RUST,
            "fn main() { let mut v: Vec<i32> = vec![1, 2]; let s = r#\"raw \"text\"#; println!(\"{}\", v.len()); }",
        )
        assertTrue(TokenKind.KEYWORD to "fn" in spans, spans.toString())
        assertTrue(TokenKind.KEYWORD to "mut" in spans, spans.toString())
        assertTrue(TokenKind.TYPE to "Vec" in spans, spans.toString())
        assertTrue(TokenKind.TYPE to "i32" in spans, spans.toString())
        assertTrue(TokenKind.FUNCTION to "vec" in spans, spans.toString())
        assertTrue(TokenKind.FUNCTION to "println" in spans, spans.toString())
        assertTrue(
            spans.any { it.first == TokenKind.STRING && it.second.contains("raw") },
            spans.toString(),
        )
    }

    @Test
    fun goGolden() {
        val spans = golden(
            SyntaxLanguage.GO,
            "package main\nfunc main() { var count int = 3; if count > 0 { println(`raw`) } }",
        )
        assertTrue(TokenKind.KEYWORD to "package" in spans, spans.toString())
        assertTrue(TokenKind.KEYWORD to "func" in spans, spans.toString())
        assertTrue(TokenKind.TYPE to "int" in spans, spans.toString())
        assertTrue(TokenKind.NUMBER to "3" in spans, spans.toString())
        assertTrue(spans.any { it.first == TokenKind.STRING && it.second == "`raw`" }, spans.toString())
    }

    @Test
    fun shellGolden() {
        val spans = golden(
            SyntaxLanguage.SHELL,
            "#!/bin/bash\nname=\"world\"\nif [ -n \"\$name\" ]; then echo \"hello ${'$'}{name}\"; fi # done",
        )
        assertTrue(TokenKind.COMMENT to "#!/bin/bash" in spans, spans.toString())
        assertTrue(TokenKind.KEYWORD to "if" in spans, spans.toString())
        assertTrue(TokenKind.KEYWORD to "echo" in spans, spans.toString())
        assertTrue(TokenKind.PROPERTY to "\$name" in spans, spans.toString())
        assertTrue(TokenKind.PROPERTY to "${'$'}{name}" in spans, spans.toString())
    }

    @Test
    fun yamlGolden() {
        val spans = golden(
            SyntaxLanguage.YAML,
            "name: sweeteditor\ncount: 3\nenabled: true\n" +
                "script: |\n  echo hello\n  echo bye\ntags: [kotlin, compose] # note",
        )
        assertTrue(TokenKind.PROPERTY to "name" in spans, spans.toString())
        assertTrue(TokenKind.NUMBER to "3" in spans, spans.toString())
        assertTrue(TokenKind.CONSTANT to "true" in spans, spans.toString())
        assertTrue(
            spans.any { it.first == TokenKind.STRING && it.second.contains("echo hello") },
            spans.toString(),
        )
        assertTrue(TokenKind.COMMENT to "# note" in spans, spans.toString())
    }

    @Test
    fun sqlGolden() {
        val spans = golden(
            SyntaxLanguage.SQL,
            "SELECT id, name FROM users WHERE age > 18 -- adults\nORDER BY name LIMIT 10;",
        )
        assertTrue(TokenKind.KEYWORD to "SELECT" in spans, spans.toString())
        assertTrue(TokenKind.KEYWORD to "FROM" in spans, spans.toString())
        assertTrue(TokenKind.NUMBER to "18" in spans, spans.toString())
        assertTrue(TokenKind.COMMENT to "-- adults" in spans, spans.toString())
    }

    @Test
    fun languageDetectionAndUnknown() {
        assertEquals(SyntaxLanguage.KOTLIN, SyntaxLanguage.detect("Main.kt"))
        assertEquals(SyntaxLanguage.XML, SyntaxLanguage.detect("layout/main.xml"))
        assertEquals(SyntaxLanguage.CPP, SyntaxLanguage.fromId("c++"))
        assertEquals(SyntaxLanguage.JAVASCRIPT, SyntaxLanguage.detect("app/main.jsx"))
        assertEquals(SyntaxLanguage.TYPESCRIPT, SyntaxLanguage.fromId("ts"))
        assertEquals(SyntaxLanguage.PYTHON, SyntaxLanguage.detect("tool.py"))
        assertEquals(SyntaxLanguage.RUST, SyntaxLanguage.fromId("rs"))
        assertEquals(SyntaxLanguage.YAML, SyntaxLanguage.detect("ci.yml"))
        assertEquals(null, SyntaxLanguage.detect("notes.txt"))
        // Unknown language: plain, never guessed.
        assertTrue(SyntaxHighlighter.of(SyntaxLanguage.KOTLIN).highlight(
            EditorDocument("fun x() {}", languageId = "brainfuck"),
        ).isNotEmpty()) // default language applies
        assertTrue(syntaxHighlighter { }.highlight(
            EditorDocument("fun x() {}", languageId = "brainfuck"),
        ).isEmpty())
    }

    @Test
    fun themePresetsAndDsl() {
        assertTrue(SyntaxTheme.Dark.color(TokenKind.KEYWORD) != SyntaxTheme.Light.color(TokenKind.KEYWORD))
        val custom = syntaxTheme(SyntaxTheme.Light) { color(TokenKind.KEYWORD, 0xFF000001.toInt()) }
        assertEquals(0xFF000001.toInt(), custom.color(TokenKind.KEYWORD))
        assertEquals(SyntaxTheme.Light.color(TokenKind.STRING), custom.color(TokenKind.STRING))
    }
}

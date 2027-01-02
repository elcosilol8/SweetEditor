package io.github.rotalexdev.sweeteditor.syntax

import io.github.rotalexdev.sweeteditor.core.EditorDocument
import io.github.rotalexdev.sweeteditor.core.SymbolKind
import io.github.rotalexdev.sweeteditor.core.flattenOutline
import io.github.rotalexdev.sweeteditor.core.stickySymbols
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SyntaxOutlineTest {

    private fun symbols(text: String, language: SyntaxLanguage) =
        SyntaxOutlineProvider(language).symbols(text, language)

    @Test
    fun kotlinTreeNestsAndIgnoresCommentsAndStrings() {
        val tree = symbols(
            """
            // class Fake { fun nope() {} }
            data class User(val name: String) {
                val greeting: String = "class AlsoFake"
                fun greet(): String {
                    val local = 1
                    return greeting
                }
            }
            object Registry {
                fun register(user: User) {}
            }
            fun main() {
                println("hi")
            }
            """.trimIndent(),
            SyntaxLanguage.KOTLIN,
        )
        assertEquals(listOf("User", "Registry", "main"), tree.map { it.name })
        val user = tree[0]
        assertEquals(SymbolKind.CLASS, user.kind)
        assertEquals(listOf("greeting", "greet"), user.children.map { it.name })
        assertEquals(SymbolKind.PROPERTY, user.children[0].kind)
        assertEquals(SymbolKind.METHOD, user.children[1].kind)
        // Local val inside greet is not a symbol.
        assertTrue(tree.flattenOutline().none { it.name == "local" })
        assertTrue(tree.flattenOutline().none { it.name.contains("Fake") })
        // Body ranges come from folding: User spans its braces.
        assertEquals(1, user.line)
        assertEquals(7, user.endLine)
        assertEquals(listOf("register"), tree[1].children.map { it.name })
    }

    @Test
    fun stickyChainFromRealOutline() {
        val tree = symbols(
            """
            class Outer {
                fun inner() {
                    val x = 1
                    val y = 2
                }
            }
            """.trimIndent(),
            SyntaxLanguage.KOTLIN,
        )
        assertEquals(
            listOf("Outer", "inner"),
            tree.stickySymbols(firstVisibleLine = 3).map { it.name },
        )
        assertEquals(
            listOf("Outer"),
            tree.stickySymbols(firstVisibleLine = 1).map { it.name },
        )
    }

    @Test
    fun pythonIndentTree() {
        val tree = symbols(
            """
            MAX_SIZE = 10
            class Greeter:
                def greet(self):
                    return "hi"
                def shout(self):
                    return "HI"
            def main():
                pass
            """.trimIndent(),
            SyntaxLanguage.PYTHON,
        )
        assertEquals(listOf("MAX_SIZE", "Greeter", "main"), tree.map { it.name })
        assertEquals(listOf("greet", "shout"), tree[1].children.map { it.name })
        assertEquals(SymbolKind.METHOD, tree[1].children[0].kind)
    }

    @Test
    fun typescriptAndRustAndGo() {
        val ts = symbols(
            """
            export interface Shape { area(): number }
            export class Circle implements Shape {
                constructor(private r: number) {}
                area(): number { return 3; }
            }
            export const make = (r: number) => new Circle(r);
            """.trimIndent(),
            SyntaxLanguage.TYPESCRIPT,
        )
        assertEquals(listOf("Shape", "Circle", "make"), ts.map { it.name })
        assertEquals(
            listOf("constructor", "area"),
            ts[1].children.map { it.name },
        )

        val rust = symbols(
            """
            pub struct Point { x: i32 }
            impl Point {
                pub fn new() -> Self { todo!() }
            }
            fn main() {}
            """.trimIndent(),
            SyntaxLanguage.RUST,
        )
        assertEquals(listOf("Point", "Point", "main"), rust.map { it.name })
        assertEquals("impl", rust[1].detail)
        assertEquals(listOf("new"), rust[1].children.map { it.name })

        val go = symbols(
            """
            package main
            type Server struct { port int }
            func (s *Server) Start() {}
            func main() {}
            """.trimIndent(),
            SyntaxLanguage.GO,
        )
        assertEquals(listOf("Server", "Start", "main"), go.map { it.name })
        assertEquals("Server", go[1].detail)
        assertEquals(SymbolKind.METHOD, go[1].kind)
    }

    @Test
    fun markdownHeadingsSkipFences() {
        val tree = symbols(
            """
            # Title
            intro
            ## Section
            ```kotlin
            # not a heading
            ```
            ### Deep
            ## Other
            """.trimIndent(),
            SyntaxLanguage.MARKDOWN,
        )
        assertEquals(listOf("Title"), tree.map { it.name })
        assertEquals(listOf("Section", "Other"), tree[0].children.map { it.name })
        assertEquals(listOf("Deep"), tree[0].children[0].children.map { it.name })
    }

    @Test
    fun dataFormatsOutline() {
        val json = symbols(
            """
            {
              "name": "sweet",
              "deps": {
                "core": "1.0"
              }
            }
            """.trimIndent(),
            SyntaxLanguage.JSON,
        )
        assertEquals(listOf("name", "deps"), json.map { it.name })
        assertEquals(listOf("core"), json[1].children.map { it.name })

        val yaml = symbols(
            """
            server:
              host: localhost
              port: 8080
            logging:
              level: debug
            """.trimIndent(),
            SyntaxLanguage.YAML,
        )
        assertEquals(listOf("server", "logging"), yaml.map { it.name })
        assertEquals(listOf("host", "port"), yaml[0].children.map { it.name })

        val toml = symbols(
            """
            title = "x"
            [server]
            host = "localhost"
            """.trimIndent(),
            SyntaxLanguage.TOML,
        )
        assertEquals(listOf("title", "server"), toml.map { it.name })
        assertEquals(listOf("host"), toml[1].children.map { it.name })
    }

    @Test
    fun markupCssSqlShell() {
        val html = symbols(
            """
            <html>
              <body>
                <div id="app" class="root">
                  <span>hi</span>
                </div>
              </body>
            </html>
            """.trimIndent(),
            SyntaxLanguage.HTML,
        )
        assertEquals(listOf("html"), html.map { it.name })
        val div = html[0].children[0].children[0]
        assertEquals("div", div.name)
        assertEquals("#app", div.detail)
        assertEquals(listOf("span"), div.children.map { it.name })

        val css = symbols(
            """
            .card {
              color: red;
            }
            @media (min-width: 600px) {
              .card { color: blue; }
            }
            """.trimIndent(),
            SyntaxLanguage.CSS,
        )
        assertEquals(".card", css[0].name)
        assertEquals(listOf(".card"), css[1].children.map { it.name })

        val sql = symbols(
            "CREATE TABLE users (id INT);\nCREATE VIEW active AS SELECT 1;",
            SyntaxLanguage.SQL,
        )
        assertEquals(listOf("users", "active"), sql.map { it.name })

        val shell = symbols(
            """
            build() {
              echo building
            }
            function deploy {
              echo deploying
            }
            """.trimIndent(),
            SyntaxLanguage.SHELL,
        )
        assertEquals(listOf("build", "deploy"), shell.map { it.name })
    }

    @Test
    fun unknownLanguageIsEmptyNeverGuessed() {
        val provider = SyntaxOutlineProvider()
        assertTrue(provider.symbols(EditorDocument("class Foo {}", null)).isEmpty())
        assertTrue(provider.symbols(EditorDocument("class Foo {}", "cobol")).isEmpty())
    }

    @Test
    fun highlighterOutlineProviderSharesDefaultLanguage() {
        val highlighter = syntaxHighlighter { language(SyntaxLanguage.KOTLIN) }
        val tree = highlighter.outlineProvider()
            .symbols(EditorDocument("class Foo {\n}\n", null))
        assertEquals(listOf("Foo"), tree.map { it.name })
    }
}

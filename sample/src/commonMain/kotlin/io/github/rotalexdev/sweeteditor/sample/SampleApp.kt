package io.github.rotalexdev.sweeteditor.sample

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.rotalexdev.sweeteditor.compose.SweetEditorTheme
import io.github.rotalexdev.sweeteditor.compose.SweetEditorOutline
import io.github.rotalexdev.sweeteditor.compose.EditorContextMenuItem
import io.github.rotalexdev.sweeteditor.compose.SweetEditorView
import io.github.rotalexdev.sweeteditor.core.CodeLens
import io.github.rotalexdev.sweeteditor.core.CompletionContext
import io.github.rotalexdev.sweeteditor.core.CompletionItem
import io.github.rotalexdev.sweeteditor.core.CompletionKind
import io.github.rotalexdev.sweeteditor.core.CompletionProvider
import io.github.rotalexdev.sweeteditor.core.CompletionTextEdit
import io.github.rotalexdev.sweeteditor.core.EditorBuiltinCommand
import io.github.rotalexdev.sweeteditor.core.KeyChord
import io.github.rotalexdev.sweeteditor.core.Selection
import io.github.rotalexdev.sweeteditor.core.editorKeymap
import io.github.rotalexdev.sweeteditor.core.Diagnostic
import io.github.rotalexdev.sweeteditor.core.DiagnosticSeverity
import io.github.rotalexdev.sweeteditor.core.EditorDecorations
import io.github.rotalexdev.sweeteditor.core.EditorDocument
import io.github.rotalexdev.sweeteditor.core.EditorLink
import io.github.rotalexdev.sweeteditor.core.GhostText
import io.github.rotalexdev.sweeteditor.core.GutterIcon
import io.github.rotalexdev.sweeteditor.core.InlayHint
import io.github.rotalexdev.sweeteditor.core.SweetEditorState
import io.github.rotalexdev.sweeteditor.syntax.SyntaxLanguage
import io.github.rotalexdev.sweeteditor.syntax.foldProvider
import io.github.rotalexdev.sweeteditor.syntax.documentHighlightProvider
import io.github.rotalexdev.sweeteditor.syntax.outlineProvider
import io.github.rotalexdev.sweeteditor.syntax.structureProvider
import io.github.rotalexdev.sweeteditor.syntax.syntaxHighlighter
import io.github.rotalexdev.sweeteditor.textmate.TextMateGrammar
import io.github.rotalexdev.sweeteditor.textmate.TextMateHighlighter

private val sampleCode = """
    package demo

    // SweetEditor sample: type "pr" or "fu" for completion
    fun greet(name: String): String {
        val message = "Hello, " + name
        println(message)
        return message
    }

    fun main() {
        val result = greet("SweetEditor")
        println(result)
    }
""".trimIndent()

/**
 * Example host completion provider: keywords, a function and a snippet.
 * Returning nothing for an empty prefix keeps the popup closed until
 * the user actually types (or a trigger char arrives).
 */
private object SampleCompletionProvider : CompletionProvider {
    override val enabled: Boolean = true
    override val triggerChars: Set<Char> = setOf('.')

    private val items = listOf(
        CompletionItem("println", detail = "(Any?) -> Unit", kind = CompletionKind.FUNCTION),
        CompletionItem("private", kind = CompletionKind.KEYWORD),
        CompletionItem("package", kind = CompletionKind.KEYWORD),
        CompletionItem("public", kind = CompletionKind.KEYWORD),
        CompletionItem("val", kind = CompletionKind.KEYWORD),
        CompletionItem("var", kind = CompletionKind.KEYWORD),
        CompletionItem(
            label = "fun",
            insertText = "fun ${'$'}{1:name}() {\n    ${'$'}0\n}",
            detail = "function snippet",
            kind = CompletionKind.SNIPPET,
            snippet = true,
        ),
        CompletionItem("String", kind = CompletionKind.CLASS),
        CompletionItem("length", detail = "Int", kind = CompletionKind.PROPERTY),
    )

    override fun complete(context: CompletionContext): List<CompletionItem> {
        if (context.prefix.isEmpty() && context.triggerChar == null) return emptyList()
        // println demonstrates LSP textEdit: replace the typed
        // prefix with a snippet call, matched by filterText.
        val cursor = context.cursor
        val printlnEdit = CompletionItem(
            label = "println(...)",
            detail = "(Any?) -> Unit",
            kind = CompletionKind.FUNCTION,
            snippet = true,
            filterText = "println",
            textEdit = CompletionTextEdit(
                Selection(
                    cursor.line, cursor.col - context.prefix.length,
                    cursor.line, cursor.col,
                ),
                "println(${ '$' }1)",
            ),
        )
        return (listOf(printlnEdit) + items.drop(1))
            .filter {
                (it.filterText ?: it.label).startsWith(context.prefix, ignoreCase = true)
            }
    }
}

private val sampleDocuments: Map<SyntaxLanguage, String> = mapOf(
    SyntaxLanguage.KOTLIN to sampleCode,
    SyntaxLanguage.XML to """
        <LinearLayout xmlns:android="http://schemas.android.com/apk/res/android"
            android:layout_width="match_parent"
            android:layout_height="wrap_content">
            <!-- greeting -->
            <TextView android:id="@+id/title" android:text="Hello &amp; welcome" />
        </LinearLayout>
    """.trimIndent(),
    SyntaxLanguage.JSON to """
        {
          "name": "sweeteditor",
          "version": 1,
          "languages": ["kotlin", "xml", "json"],
          "incremental": true,
          "limit": null
        }
    """.trimIndent(),
    SyntaxLanguage.MARKDOWN to """
        # SweetEditor

        Real **syntax highlighting** with `incremental` lexers and a
        [link](https://github.com/elcosilol8/SweetEditor).

        - Kotlin, Java, C, C++
        - XML, HTML, JSON, CSS, Markdown, JS/TS, Python, Rust, Go, Shell, YAML, SQL

        ```kotlin
        val highlighter = syntaxHighlighter { language(SyntaxLanguage.KOTLIN) }
        ```
    """.trimIndent(),
    SyntaxLanguage.CSS to """
        /* card */
        .card { color: #0a1128; margin: 1.5rem; background: var(--surface); }
        @media (min-width: 600px) { .card { padding: 24px; } }
    """.trimIndent(),
    SyntaxLanguage.HTML to """
        <!doctype html>
        <html>
          <head><style>.card { color: #0a1128; margin: 1.5rem; }</style></head>
          <body>
            <div class="card">SweetEditor</div>
            <script type="module">
              const total = [1, 2, 3].map(x => x * 2);
              console.log(`total: ${'$'}{total.length}`);
            </script>
          </body>
        </html>
    """.trimIndent(),
    SyntaxLanguage.JAVASCRIPT to """
        // incremental lexers, embedded too
        export async function load(id) {
          const response = await fetch(`/users/${'$'}{id}`);
          return response.json();
        }
    """.trimIndent(),
    SyntaxLanguage.PYTHON to """
        from dataclasses import dataclass

        @dataclass
        class User:
            name: str

            def greet(self) -> str:
                return f"hello {self.name}"
    """.trimIndent(),
    SyntaxLanguage.RUST to """
        fn main() {
            let mut values: Vec<i32> = vec![1, 2, 3];
            values.push(4);
            println!("count: {}", values.len());
        }
    """.trimIndent(),
    SyntaxLanguage.YAML to """
        name: sweeteditor
        targets: [android, jvm, ios, js, wasm]
        script: |
          echo embedded highlighting
          echo yaml block scalar
        enabled: true
    """.trimIndent(),
    SyntaxLanguage.CPP to """
        #include <vector>
        // core session
        std::vector<int> values;
        auto text = R"(raw "quoted" text)";
        auto ptr = nullptr;
    """.trimIndent(),
    SyntaxLanguage.SHELL to """
        #!/usr/bin/env bash
        name="sweeteditor"
        cat <<EOF
        hello ${'$'}name
        EOF
        if [ -n "${'$'}name" ]; then
          echo "ready"
        fi
    """.trimIndent(),
    SyntaxLanguage.PHP to """
        <?php
        function greet(string ${'$'}name): string {
            return <<<TXT
            hello ${'$'}name
            TXT;
        }
        echo greet("sweet");
    """.trimIndent(),
    SyntaxLanguage.RUBY to """
        class Greeter
          def greet(name)
            <<~TEXT
              hello #{name}
            TEXT
          end
        end
    """.trimIndent(),
    SyntaxLanguage.TOML to """
        [package]
        name = "sweeteditor"
        version = "0.1.0"
        targets = ["android", "jvm", "ios"]
        [dependencies]
        kotlin = "2.5.0"
    """.trimIndent(),
    SyntaxLanguage.SWIFT to """
        struct Greeter {
            func greet(name: String) -> String {
                "hello \\(name)"
            }
        }
    """.trimIndent(),
    SyntaxLanguage.DART to """
        class Greeter {
          String greet(String name) => 'hello ${'$'}name';
        }
    """.trimIndent(),
    SyntaxLanguage.LUA to """
        -- long comment and long string
        local Greeter = {}
        function Greeter.greet(name)
          return [[hello ]] .. name
        end
        print(Greeter.greet("world"))
    """.trimIndent(),
    SyntaxLanguage.SCALA to """
        object Greeter {
          def greet(name: String): String =
            s"hello ${'$'}name"
        }
    """.trimIndent(),
    SyntaxLanguage.GROOVY to """
        class Greeter {
          String greet(String name) {
            return "hello ${'$'}name"
          }
        }
    """.trimIndent(),
    SyntaxLanguage.HASKELL to """
        module Main where

        greet :: String -> String
        greet name = "hello " ++ name

        main = putStrLn (greet "world")
    """.trimIndent(),
)

/**
 * Own mini TextMate grammar embedded as JSON, proving the
 * :sweeteditor-textmate path: the host supplies the grammar (and its
 * license), the module bundles none. Written for this sample.
 */
private val sampleTextMateGrammarJson = """
{
  "name": "SweetScript",
  "scopeName": "source.sweetscript",
  "patterns": [
    { "match": "//.*$", "name": "comment.line.double-slash.sweetscript" },
    {
      "name": "string.quoted.double.sweetscript",
      "begin": "\"",
      "end": "\"",
      "patterns": [
        { "match": "\\\\.", "name": "constant.character.escape.sweetscript" }
      ]
    },
    {
      "match": "\\b(fun)\\s+([A-Za-z_]\\w*)",
      "captures": {
        "1": { "name": "keyword.control.sweetscript" },
        "2": { "name": "entity.name.function.sweetscript" }
      }
    },
    { "match": "\\b(val|return|if|else)\\b", "name": "keyword.control.sweetscript" },
    { "match": "\\b\\d+(\\.\\d+)?\\b", "name": "constant.numeric.sweetscript" }
  ]
}
""".trimIndent()

private val sampleTextMateDocument = """
    // Highlighted by a TextMate grammar loaded from JSON
    fun greet(name) {
        val message = "hello \"sweet\""
        return message
    }
""".trimIndent()

private val darkTheme = SweetEditorTheme()

private val lightTheme = SweetEditorTheme(
    background = Color(0xFFF8F9FA),
    foreground = Color(0xFF0A1128),
    keyword = Color(0xFF9A6B00),
    string = Color(0xFF067A5B),
    number = Color(0xFF0369A1),
    comment = Color(0xFF5B6770),
    type = Color(0xFF0369A1),
    gutter = Color(0xFF5B6770),
    selection = Color(0x334CC9F0),
    cursor = Color(0xFF9A6B00),
    function = Color(0xFF1D4ED8),
    property = Color(0xFF0369A1),
    annotation = Color(0xFF9A6B00),
    operator = Color(0xFF0E7490),
    punctuation = Color(0xFF5B6770),
    tag = Color(0xFFBE123C),
    attribute = Color(0xFF9A6B00),
    constant = Color(0xFFC2410C),
    preprocessor = Color(0xFF7C3AED),
)

/**
 * Sample editor used on every target. It exists to prove the public API
 * composes the way a host app would use it: state hoisted by the caller,
 * decorations as immutable values, completion through a provider,
 * search over the snapshot, theme as a plain value.
 *
 * Decorations set below (diagnostics, inlay hints, ghost text, code
 * lens, links) are forwarded to the compiled core by the view and
 * render through its render model; `state.options` is applied too.
 * Ctrl/Cmd+F opens the core-backed find/replace bar.
 *
 * Entry points on every target: desktop JVM `main` in jvmMain
 * (`./gradlew :sample:run`), Android `MainActivity` in the separate
 * `:sample-android` application module, iOS `MainViewController()` in
 * iosMain for a host app to present, and web `main` in webMain
 * (`ComposeViewport`, shared by JS and Wasm; build
 * `:sample:jsBrowserDistribution` / `:sample:wasmJsBrowserDistribution`
 * and serve over HTTP). CI compile-verifies all of them and assembles
 * the Android APKs.
 * The chrome uses Foundation primitives even though Material 3 is a
 * sample dependency; swapping in Material 3 components is pending.
 */
@Composable
public fun SampleApp(modifier: Modifier = Modifier) {
    var language by remember { mutableStateOf(SyntaxLanguage.KOTLIN) }
    // Real highlighting from :sweeteditor-syntax (incremental lexers,
    // spans fed to the compiled core by the view).
    val highlighter = remember {
        syntaxHighlighter { language(SyntaxLanguage.KOTLIN) }
    }
    val syntaxProvider = remember { highlighter.provider() }
    // Folding from the same lexers: heredocs, tags, indentation and
    // keyword blocks fold, braces in strings/comments do not.
    val foldProvider = remember { highlighter.foldProvider() }
    // Indent/bracket guides and caret bracket matching from the same
    // lexers, so brackets in strings/comments never pair up.
    val structureProvider = remember { highlighter.structureProvider() }
    // Outline symbols from the same lexers: sticky scroll in the
    // view plus the toggleable outline panel beside it.
    val outlineProvider = remember { highlighter.outlineProvider() }
    val documentHighlightProvider = remember { highlighter.documentHighlightProvider() }
    var outlineVisible by remember { mutableStateOf(false) }
    // TextMate path: grammar JSON parsed once, incremental provider
    // like the built-in lexers. The chip row toggles it.
    var useTextMate by remember { mutableStateOf(false) }
    val textMateProvider = remember {
        TextMateHighlighter(TextMateGrammar.parse(sampleTextMateGrammarJson)).provider()
    }
    val state = remember(language, useTextMate) {
        SweetEditorState(
            if (useTextMate) {
                EditorDocument(sampleTextMateDocument, "sweetscript")
            } else {
                EditorDocument(sampleDocuments.getValue(language), language.id)
            },
        ).apply {
            if (!useTextMate && language == SyntaxLanguage.KOTLIN) {
                decorations = EditorDecorations(
                    diagnostics = listOf(
                        Diagnostic(
                            line = 4,
                            start = 18,
                            end = 34,
                            severity = DiagnosticSeverity.WARNING,
                            message = "Prefer a string template",
                            source = "sample",
                        ),
                    ),
                    inlayHints = listOf(InlayHint(line = 10, col = 14, text = ": String")),
                    ghostText = listOf(
                        GhostText(line = 11, col = 19, text = " // prints the greeting"),
                    ),
                    codeLens = listOf(
                        CodeLens(line = 9, title = "Run main", commandId = "sample.run"),
                    ),
                    gutterIcons = listOf(
                        GutterIcon(line = 9, iconId = 1, tooltip = "breakpoint"),
                    ),
                    links = listOf(
                        EditorLink(
                            line = 2,
                            start = 3,
                            end = 14,
                            target = "https://github.com/elcosilol8/SweetEditor",
                        ),
                    ),
                )
            }
        }
    }
    var dark by remember { mutableStateOf(true) }
    var editable by remember { mutableStateOf(true) }
    var query by remember { mutableStateOf("println") }
    var status by remember { mutableStateOf("") }
    val theme = if (dark) darkTheme else lightTheme
    // Snapshot search: recomputed when the query changes. Edits made in
    // the core session sync into state.document but do not recompose
    // this sample, so the count refreshes on the next query change.
    val matchCount = remember(query) { state.search(query, ignoreCase = true).size }
    val labelStyle = TextStyle(color = theme.foreground, fontSize = 14.sp)
    val chipStyle = TextStyle(color = theme.foreground, fontSize = 13.sp)

    Column(modifier.fillMaxSize().background(theme.background)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicText("SweetEditor sample", style = labelStyle, modifier = Modifier.weight(1f))
            BasicText(
                text = if (dark) "Light theme" else "Dark theme",
                style = chipStyle,
                modifier = Modifier.background(theme.selection)
                    .clickable { dark = !dark }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            )
            BasicText(
                text = if (editable) "Read-only" else "Editable",
                style = chipStyle,
                modifier = Modifier.background(theme.selection)
                    .clickable { editable = !editable }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            )
            BasicText(
                text = "Outline",
                style = chipStyle,
                modifier = Modifier.background(
                    if (outlineVisible) theme.keyword else theme.selection,
                )
                    .clickable { outlineVisible = !outlineVisible }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicText("Search", style = labelStyle)
            BasicTextField(
                value = query,
                onValueChange = { query = it },
                textStyle = TextStyle(
                    color = theme.foreground,
                    fontSize = 14.sp,
                    fontFamily = FontFamily.Monospace,
                ),
                cursorBrush = SolidColor(theme.cursor),
                singleLine = true,
                modifier = Modifier.weight(1f)
                    .background(theme.selection)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
            )
            BasicText(
                text = if (query.isEmpty()) "" else "$matchCount match(es)",
                style = labelStyle,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            for (candidate in sampleDocuments.keys) {
                BasicText(
                    text = candidate.id,
                    style = chipStyle,
                    modifier = Modifier
                        .background(
                            if (!useTextMate && candidate == language) {
                                theme.keyword
                            } else {
                                theme.selection
                            },
                        )
                        .clickable {
                            language = candidate
                            useTextMate = false
                        }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }
            BasicText(
                text = "textmate",
                style = chipStyle,
                modifier = Modifier
                    .background(if (useTextMate) theme.keyword else theme.selection)
                    .clickable { useTextMate = true }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            )
        }
        Row(modifier = Modifier.fillMaxWidth().weight(1f)) {
        SweetEditorView(
            state = state,
            syntaxProvider = if (useTextMate) textMateProvider else syntaxProvider,
            foldProvider = if (useTextMate) null else foldProvider,
            structureProvider = if (useTextMate) null else structureProvider,
            outlineProvider = if (useTextMate) null else outlineProvider,
            documentHighlightProvider = if (useTextMate) null else documentHighlightProvider,
            modifier = Modifier.weight(1f).fillMaxSize(),
            theme = theme,
            editable = editable,
            completionProvider = SampleCompletionProvider,
            onLinkClick = { link -> status = "Link: ${link.target}" },
            onCodeLensClick = { lens -> status = "CodeLens: ${lens.commandId}" },
            onGutterIconClick = { icon -> status = "Gutter icon ${icon.iconId} on line ${icon.line + 1}" },
            gutterGlyphs = mapOf(1 to "●"),
            onOutlineSymbolClick = { symbol ->
                status = "Symbol: ${symbol.name} (line ${symbol.line + 1})"
            },
            // Ctrl+Shift+D duplicates the line down (core built-in);
            // Ctrl+Shift+P is a host command reported back here.
            keymap = editorKeymap {
                bind(KeyChord.ctrlShift('D'), EditorBuiltinCommand.COPY_LINE_DOWN)
                bindCustom(KeyChord.ctrlShift('P'), commandId = 100)
            },
            onKeymapCommand = { command ->
                status = "Keymap host command $command"
            },
            contextMenuItems = listOf(
                EditorContextMenuItem("Go to top") { state.requestGoto(0, 0) },
            ),
        )
        if (outlineVisible) {
            SweetEditorOutline(
                symbols = remember(language, state.document) {
                    outlineProvider.symbols(state.document)
                },
                theme = theme,
                currentLine = state.cursor.line,
                modifier = Modifier.width(240.dp).fillMaxHeight(),
                onPick = { symbol ->
                    state.requestGoto(symbol.line, symbol.column)
                    status = "Symbol: ${symbol.name} (line ${symbol.line + 1})"
                },
            )
        }
        }
        if (status.isNotEmpty()) {
            BasicText(
                text = status,
                style = TextStyle(color = theme.gutter, fontSize = 13.sp),
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            )
        }
    }
}

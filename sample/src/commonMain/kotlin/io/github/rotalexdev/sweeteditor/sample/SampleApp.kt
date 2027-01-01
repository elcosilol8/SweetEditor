package io.github.rotalexdev.sweeteditor.sample

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.rotalexdev.sweeteditor.compose.SweetEditorView
import io.github.rotalexdev.sweeteditor.core.Diagnostic
import io.github.rotalexdev.sweeteditor.core.DiagnosticSeverity
import io.github.rotalexdev.sweeteditor.core.EditorDecorations
import io.github.rotalexdev.sweeteditor.core.EditorDocument
import io.github.rotalexdev.sweeteditor.core.GhostText
import io.github.rotalexdev.sweeteditor.core.InlayHint
import io.github.rotalexdev.sweeteditor.core.SweetEditorState
import io.github.rotalexdev.sweeteditor.core.WordCompletionProvider

private val sampleCode = """
    package demo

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
 * Sample editor used on every target. It exists to prove the public API
 * composes the way a host app would use it: state hoisted by the caller,
 * decorations as immutable values, completion through a provider.
 */
@Composable
public fun SampleApp(modifier: Modifier = Modifier) {
    val state = remember {
        SweetEditorState(EditorDocument(sampleCode, "kotlin")).apply {
            decorations = EditorDecorations(
                diagnostics = listOf(Diagnostic(4, 12, 19, DiagnosticSeverity.WARNING, "Prefer string template")),
                inlayHints = listOf(InlayHint(9, 14, ": String")),
                ghostText = listOf(GhostText(10, 19, " // suggested")),
            )
        }
    }
    Column(modifier.fillMaxSize()) {
        BasicText(
            "SweetEditor sample — editable, completion, diagnostics",
            style = TextStyle(color = Color(0xFFF8F9FA), fontSize = 14.sp),
            modifier = Modifier.padding(12.dp),
        )
        SweetEditorView(
            state = state,
            modifier = Modifier.fillMaxSize(),
            editable = true,
            completionProvider = WordCompletionProvider(listOf("println", "private", "package", "public")),
            onLinkClick = { /* host opens link.target */ },
        )
    }
}

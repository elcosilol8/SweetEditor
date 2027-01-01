package io.github.rotalexdev.sweeteditor.core

import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.time.measureTime

class PerfTest {
    @Test
    fun largeFileDecorationInputsAndSearch() {
        val text = buildString {
            repeat(20_000) { append("val value$it = compute($it) // line $it\n") }
        }
        val state = SweetEditorState(EditorDocument(text, "kotlin"))
        // Rendering/layout is the compiled core's job; Kotlin only
        // produces decoration inputs (spans/folds) and search matches.
        val spansMs = measureTime {
            assertTrue(BasicSyntaxProvider.spans(state.document).isNotEmpty())
        }.inWholeMilliseconds
        val foldsMs = measureTime {
            BraceFoldProvider.folds(state.document)
        }.inWholeMilliseconds
        val searchMs = measureTime {
            assertTrue(state.search("compute(19999)").isNotEmpty())
        }.inWholeMilliseconds
        println("PERF large-file spans=${spansMs}ms folds=${foldsMs}ms search=${searchMs}ms lines=20000")
        assertTrue(spansMs < 5_000, "syntax spans too slow: ${spansMs}ms")
        assertTrue(foldsMs < 5_000, "fold ranges too slow: ${foldsMs}ms")
        assertTrue(searchMs < 5_000, "search too slow: ${searchMs}ms")
    }
}

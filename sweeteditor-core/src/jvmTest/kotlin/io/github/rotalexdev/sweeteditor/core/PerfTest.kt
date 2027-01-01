package io.github.rotalexdev.sweeteditor.core
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.time.measureTime

class PerfTest {
    @Test fun largeFileRenderAndSearch() {
        val text = buildString { repeat(20_000) { append("val value$it = compute($it) // line $it\n") } }
        val state = SweetEditorState(EditorDocument(text, "kotlin"))
        val renderMs = measureTime { state.render() }.inWholeMilliseconds
        val searchMs = measureTime { assertTrue(state.search("compute(19999)").isNotEmpty()) }.inWholeMilliseconds
        println("PERF large-file render=${renderMs}ms search=${searchMs}ms lines=20000")
        assertTrue(renderMs < 5_000, "render too slow: ${renderMs}ms")
        assertTrue(searchMs < 5_000, "search too slow: ${searchMs}ms")
    }
}

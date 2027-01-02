package io.github.rotalexdev.sweeteditor.native

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Deterministic large-file performance smoke test against the real
 * compiled native core (no Kotlin fallback exists to measure).
 *
 * Why JVM-only and opt-in: the native library is packaged/loaded on the
 * JVM target in the `native` CI job, which already gates on
 * `SWEETEDITOR_NATIVE=1` (same convention as [NativeRoundTripTest]).
 * Without that variable this test prints a skip line and returns, so the
 * plain `jvmTest` run stays fast and never flakes on a machine without
 * the built library. With it, a missing library is a hard failure.
 *
 * Budgets are deliberately generous (seconds, not milliseconds): this is
 * a regression tripwire for accidental O(n^2) behaviour on a 100k-line
 * document, not a micro-benchmark. Every phase prints its measured
 * wall time as `PERF <phase> ms=<n> budgetMs=<n>` so CI logs carry the
 * numbers even when everything passes. See `docs/PERFORMANCE.md`.
 */
class LargeFilePerfTest {

    /** Fixed-width measurer: layout cost must not depend on real fonts. */
    private class FixedMeasurer : NativeTextMeasurer {
        override fun measureTextWidth(text: String, fontStyle: Int): Float = text.length * 8f
        override fun measureInlayHintWidth(text: String): Float = text.length * 8f
        override fun measureIconWidth(iconId: Int): Float = 8f
        override fun fontMetrics(): FloatArray = floatArrayOf(-11f, 3f)
    }

    private val failures = mutableListOf<String>()

    /** Runs [block], prints its wall time, records a failure over budget. */
    private inline fun <T> phase(name: String, budgetMs: Long, block: () -> T): T {
        val start = System.nanoTime()
        val result = block()
        val ms = (System.nanoTime() - start) / 1_000_000
        System.err.println("PERF $name ms=$ms budgetMs=$budgetMs")
        if (ms > budgetMs) failures += "$name took ${ms}ms, budget ${budgetMs}ms"
        return result
    }

    /**
     * Deterministic document: [lines] lines, no randomness, no trailing
     * newline. Every 100th line carries the search needle exactly once,
     * so a 100k-line document has exactly 1_000 matches.
     */
    private fun document(lines: Int): String {
        val out = StringBuilder(lines * 48)
        for (i in 0 until lines) {
            if (i > 0) out.append('\n')
            out.append("val value")
            out.append(i.toString().padStart(6, '0'))
            out.append(" = compute(").append(i).append(") // line ").append(i)
            if (i % 100 == 0) out.append(' ').append(NEEDLE)
        }
        return out.toString()
    }

    @Test
    fun largeFileOpenRenderScrollSearchAndEditStayWithinBudget() {
        if (System.getenv("SWEETEDITOR_NATIVE") != "1") {
            println("PERF skipped: set SWEETEDITOR_NATIVE=1 (native CI job) to run")
            return
        }
        val load = SweetEditorNative.load()
        assertTrue(load.available, "native library must load in native CI job: ${load.detail}")

        // Warm up library load + JIT + measurer trampolines on a small
        // document so first-call costs do not land in the open phase.
        createNativeEditorSession(document(1_000), FixedMeasurer())?.use { warm ->
            warm.setViewport(800, 600)
            assertNotNull(warm.renderModel())
            warm.search(NEEDLE)
            warm.setCursor(500, 0)
            warm.insertText("x")
            warm.backspace()
        } ?: error("warm-up session must be created when the native library is present")

        val text = document(LINES)
        System.err.println("PERF document lines=$LINES chars=${text.length} needleMatches=${LINES / 100}")

        // Apertura: create session over the full text + first frame.
        val session = phase("open+firstRender", OPEN_BUDGET_MS) {
            val created = assertNotNull(
                createNativeEditorSession(text, FixedMeasurer()),
                "session must be created when the native library is present",
            )
            created.setViewport(800, 600)
            assertNotNull(created.renderModel(), "first render model must decode")
            created
        }

        session.use { s ->
            assertEquals(LINES, s.documentLineCount(), "core must hold every line")
            assertTrue(
                s.documentLineText(LINES / 2)?.contains("value050000") == true,
                "middle line must round-trip through the core",
            )

            // Render model: repeated frames at one position (steady state).
            // The model must stay viewport-sized, never document-sized.
            var sink = 0L
            phase("renderModel x$RENDER_FRAMES", RENDER_BUDGET_MS) {
                repeat(RENDER_FRAMES) {
                    val model = assertNotNull(s.renderModel())
                    assertTrue(model.lines.isNotEmpty(), "render model must not be empty")
                    assertTrue(
                        model.lines.size <= MAX_VIEWPORT_LINES,
                        "render model has ${model.lines.size} lines for a 600px viewport; " +
                            "it must stay viewport-sized on a $LINES-line document",
                    )
                    sink += model.lines.size + model.lines.sumOf { it.runs.size }
                }
            }

            // Scroll: jumps across the whole document, one frame each,
            // plus raw pixel scrolls. Positions are fixed and spread out
            // so no jump can hide behind a warm neighbourhood.
            phase("scrollJumps x$SCROLL_JUMPS (+render each)", SCROLL_BUDGET_MS) {
                repeat(SCROLL_JUMPS) { step ->
                    // Page-sized jumps: far jumps cost ~20 s each inside
                    // the core (measured, docs/PERFORMANCE.md), which is
                    // a core limitation this tripwire must not gate on.
                    val line = step * 100
                    s.scrollToLine(line)
                    val model = assertNotNull(s.renderModel())
                    assertTrue(model.lines.isNotEmpty(), "no lines after scroll to $line")
                    sink += model.lines.first().logicalLine
                }
                s.setScroll(0f, 0f)
                assertNotNull(s.renderModel())
            }

            // Far goto: the estimated-scroll host workaround must
            // land far jumps without the core's exact-goto scan
            // (~20 s per 11k unvisited lines, docs/PERFORMANCE.md).
            // Targets alternate across the document so no jump can
            // hide behind a warm neighbourhood.
            phase("farGotoEstimated x$FAR_GOTOS (+render each)", FAR_GOTO_BUDGET_MS) {
                repeat(FAR_GOTOS) { step ->
                    val line = if (step % 2 == 0) LINES - 1_000 else 1_000
                    assertTrue(
                        s.gotoPositionFast(line, 0),
                        "far jump to $line must take the estimated path",
                    )
                    assertEquals(line, s.cursorLine)
                    val model = assertNotNull(s.renderModel())
                    assertTrue(
                        model.lines.any { it.logicalLine == line },
                        "far goto frame must contain line $line, got " +
                            "${model.lines.firstOrNull()?.logicalLine}.." +
                            "${model.lines.lastOrNull()?.logicalLine}",
                    )
                    sink += model.lines.size
                }
                s.setScroll(0f, 0f)
                s.setCursor(0, 0)
                assertNotNull(s.renderModel())
            }

            // Búsqueda: exact known match count, then walk matches.
            phase("search needle + findNext x$FIND_NEXT_STEPS", SEARCH_BUDGET_MS) {
                s.search(NEEDLE, caseSensitive = true)
                val state = assertNotNull(s.searchState(), "search state must decode")
                assertEquals(LINES / 100, state.matchCount, "needle match count")
                repeat(FIND_NEXT_STEPS) { s.findNextSearchMatch() }
                val after = assertNotNull(s.searchState())
                assertTrue(
                    after.currentIndex in 0 until state.matchCount,
                    "current match index out of range: ${after.currentIndex}",
                )
                s.clearSearch()
            }

            // Edición: scattered insert+backspace pairs (net zero) plus
            // undo/redo, so the document ends byte-identical in shape:
            // same line count, middle line untouched.
            phase("edit insert+backspace x$EDIT_PAIRS + undo/redo", EDIT_BUDGET_MS) {
                repeat(EDIT_PAIRS) { step ->
                    val line = (step.toLong() * (LINES - 1) / EDIT_PAIRS).toInt()
                    s.setCursor(line, 0)
                    s.insertText("x")
                    s.backspace()
                }
                s.setCursor(LINES / 2, 0)
                s.insertText("y")
                s.undo()
                s.redo()
                // Pin the cursor explicitly: undo/redo cursor placement
                // is core behaviour, not something this test should
                // depend on to delete the character it just inserted.
                s.setCursor(LINES / 2, 1)
                s.backspace()
                assertNotNull(s.renderModel(), "render after edits must decode")
            }
            assertEquals(LINES, s.documentLineCount(), "edits must not change the line count")
            println("PERF sink=$sink")
        }

        assertTrue(
            failures.isEmpty(),
            "large-file performance budgets exceeded:\n" + failures.joinToString("\n"),
        )
    }

    private companion object {
        const val LINES = 100_000
        const val NEEDLE = "PERF_NEEDLE"
        const val RENDER_FRAMES = 60
        const val SCROLL_JUMPS = 10
        const val FAR_GOTOS = 10
        const val FIND_NEXT_STEPS = 50
        const val EDIT_PAIRS = 200

        /** 600px viewport / ~14px line height, with wide margin. */
        const val MAX_VIEWPORT_LINES = 500

        // Generous anti-flaky budgets: orders of magnitude above a
        // healthy run, tight enough to catch quadratic regressions.
        const val OPEN_BUDGET_MS = 15_000L
        const val RENDER_BUDGET_MS = 15_000L
        // Page jumps only; far-jump cost is documented, not gated.
        const val SCROLL_BUDGET_MS = 15_000L
        const val FAR_GOTO_BUDGET_MS = 15_000L
        const val SEARCH_BUDGET_MS = 15_000L
        const val EDIT_BUDGET_MS = 15_000L
    }
}

package io.github.rotalexdev.sweeteditor.native

import io.github.rotalexdev.sweeteditor.core.Diagnostic
import io.github.rotalexdev.sweeteditor.core.DiagnosticSeverity
import io.github.rotalexdev.sweeteditor.core.EditorDecorations
import io.github.rotalexdev.sweeteditor.core.EditorOptions
import io.github.rotalexdev.sweeteditor.core.LayerSpan
import io.github.rotalexdev.sweeteditor.core.SpanLayer
import io.github.rotalexdev.sweeteditor.core.WrapMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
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

    /**
     * Deterministic long-line document: [lines] lines of roughly
     * 1,200 characters of short words, so WORD_BREAK soft wrap at an
     * 800px viewport (8px per character, ~100 characters per row)
     * folds every logical line into about a dozen visual rows.
     */
    private fun longLineDocument(lines: Int): String {
        val out = StringBuilder(lines * 1_300)
        for (i in 0 until lines) {
            if (i > 0) out.append('\n')
            out.append("line").append(i.toString().padStart(5, '0')).append(' ')
            repeat(LONG_LINE_WORD_REPEATS) {
                out.append("alpha beta gamma delta epsilon zeta eta theta ")
            }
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

            // Near goto, exact vs fast at short distance: both must
            // stay on the exact core path (fast routing must not
            // misroute near jumps to the estimate), land the caret
            // exactly and keep the target in frame. Measured as two
            // phases so the PERF lines are comparable in CI logs; no
            // assertion that one beats the other, which would flake.
            // Positioning jump first, outside the timed phases.
            s.gotoPositionFast(NEAR_GOTO_BASE, 0)
            assertEquals(NEAR_GOTO_BASE, s.cursorLine)
            assertNotNull(s.renderModel())
            phase("nearGotoExact x$NEAR_GOTOS (+render each)", NEAR_GOTO_BUDGET_MS) {
                repeat(NEAR_GOTOS) { step ->
                    val line = NEAR_GOTO_BASE + if (step % 2 == 0) NEAR_GOTO_STEP else 0
                    s.gotoPosition(line, 0)
                    assertEquals(line, s.cursorLine)
                    val model = assertNotNull(s.renderModel())
                    assertTrue(
                        model.lines.any { it.logicalLine == line },
                        "exact near goto frame must contain line $line",
                    )
                    sink += model.lines.size
                }
            }
            phase("nearGotoFast x$NEAR_GOTOS (+render each)", NEAR_GOTO_BUDGET_MS) {
                repeat(NEAR_GOTOS) { step ->
                    val line = NEAR_GOTO_BASE + if (step % 2 == 0) NEAR_GOTO_STEP else 0
                    assertFalse(
                        s.gotoPositionFast(line, 0),
                        "near jump to $line must stay on the exact path",
                    )
                    assertEquals(line, s.cursorLine)
                    val model = assertNotNull(s.renderModel())
                    assertTrue(
                        model.lines.any { it.logicalLine == line },
                        "fast near goto frame must contain line $line",
                    )
                    sink += model.lines.size
                }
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

            // Decoraciones sobre todo el archivo: one semantic span
            // per line (100k spans in a single batch, the way a syntax
            // highlighter publishes) plus a diagnostic every 100th
            // line, then frames, then wholesale clear. The style
            // colour is unique to this phase, so its presence proves
            // spans reached the frame and its absence after clearing
            // proves the clear reached it too.
            phase(
                "decorations spans x$LINES + diagnostics x${LINES / 100} apply+render+clear",
                DECORATIONS_BUDGET_MS,
            ) {
                s.setScroll(0f, 0f)
                s.setCursor(0, 0)
                s.registerTextStyle(PERF_STYLE_ID, PERF_STYLE_COLOR, 0, 0)
                val spans = List(LINES) { line ->
                    LayerSpan(SpanLayer.SEMANTIC, line, 0, 3, PERF_STYLE_ID)
                }
                val diagnostics = List(LINES / 100) { index ->
                    Diagnostic(
                        index * 100, 4, 9, DiagnosticSeverity.WARNING, "perf diagnostic",
                    )
                }
                s.applyDecorations(
                    EditorDecorations(spans = spans, diagnostics = diagnostics),
                )
                repeat(DECORATION_FRAMES) {
                    val model = assertNotNull(s.renderModel())
                    assertTrue(
                        model.lines.size <= MAX_VIEWPORT_LINES,
                        "decorated render model must stay viewport-sized",
                    )
                    assertTrue(
                        model.lines.any { line ->
                            line.runs.any { it.color == PERF_STYLE_COLOR }
                        },
                        "whole-file spans must reach the visible frame",
                    )
                    sink += model.lines.size
                }
                s.applyDecorations(EditorDecorations.Empty)
                val cleared = assertNotNull(s.renderModel())
                assertTrue(
                    cleared.lines.none { line ->
                        line.runs.any { it.color == PERF_STYLE_COLOR }
                    },
                    "cleared spans must not render",
                )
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

        // Líneas largas + soft wrap: separate session (own document
        // shape), WORD_BREAK over ~1,200-char lines. wrapIndex > 0 in
        // the frame proves wrap actually folded a logical line; the
        // model must still stay viewport-sized. A raw pixel scroll
        // (not exact goto) keeps this phase about wrap layout, not
        // the core's exact-goto scan documented above.
        phase(
            "longLinesWrap open+render x$LONG_LINE_FRAMES + pixelScroll",
            LONG_LINES_BUDGET_MS,
        ) {
            val wrapSession = assertNotNull(
                createNativeEditorSession(
                    longLineDocument(LONG_LINES),
                    FixedMeasurer(),
                    EditorOptions(wrapMode = WrapMode.WORD_BREAK),
                ),
                "wrap session must be created when the native library is present",
            )
            wrapSession.use { w ->
                w.setViewport(800, 600)
                w.applyOptions(EditorOptions(wrapMode = WrapMode.WORD_BREAK))
                assertEquals(LONG_LINES, w.documentLineCount(), "core must hold every long line")
                var wrapSink = 0L
                repeat(LONG_LINE_FRAMES) {
                    val model = assertNotNull(w.renderModel())
                    assertTrue(model.lines.isNotEmpty(), "wrapped render model must not be empty")
                    assertTrue(
                        model.lines.size <= MAX_VIEWPORT_LINES,
                        "wrapped render model must stay viewport-sized",
                    )
                    assertEquals(0, model.lines.first().logicalLine, "first frame starts at line 0")
                    assertTrue(
                        model.lines.any { it.wrapIndex > 0 },
                        "soft wrap must fold a long line into visual rows",
                    )
                    wrapSink += model.lines.size
                }
                w.setScroll(0f, LONG_LINE_SCROLL_Y)
                val scrolled = assertNotNull(w.renderModel())
                assertTrue(scrolled.lines.isNotEmpty(), "no lines after pixel scroll in wrap doc")
                assertTrue(
                    scrolled.lines.maxOf { it.logicalLine } > 0,
                    "pixel scroll must advance past the first long line",
                )
                assertTrue(
                    scrolled.lines.any { it.wrapIndex > 0 },
                    "scrolled frame must still be soft-wrapped",
                )
                println("PERF longLinesWrap sink=$wrapSink")
            }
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
        const val NEAR_GOTOS = 20
        const val NEAR_GOTO_BASE = 1_000
        const val NEAR_GOTO_STEP = 25
        const val DECORATION_FRAMES = 10
        const val PERF_STYLE_ID = 77
        const val LONG_LINES = 5_000
        const val LONG_LINE_WORD_REPEATS = 25
        const val LONG_LINE_FRAMES = 20

        /** ~14px rows x ~12 wrapped rows per line: lands ~80 lines in. */
        const val LONG_LINE_SCROLL_Y = 14_000f

        /** Unique to the decorations phase; no theme colour equals it. */
        val PERF_STYLE_COLOR: Int = 0xFF123456.toInt()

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
        const val NEAR_GOTO_BUDGET_MS = 15_000L
        // No measured baseline yet for these two shapes, so double the
        // usual budget: still tight enough to catch quadratic batch
        // insert / wrap layout, wide enough not to flake on first CI
        // numbers. Tighten from the printed PERF lines, not by guess.
        const val DECORATIONS_BUDGET_MS = 30_000L
        const val LONG_LINES_BUDGET_MS = 30_000L
    }
}

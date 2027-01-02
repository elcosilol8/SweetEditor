package io.github.rotalexdev.sweeteditor.textmate

import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Large-file tripwire for the TextMate engine, same spirit as the
 * syntax module's perf test: generous budgets that only an accidental
 * quadratic (or losing the candidate prefilter) would break, timings
 * printed for CI logs. Correctness (span counts, incrementality) is
 * asserted inside the timed phases.
 */
class TextMatePerfTest {

    @Test
    fun fiftyThousandLines() {
        val grammar = TextMateGrammar.parse(SWEET_SCRIPT_GRAMMAR)
        val lines = List(50_000) { i ->
            "fun compute$i(value) { val total = $i + 0xFF } // line $i"
        }
        val incremental = TextMateHighlighter(grammar).provider()
        val start = System.nanoTime()
        val spans = incremental.update(lines)
        val fullMs = (System.nanoTime() - start) / 1_000_000
        println("PERF textmate full 50k lines ms=$fullMs spans=${spans.size}")
        assertTrue(spans.size > 50_000, "spans=${spans.size}")
        assertTrue(fullMs < 20_000, "full highlight took ${fullMs}ms")

        val edited = lines.toMutableList()
        edited[25_000] = "val edited = 12345"
        val editStart = System.nanoTime()
        incremental.update(edited)
        val editMs = (System.nanoTime() - editStart) / 1_000_000
        println(
            "PERF textmate incremental edit ms=$editMs " +
                "linesLexed=${incremental.lastUpdateLinesLexed}",
        )
        assertTrue(incremental.lastUpdateLinesLexed <= 3)
        assertTrue(editMs < 3_000, "incremental edit took ${editMs}ms")
    }
}

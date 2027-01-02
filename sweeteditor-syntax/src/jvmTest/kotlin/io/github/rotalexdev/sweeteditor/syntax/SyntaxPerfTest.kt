package io.github.rotalexdev.sweeteditor.syntax

import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Large-file tripwire, same spirit as the native perf test: generous
 * budgets that only an accidental quadratic would break, timings
 * printed for CI logs. Correctness (span counts, incrementality) is
 * asserted inside the timed phases.
 */
class SyntaxPerfTest {

    @Test
    fun hundredThousandLines() {
        val lines = List(100_000) { i ->
            "fun compute$i(value: Int): String = \"result ${'$'}value\" // $i"
        }
        val incremental = IncrementalHighlighter(SyntaxLanguage.KOTLIN)
        val start = System.nanoTime()
        val spans = incremental.update(lines)
        val fullMs = (System.nanoTime() - start) / 1_000_000
        println("PERF syntax full 100k lines ms=$fullMs spans=${spans.size}")
        assertTrue(spans.size > 100_000, "spans=${spans.size}")
        assertTrue(fullMs < 15_000, "full highlight took ${fullMs}ms")

        val edited = lines.toMutableList()
        edited[50_000] = "val edited = 12345"
        val editStart = System.nanoTime()
        incremental.update(edited)
        val editMs = (System.nanoTime() - editStart) / 1_000_000
        println(
            "PERF syntax incremental edit ms=$editMs " +
                "linesLexed=${incremental.lastUpdateLinesLexed}",
        )
        assertTrue(incremental.lastUpdateLinesLexed <= 3)
        assertTrue(editMs < 3_000, "incremental edit took ${editMs}ms")
    }
}

package io.github.rotalexdev.sweeteditor.native

import io.github.rotalexdev.sweeteditor.core.GotoBehavior
import io.github.rotalexdev.sweeteditor.core.decodeLayoutMetrics
import io.github.rotalexdev.sweeteditor.core.decodeScrollMetrics
import kotlin.math.abs

/**
 * Host workaround for the core's far goto cost.
 *
 * Why: exact `editor_goto_position` / `editor_scroll_to_line` in the
 * compiled core lay out every line from 0 to the target before
 * reading its Y, so the first jump over unvisited territory pays
 * full visual-line construction for every intervening line
 * (measured ~1.2 s per 1k lines, ~20 s per 11k lines on a 100k-line
 * document; see docs/PERFORMANCE.md). The exact Y genuinely depends
 * on every previous line's height (wrap, CodeLens rows, folds), so
 * no host call can make an exact far jump cheap with this core.
 *
 * The workaround is the one the performance doc prescribes: for far
 * jumps, place the caret with `setCursor` (no layout scan) and set
 * the pixel scroll from an estimated line height. The core then
 * lays out only the visible neighbourhood, and its own scroll
 * clamping/anchoring corrects the estimate as real heights land.
 * Near jumps keep the exact core path, where the scan is over
 * already-visited lines and cheap.
 */

/**
 * Default distance (in lines) above which a jump counts as far.
 * At the measured ~1.2 ms per unvisited line, 512 lines bounds the
 * exact path to well under a second while keeping ordinary
 * navigation (page jumps, diagnostic hops in one file region) exact.
 */
public const val FAR_GOTO_THRESHOLD_LINES: Int = 512

/** Typed [scrollToLine]: [behavior] instead of the raw wire int. */
public fun NativeEditorSession.scrollToLine(line: Int, behavior: GotoBehavior): ByteArray? =
    scrollToLine(line, behavior.ordinal)

/**
 * Estimated pixel scroll Y that lands [line] at [behavior] in a
 * viewport [viewportHeightPx] tall, assuming every line is
 * [lineHeightPx] tall. Pure: hosts with their own metrics (and
 * tests) can plan without a session. Never negative; the core
 * clamps the top end against real content height.
 */
public fun estimatedScrollYForLine(
    line: Int,
    lineHeightPx: Float,
    viewportHeightPx: Float,
    behavior: GotoBehavior = GotoBehavior.TOP,
): Float {
    val targetY = line.coerceAtLeast(0) * lineHeightPx.coerceAtLeast(0f)
    val offset = when (behavior) {
        GotoBehavior.TOP -> 0f
        GotoBehavior.CENTER -> (viewportHeightPx - lineHeightPx) / 2f
        GotoBehavior.BOTTOM -> viewportHeightPx - lineHeightPx
    }
    return (targetY - offset.coerceAtLeast(0f)).coerceAtLeast(0f)
}

/**
 * True when jumping from [fromLine] to [toLine] should take the
 * estimated path: the target is far down the document AND far from
 * where the caret already is. A far-down target near the caret
 * stays exact, because its neighbourhood is already laid out and
 * the core scan over visited lines is cheap.
 */
public fun isFarGoto(
    fromLine: Int,
    toLine: Int,
    thresholdLines: Int = FAR_GOTO_THRESHOLD_LINES,
): Boolean =
    toLine > thresholdLines && abs(toLine - fromLine) > thresholdLines

/**
 * Moves the caret to ([line], [column]) and scrolls it into view,
 * routing far jumps through the estimated-scroll workaround above.
 * Returns true when the estimated path was taken, false when the
 * exact core [gotoPosition] ran. [line] is clamped to the document;
 * on a closed session this is a no-op returning false.
 *
 * Estimate drift is real: wrapped lines, CodeLens rows, folds and
 * diff rows above the target shift its true Y away from
 * `line * lineHeight`. The caret still lands exactly; only the
 * scroll position is approximate until the core's visible-range
 * layout settles it.
 */
public fun NativeEditorSession.gotoPositionFast(
    line: Int,
    column: Int,
    behavior: GotoBehavior = GotoBehavior.TOP,
    thresholdLines: Int = FAR_GOTO_THRESHOLD_LINES,
): Boolean {
    val count = documentLineCount()
    if (count <= 0) return false
    val target = line.coerceIn(0, count - 1)
    if (!isFarGoto(cursorLine, target, thresholdLines)) {
        gotoPosition(target, column)
        return false
    }
    val metrics = estimatedMetrics() ?: run {
        gotoPosition(target, column)
        return false
    }
    setCursor(target, column.coerceAtLeast(0))
    setScroll(
        metrics.scrollX,
        estimatedScrollYForLine(target, metrics.lineHeightPx, metrics.viewportHeightPx, behavior),
    )
    return true
}

/**
 * Scrolls [line] into view without moving the caret, routing far
 * jumps through the estimated-scroll workaround. Returns true when
 * the estimated path was taken, false for the exact core
 * [scrollToLine]. The distance is measured from the caret line,
 * the best host-side proxy for already-laid-out territory.
 */
public fun NativeEditorSession.scrollToLineFast(
    line: Int,
    behavior: GotoBehavior = GotoBehavior.TOP,
    thresholdLines: Int = FAR_GOTO_THRESHOLD_LINES,
): Boolean {
    val count = documentLineCount()
    if (count <= 0) return false
    val target = line.coerceIn(0, count - 1)
    if (!isFarGoto(cursorLine, target, thresholdLines)) {
        scrollToLine(target, behavior)
        return false
    }
    val metrics = estimatedMetrics() ?: run {
        scrollToLine(target, behavior)
        return false
    }
    setScroll(
        metrics.scrollX,
        estimatedScrollYForLine(target, metrics.lineHeightPx, metrics.viewportHeightPx, behavior),
    )
    return true
}

/** Line height + viewport + current scroll X, from core metrics. */
private class EstimatedMetrics(
    val lineHeightPx: Float,
    val viewportHeightPx: Float,
    val scrollX: Float,
)

private fun NativeEditorSession.estimatedMetrics(): EstimatedMetrics? {
    val layout = layoutMetricsPayload()?.let {
        try {
            decodeLayoutMetrics(it)
        } catch (_: IllegalArgumentException) {
            null
        }
    } ?: return null
    val scroll = scrollMetricsPayload()?.let {
        try {
            decodeScrollMetrics(it)
        } catch (_: IllegalArgumentException) {
            null
        }
    } ?: return null
    // Core line height: fontHeight * multiplier + add (setLineSpacing).
    val lineHeight = layout.fontHeight * layout.lineSpacingMult + layout.lineSpacingAdd
    if (!(lineHeight > 0f)) return null
    return EstimatedMetrics(lineHeight, scroll.viewportHeight, scroll.scrollX)
}

/**
 * Scroll correction after an estimated far goto, in px to add to
 * scrollY: where the caret row actually landed ([cursorY], viewport
 * coordinates from the render model after the estimated scroll)
 * versus where [behavior] wants it. Zero when already within
 * [tolerancePx] — the common case once the core's visible-range
 * layout settles — so hosts only re-scroll on real drift (wrapped
 * lines, CodeLens rows or folds above the target). Pure: the view
 * reads the render model, this decides the delta.
 */
public fun gotoScrollCorrectionPx(
    cursorY: Float,
    cursorHeightPx: Float,
    viewportHeightPx: Float,
    behavior: GotoBehavior = GotoBehavior.TOP,
    tolerancePx: Float = 1f,
): Float {
    val desired = when (behavior) {
        GotoBehavior.TOP -> 0f
        GotoBehavior.CENTER -> (viewportHeightPx - cursorHeightPx) / 2f
        GotoBehavior.BOTTOM -> viewportHeightPx - cursorHeightPx
    }.coerceAtLeast(0f)
    val delta = cursorY - desired
    return if (abs(delta) <= tolerancePx) 0f else delta
}

package io.github.rotalexdev.sweeteditor.compose

import io.github.rotalexdev.sweeteditor.core.CodeLens
import io.github.rotalexdev.sweeteditor.core.CoreFoldMarker
import io.github.rotalexdev.sweeteditor.core.CoreRenderModel
import io.github.rotalexdev.sweeteditor.core.GutterIcon
import kotlin.math.abs

/**
 * Pointer hit-testing against the core render model, kept pure so
 * the rules are unit-testable without a composition.
 *
 * Why host-side at all: the core resolves final geometry (CodeLens
 * runs, gutter icon rectangles) and reports hit targets on its own
 * TAP gestures, but this view owns tap handling (caret placement,
 * fold toggles, link clicks) and never forwards plain taps to the
 * core. Re-deriving the hit from the frame the core already
 * resolved keeps one geometry source — the core's — without a
 * second layout pass in Kotlin. The mapping back to host values
 * ([CodeLens] / [GutterIcon]) is by line + title / line + icon id,
 * because the wire only carries the command ordinal and icon id.
 */

// Core VisualRunType ordinal for a CodeLens label run (visual.h).
internal const val RUN_TYPE_CODELENS: Int = 7

/**
 * The host [CodeLens] whose label run contains ([x], [y]) in
 * viewport px, or null. A run's [io.github.rotalexdev.sweeteditor.core.CoreVisualRun.y]
 * is its row anchor (the baseline the painter draws from), so the
 * row spans one [rowHeightPx] above it; [slopPx] widens the target
 * for fingers. When several lenses share a line and title the first
 * host item wins — they are indistinguishable on screen anyway.
 */
internal fun codeLensAt(
    model: CoreRenderModel,
    codeLens: List<CodeLens>,
    x: Float,
    y: Float,
    rowHeightPx: Float,
    slopPx: Float = 0f,
): CodeLens? {
    if (codeLens.isEmpty()) return null
    for (line in model.lines) {
        for (run in line.runs) {
            if (run.type != RUN_TYPE_CODELENS || run.text.isEmpty()) continue
            val withinX = x >= run.x - slopPx && x <= run.x + run.width + slopPx
            val withinY = y >= run.y - rowHeightPx - slopPx && y <= run.y + slopPx
            if (withinX && withinY) {
                return codeLens.firstOrNull {
                    it.line == line.logicalLine && it.title == run.text
                }
            }
        }
    }
    return null
}

/**
 * The host [GutterIcon] whose core-resolved rectangle contains
 * ([x], [y]) in viewport px, widened by [slopPx], or null. Fold
 * markers are a separate core list and keep their own toggle path;
 * this only reports decoration icons to the host.
 */
internal fun gutterIconAt(
    model: CoreRenderModel,
    gutterIcons: List<GutterIcon>,
    x: Float,
    y: Float,
    slopPx: Float = 0f,
): GutterIcon? {
    if (gutterIcons.isEmpty()) return null
    val hit = model.gutterIcons.firstOrNull { icon ->
        x >= icon.x - slopPx && x <= icon.x + icon.width + slopPx &&
            y >= icon.y - slopPx && y <= icon.y + icon.height + slopPx
    } ?: return null
    return gutterIcons.firstOrNull {
        it.line == hit.logicalLine && it.iconId == hit.iconId
    }
}

/**
 * Whether ([x], [y]) is over anything clickable (CodeLens label or
 * gutter icon), for the hand pointer cursor. Links are checked by
 * the caller through the document position, since link runs carry
 * no distinct geometry beyond their text.
 */
internal fun isOverClickableDecoration(
    model: CoreRenderModel,
    codeLens: List<CodeLens>,
    gutterIcons: List<GutterIcon>,
    x: Float,
    y: Float,
    rowHeightPx: Float,
): Boolean = codeLensAt(model, codeLens, x, y, rowHeightPx) != null ||
    gutterIconAt(model, gutterIcons, x, y) != null

/**
 * Row anchor distance helper for hover anchoring: the visual line
 * whose anchor is nearest [y], as (logicalLine, anchorY). Hover
 * uses it to place the diagnostic card under the hovered row, not
 * the caret row.
 */
internal fun nearestRowAnchor(model: CoreRenderModel, y: Float): Pair<Int, Float>? =
    model.lines.minByOrNull { line ->
        val anchor = if (line.lineNumberY != 0f) {
            line.lineNumberY
        } else {
            line.runs.firstOrNull()?.y ?: 0f
        }
        abs(anchor - y)
    }?.let { line ->
        val anchor = if (line.lineNumberY != 0f) {
            line.lineNumberY
        } else {
            line.runs.firstOrNull()?.y ?: 0f
        }
        line.logicalLine to anchor
    }

/**
 * The gutter fold marker whose core-resolved rectangle contains
 * ([x], [y]) in viewport px, widened by [slopPx], or null. This is
 * the Android Studio affordance: the chevron beside the brace line
 * toggles the whole block. One helper for tap, hover emphasis and
 * the hand cursor so all three agree on the target.
 */
internal fun foldMarkerAt(
    model: CoreRenderModel,
    x: Float,
    y: Float,
    slopPx: Float = 0f,
): CoreFoldMarker? = model.foldMarkers.firstOrNull { marker ->
    x in (marker.x - slopPx)..(marker.x + marker.width + slopPx) &&
        y in (marker.y - slopPx)..(marker.y + marker.height + slopPx)
}

/**
 * Start line of the innermost fold region containing [line]
 * (starting on it counts), or null when the line folds nothing.
 * Keyboard toggle target: collapse/expand acts on the block the
 * caret is in, like Android Studio's Ctrl+Shift+-/+.
 */
internal fun foldStartAtLine(
    folds: List<io.github.rotalexdev.sweeteditor.core.FoldRange>,
    line: Int,
): Int? = folds
    .filter { line in it.startLine..it.endLine }
    .maxByOrNull { it.startLine }
    ?.startLine

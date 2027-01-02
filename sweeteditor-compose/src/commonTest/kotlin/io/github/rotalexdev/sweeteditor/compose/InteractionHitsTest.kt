package io.github.rotalexdev.sweeteditor.compose

import io.github.rotalexdev.sweeteditor.core.CodeLens
import io.github.rotalexdev.sweeteditor.core.CoreCursor
import io.github.rotalexdev.sweeteditor.core.CoreFoldMarker
import io.github.rotalexdev.sweeteditor.core.FoldRange
import io.github.rotalexdev.sweeteditor.core.CoreGutterIcon
import io.github.rotalexdev.sweeteditor.core.CoreRenderModel
import io.github.rotalexdev.sweeteditor.core.CoreScrollbar
import io.github.rotalexdev.sweeteditor.core.CoreSelectionHandle
import io.github.rotalexdev.sweeteditor.core.CoreVisualLine
import io.github.rotalexdev.sweeteditor.core.CoreVisualRun
import io.github.rotalexdev.sweeteditor.core.GutterIcon
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private fun run(type: Int, x: Float, y: Float, text: String, width: Float) = CoreVisualRun(
    type = type,
    x = x,
    y = y,
    text = text,
    color = 0,
    backgroundColor = 0,
    fontStyle = 0,
    iconId = 0,
    colorValue = 0,
    width = width,
    padding = 0f,
    margin = 0f,
    active = false,
)

private fun line(logicalLine: Int, kind: Int, runs: List<CoreVisualRun>) = CoreVisualLine(
    logicalLine = logicalLine,
    wrapIndex = 0,
    lineNumberX = 0f,
    lineNumberY = runs.firstOrNull()?.y ?: 0f,
    runs = runs,
    kind = kind,
    ownsGutterSemantics = kind == 0,
    foldState = 0,
    lineNumber = if (kind == 0) logicalLine + 1 else -1,
    lineBackgroundColor = 0,
    gutterBackgroundColor = 0,
)

private fun model(
    lines: List<CoreVisualLine>,
    gutterIcons: List<CoreGutterIcon> = emptyList(),
    foldMarkers: List<CoreFoldMarker> = emptyList(),
): CoreRenderModel {
    val bar = CoreScrollbar(
        visible = false, alpha = 0f, thumbActive = false,
        trackX = 0f, trackY = 0f, trackWidth = 0f, trackHeight = 0f,
        thumbX = 0f, thumbY = 0f, thumbWidth = 0f, thumbHeight = 0f,
    )
    val handle = CoreSelectionHandle(x = 0f, y = 0f, height = 0f, visible = false)
    return CoreRenderModel(
        splitX = 60f,
        splitLineVisible = true,
        scrollX = 0f,
        scrollY = 0f,
        viewportWidth = 800f,
        viewportHeight = 600f,
        currentLineX = 0f,
        currentLineY = 0f,
        currentLineRenderMode = 0,
        lines = lines,
        cursor = CoreCursor(
            line = 0, column = 0, x = 60f, y = 0f, height = 20f,
            visible = true, showDragger = false,
        ),
        rangeEffects = emptyList(),
        selectionStartHandle = handle,
        selectionEndHandle = handle,
        guideSegments = emptyList(),
        maxGutterIcons = 1,
        gutterIcons = gutterIcons,
        foldMarkers = foldMarkers,
        verticalScrollbar = bar,
        horizontalScrollbar = bar,
        gutterSticky = false,
        gutterVisible = true,
        pointerCursorType = 0,
    )
}

class CodeLensAtTest {
    // CodeLens virtual row above line 9: label run anchored at y=200.
    private val lens = CodeLens(line = 9, title = "Run main", commandId = "sample.run")
    private val other = CodeLens(line = 9, title = "Debug", commandId = "sample.debug")
    private val frame = model(
        listOf(
            line(9, kind = 2, runs = listOf(run(RUN_TYPE_CODELENS, 64f, 200f, "Run main", 64f))),
            line(9, kind = 0, runs = listOf(run(0, 64f, 220f, "fun main()", 80f))),
        ),
    )

    @Test
    fun clickOnLabelResolvesHostLens() {
        assertEquals(lens, codeLensAt(frame, listOf(lens, other), 70f, 190f, rowHeightPx = 20f))
        assertEquals(lens, codeLensAt(frame, listOf(lens, other), 128f, 200f, rowHeightPx = 20f))
    }

    @Test
    fun clickOutsideLabelMisses() {
        // Below the label row (on the code line), left of it, above it.
        assertNull(codeLensAt(frame, listOf(lens), 70f, 215f, rowHeightPx = 20f))
        assertNull(codeLensAt(frame, listOf(lens), 40f, 190f, rowHeightPx = 20f))
        assertNull(codeLensAt(frame, listOf(lens), 70f, 170f, rowHeightPx = 20f))
        assertNull(codeLensAt(frame, emptyList(), 70f, 190f, rowHeightPx = 20f))
    }

    @Test
    fun slopWidensTargetAndUnknownTitleMisses() {
        assertEquals(
            lens,
            codeLensAt(frame, listOf(lens), 60f, 190f, rowHeightPx = 20f, slopPx = 6f),
        )
        // A run whose title is not a host lens (stale frame) reports nothing.
        assertNull(codeLensAt(frame, listOf(other), 70f, 190f, rowHeightPx = 20f))
    }
}

class GutterIconAtTest {
    private val icon = GutterIcon(line = 4, iconId = 7, tooltip = "breakpoint")
    private val frame = model(
        lines = emptyList(),
        gutterIcons = listOf(
            CoreGutterIcon(logicalLine = 4, iconId = 7, x = 8f, y = 80f, width = 16f, height = 16f),
        ),
    )

    @Test
    fun clickOnIconResolvesHostIcon() {
        assertEquals(icon, gutterIconAt(frame, listOf(icon), 16f, 88f))
        assertEquals(icon, gutterIconAt(frame, listOf(icon), 8f, 80f))
    }

    @Test
    fun clickOutsideIconMisses() {
        assertNull(gutterIconAt(frame, listOf(icon), 40f, 88f))
        assertNull(gutterIconAt(frame, listOf(icon), 16f, 120f))
        assertNull(gutterIconAt(frame, emptyList(), 16f, 88f))
        // Same rectangle, different host id: stale frame, no report.
        assertNull(gutterIconAt(frame, listOf(GutterIcon(4, 9)), 16f, 88f))
    }
}

class HoverClickableTest {
    private val lens = CodeLens(line = 9, title = "Run main", commandId = "sample.run")
    private val frame = model(
        listOf(
            line(9, kind = 2, runs = listOf(run(RUN_TYPE_CODELENS, 64f, 200f, "Run main", 64f))),
        ),
        gutterIcons = listOf(
            CoreGutterIcon(logicalLine = 9, iconId = 1, x = 8f, y = 204f, width = 16f, height = 16f),
        ),
    )

    @Test
    fun handOverLensAndGutterOnly() {
        val icons = listOf(GutterIcon(line = 9, iconId = 1))
        assertTrue(isOverClickableDecoration(frame, listOf(lens), icons, 70f, 190f, 20f))
        assertTrue(isOverClickableDecoration(frame, listOf(lens), icons, 16f, 212f, 20f))
        assertFalse(isOverClickableDecoration(frame, listOf(lens), icons, 300f, 190f, 20f))
        assertFalse(isOverClickableDecoration(frame, emptyList(), emptyList(), 70f, 190f, 20f))
    }

    @Test
    fun nearestRowAnchorPicksClosestRow() {
        val twoRows = model(
            listOf(
                line(3, kind = 0, runs = listOf(run(0, 64f, 100f, "a", 8f))),
                line(4, kind = 0, runs = listOf(run(0, 64f, 120f, "b", 8f))),
            ),
        )
        assertEquals(3 to 100f, nearestRowAnchor(twoRows, 104f))
        assertEquals(4 to 120f, nearestRowAnchor(twoRows, 116f))
        assertNull(nearestRowAnchor(model(emptyList()), 10f))
    }
}

class FoldMarkerAtTest {
    // Chevron beside the brace line 4, gutter rect x=40..52, y=80..100.
    private val marker = CoreFoldMarker(
        logicalLine = 4, foldState = 1, x = 40f, y = 80f, width = 12f, height = 20f,
    )
    private val frame = model(emptyList(), foldMarkers = listOf(marker))

    @Test
    fun clickOnChevronHitsBlockLine() {
        assertEquals(marker, foldMarkerAt(frame, 46f, 90f))
        assertEquals(marker, foldMarkerAt(frame, 34f, 90f, slopPx = 12f))
        assertNull(foldMarkerAt(frame, 70f, 90f, slopPx = 12f))
        assertNull(foldMarkerAt(frame, 46f, 130f, slopPx = 12f))
    }

    @Test
    fun keyboardTargetIsInnermostContainingRegion() {
        val folds = listOf(FoldRange(0, 20), FoldRange(4, 12), FoldRange(6, 8))
        assertEquals(6, foldStartAtLine(folds, 7))
        assertEquals(4, foldStartAtLine(folds, 4))
        assertEquals(0, foldStartAtLine(folds, 15))
        assertNull(foldStartAtLine(folds, 21))
        assertNull(foldStartAtLine(emptyList(), 0))
    }
}

package io.github.rotalexdev.sweeteditor.core

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CoreProtocolTest {

    /** Hand-built little-endian writer mirroring the core protocol primitives. */
    private class Bytes {
        private val out = mutableListOf<Byte>()
        fun i32(v: Int): Bytes = apply {
            out.add(v.toByte()); out.add((v ushr 8).toByte())
            out.add((v ushr 16).toByte()); out.add((v ushr 24).toByte())
        }
        fun f32(v: Float): Bytes = i32(v.toRawBits())
        fun u8(v: Int): Bytes = apply { out.add(v.toByte()) }
        fun u16(v: Int): Bytes = apply {
            out.add(v.toByte()); out.add((v ushr 8).toByte())
        }
        fun bool(v: Boolean): Bytes = i32(if (v) 1 else 0)
        fun str(s: String): Bytes = apply {
            val utf8 = s.encodeToByteArray()
            i32(utf8.size)
            utf8.forEach { out.add(it) }
        }
        fun build(): ByteArray = ByteArray(out.size) { out[it] }
    }

    private fun scrollbar(b: Bytes, visible: Boolean, alpha: Float) {
        b.bool(visible).f32(alpha).bool(true)
            .f32(1f).f32(2f).f32(3f).f32(4f) // track rect
            .f32(5f).f32(6f).f32(7f).f32(8f) // thumb rect
    }

    private fun sampleModelBytes(): ByteArray {
        val b = Bytes()
        b.f32(48.5f).bool(true).f32(10f).f32(20f) // splitX, splitLineVisible, scrollX, scrollY
        b.f32(800f).f32(600f) // viewport size
        b.f32(0f).f32(40f) // current line point
        b.i32(1) // currentLineRenderMode
        b.i32(1) // lines count
        // VisualLine
        b.i32(3).i32(0).f32(4f).f32(42f) // logicalLine, wrapIndex, line number position
        b.i32(2) // runs count
        // run 1: TEXT "val"
        b.i32(0).f32(52f).f32(42f).str("val")
            .i32(0xFF112233.toInt()).i32(0).i32(1) // color, background, fontStyle
            .i32(0).i32(0) // iconId, colorValue
            .f32(24f).f32(0f).f32(0f).bool(false) // width, padding, margin, active
        // run 2: INLAY_HINT with multibyte UTF-8
        b.i32(4).f32(76f).f32(42f).str(": Int ✓")
            .i32(0xFF445566.toInt()).i32(0xFF000000.toInt()).i32(2)
            .i32(7).i32(0xFF00FF00.toInt())
            .f32(40f).f32(2f).f32(3f).bool(true)
        b.i32(0).bool(true).i32(2).i32(4) // kind, ownsGutter, foldState, lineNumber
        b.i32(0xFF101010.toInt()).i32(0xFF202020.toInt()) // line/gutter background
        // Cursor
        b.i32(3).i32(5).f32(92f).f32(42f).f32(18f).bool(true).bool(false)
        // rangeEffects: one
        b.i32(1)
        b.f32(52f).f32(42f).f32(24f).f32(18f) // rect
            .i32(0) // kind SELECTION
            .i32(1).i32(2).i32(3).i32(4).i32(5) // style colors + underline style
        // selection handles
        b.f32(52f).f32(60f).f32(18f).bool(true)
        b.f32(76f).f32(60f).f32(18f).bool(false)
        // guideSegments: one
        b.i32(1)
        b.i32(0).i32(1).i32(2).f32(60f).f32(0f).f32(60f).f32(100f).bool(true)
        b.i32(2) // maxGutterIcons
        // gutterIcons: one
        b.i32(1)
        b.i32(3).i32(9).f32(2f).f32(42f).f32(16f).f32(16f)
        // foldMarkers: one
        b.i32(1)
        b.i32(3).i32(2).f32(20f).f32(42f).f32(12f).f32(12f)
        scrollbar(b, visible = true, alpha = 0.5f)
        scrollbar(b, visible = false, alpha = 0f)
        b.bool(true).bool(true).i32(1) // gutterSticky, gutterVisible, pointerCursorType TEXT
        return b.build()
    }

    @Test
    fun decodesHandBuiltRenderModel() {
        val model = decodeCoreRenderModel(sampleModelBytes())
        assertEquals(48.5f, model.splitX)
        assertTrue(model.splitLineVisible)
        assertEquals(10f, model.scrollX)
        assertEquals(20f, model.scrollY)
        assertEquals(800f, model.viewportWidth)
        assertEquals(600f, model.viewportHeight)
        assertEquals(0f, model.currentLineX)
        assertEquals(40f, model.currentLineY)
        assertEquals(1, model.currentLineRenderMode)

        assertEquals(1, model.lines.size)
        val line = model.lines[0]
        assertEquals(3, line.logicalLine)
        assertEquals(0, line.wrapIndex)
        assertEquals(4f, line.lineNumberX)
        assertEquals(42f, line.lineNumberY)
        assertEquals(0, line.kind)
        assertTrue(line.ownsGutterSemantics)
        assertEquals(2, line.foldState)
        assertEquals(4, line.lineNumber)
        assertEquals(0xFF101010.toInt(), line.lineBackgroundColor)
        assertEquals(0xFF202020.toInt(), line.gutterBackgroundColor)

        assertEquals(2, line.runs.size)
        val run = line.runs[0]
        assertEquals(0, run.type)
        assertEquals(52f, run.x)
        assertEquals(42f, run.y)
        assertEquals("val", run.text)
        assertEquals(0xFF112233.toInt(), run.color)
        assertEquals(0, run.backgroundColor)
        assertEquals(1, run.fontStyle)
        assertEquals(24f, run.width)
        assertFalse(run.active)
        val inlay = line.runs[1]
        assertEquals(4, inlay.type)
        assertEquals(": Int ✓", inlay.text)
        assertEquals(7, inlay.iconId)
        assertEquals(0xFF00FF00.toInt(), inlay.colorValue)
        assertEquals(2f, inlay.padding)
        assertEquals(3f, inlay.margin)
        assertTrue(inlay.active)

        assertEquals(CoreCursor(3, 5, 92f, 42f, 18f, true, false), model.cursor)
        assertEquals(
            listOf(CoreRangeEffect(52f, 42f, 24f, 18f, 0, 1, 2, 3, 4, 5)),
            model.rangeEffects,
        )
        assertEquals(CoreSelectionHandle(52f, 60f, 18f, true), model.selectionStartHandle)
        assertEquals(CoreSelectionHandle(76f, 60f, 18f, false), model.selectionEndHandle)
        assertEquals(
            listOf(CoreGuideSegment(0, 1, 2, 60f, 0f, 60f, 100f, true)),
            model.guideSegments,
        )
        assertEquals(2, model.maxGutterIcons)
        assertEquals(listOf(CoreGutterIcon(3, 9, 2f, 42f, 16f, 16f)), model.gutterIcons)
        assertEquals(listOf(CoreFoldMarker(3, 2, 20f, 42f, 12f, 12f)), model.foldMarkers)
        assertEquals(
            CoreScrollbar(true, 0.5f, true, 1f, 2f, 3f, 4f, 5f, 6f, 7f, 8f),
            model.verticalScrollbar,
        )
        assertFalse(model.horizontalScrollbar.visible)
        assertTrue(model.gutterSticky)
        assertTrue(model.gutterVisible)
        assertEquals(1, model.pointerCursorType)
    }

    @Test
    fun rejectsTrailingAndTruncatedPayloads() {
        val bytes = sampleModelBytes()
        assertFailsWith<IllegalArgumentException> { decodeCoreRenderModel(bytes + byteArrayOf(0)) }
        assertFailsWith<IllegalArgumentException> { decodeCoreRenderModel(bytes.copyOf(bytes.size - 1)) }
        assertFailsWith<IllegalArgumentException> { decodeCoreRenderModel(ByteArray(0)) }
        // Implausible list count (lines) must fail instead of allocating.
        val corrupt = bytes.copyOf()
        val linesCountOffset = 9 * 4
        corrupt[linesCountOffset] = 0xFF.toByte()
        corrupt[linesCountOffset + 1] = 0xFF.toByte()
        assertFailsWith<IllegalArgumentException> { decodeCoreRenderModel(corrupt) }
    }

    @Test
    fun encodesBatchLineSpansGroupedByLine() {
        val encoded = encodeBatchLineSpans(
            listOf(
                SyntaxSpan(line = 0, start = 0, end = 3, kind = TokenKind.KEYWORD),
                SyntaxSpan(line = 2, start = 4, end = 9, kind = TokenKind.STRING),
                SyntaxSpan(line = 0, start = 4, end = 5, kind = TokenKind.NUMBER),
            ),
        ) { kind -> kind.ordinal + 10 }
        val expected = Bytes()
            .i32(0) // layer
            .i32(2) // entries
            .i32(0).i32(2) // line 0, two spans
            .i32(0).i32(3).i32(10) // column, length, styleId KEYWORD
            .i32(4).i32(1).i32(12) // NUMBER
            .i32(2).i32(1) // line 2, one span
            .i32(4).i32(5).i32(11) // STRING
            .build()
        assertContentEquals(expected, encoded)
        assertContentEquals(
            Bytes().i32(0).i32(0).build(),
            encodeBatchLineSpans(emptyList()) { 0 },
        )
    }

    @Test
    fun encodesFoldRegionsWithByteFlag() {
        val encoded = encodeFoldRegions(
            listOf(FoldRange(0, 4), FoldRange(6, 9)),
            collapsed = setOf(6),
        )
        val expected = Bytes().i32(2)
            .i32(0).i32(4).build() + byteArrayOf(0) +
            Bytes().i32(6).i32(9).build() + byteArrayOf(1)
        assertContentEquals(expected, encoded)
        assertContentEquals(Bytes().i32(0).build(), encodeFoldRegions(emptyList(), emptySet()))
    }

    @Test
    fun encodesDecorationBatchesGroupedByLine() {
        assertContentEquals(
            Bytes().i32(1) // entries
                .i32(0).i32(1) // line 0, one diagnostic
                .i32(4).i32(1).i32(1) // column, length, WARNING
                .build(),
            encodeBatchDiagnostics(
                listOf(Diagnostic(0, 4, 5, DiagnosticSeverity.WARNING, "unused")),
            ),
        )
        assertContentEquals(
            Bytes().i32(1).i32(2).i32(1)
                .i32(0).i32(5).i32(0).str(": Int") // TEXT, column, int_value, text
                .build(),
            encodeBatchInlayHints(listOf(InlayHint(2, 5, ": Int"))),
        )
        assertContentEquals(
            Bytes().i32(1).i32(0).i32(1).i32(9).str(" // done").build(),
            encodeBatchGhostText(listOf(GhostText(0, 9, " // done"))),
        )
        assertContentEquals(
            Bytes().i32(1).i32(0).i32(2).i32(7).i32(8).build(),
            encodeBatchGutterIcons(listOf(GutterIcon(0, 7), GutterIcon(0, 8))),
        )
        assertContentEquals(
            Bytes().i32(1).i32(0).i32(1).i32(0).i32(0).str("2 references").build(),
            encodeBatchCodeLens(listOf(CodeLens(0, "2 references", "refs"))),
        )
        assertContentEquals(
            Bytes().i32(1).i32(0).i32(1).i32(0).i32(3).str("https://example.com").build(),
            encodeBatchLinks(listOf(EditorLink(0, 0, 3, "https://example.com"))),
        )
        // Layer spans carry their layer ordinal in the header.
        assertContentEquals(
            Bytes().i32(1).i32(1).i32(0).i32(1).i32(0).i32(3).i32(42).build(),
            encodeBatchLayerSpans(listOf(LayerSpan(SpanLayer.SEMANTIC, 0, 0, 3, 42))),
        )
        assertFailsWith<IllegalArgumentException> {
            encodeBatchLayerSpans(
                listOf(
                    LayerSpan(SpanLayer.SYNTAX, 0, 0, 1, 1),
                    LayerSpan(SpanLayer.OVERLAY, 0, 0, 1, 1),
                ),
            )
        }
    }

    @Test
    fun encodesSearchRequestAndDecodesSearchState() {
        assertContentEquals(
            Bytes().str("val")
                .i32(1).i32(0).i32(0).i32(1) // case (sensitive default), whole word, regex, wrap
                .i32(10_000)
                .build(),
            encodeSearchRequest("val"),
        )
        assertContentEquals(Bytes().str("var").build(), encodeU8StringPayload("var"))

        val stateBytes = Bytes()
            .i32(2) // READY
            .str("val")
            .i32(1).i32(0).i32(0).i32(1).i32(500) // options
            .i32(7).i32(0) // generation u64
            .i32(3) // match_count
            .i32(1) // current_index
            .bool(true)
            .i32(2).i32(4).i32(2).i32(7) // current range
            .str("")
            .build()
        val state = decodeCoreSearchState(stateBytes)
        assertEquals(2, state.status)
        assertEquals("val", state.pattern)
        assertTrue(state.caseSensitive)
        assertFalse(state.wholeWord)
        assertTrue(state.wrapAround)
        assertEquals(500, state.maxMatches)
        assertEquals(7L, state.generation)
        assertEquals(3, state.matchCount)
        assertEquals(1, state.currentIndex)
        assertTrue(state.hasCurrentMatch)
        assertEquals(2, state.currentStartLine)
        assertEquals(4, state.currentStartColumn)
        assertEquals(7, state.currentEndColumn)
        assertFailsWith<IllegalArgumentException> {
            decodeCoreSearchState(stateBytes + byteArrayOf(0))
        }
    }

    @Test
    fun encodesScrollbarAndRenderColors() {
        // Default config = core defaults, byte for byte: f32
        // thickness/min_thumb/padding, i32 mode, u8 draggable, i32
        // track tap, u16 fade delay/duration (25 bytes).
        assertContentEquals(
            Bytes().f32(12f).f32(24f).f32(0f).i32(0).u8(1).i32(0)
                .u16(700).u16(300).build(),
            encodeScrollbarConfig(ScrollbarConfig()),
        )
        // Every field forwards: nothing falls back to a hardcoded
        // default when the host configures the bar.
        val custom = ScrollbarConfig(
            thicknessPx = 20f,
            minThumbPx = 48f,
            thumbHitPaddingPx = 6f,
            mode = ScrollbarMode.TRANSIENT,
            thumbDraggable = false,
            trackTapMode = ScrollbarTrackTapMode.DISABLED,
            fadeDelayMs = 1500,
            fadeDurationMs = 450,
        )
        assertContentEquals(
            Bytes().f32(20f).f32(48f).f32(6f).i32(1).u8(0).i32(1)
                .u16(1500).u16(450).build(),
            encodeScrollbarConfig(custom),
        )
        assertEquals(25, encodeScrollbarConfig(custom).size)
        // NEVER is mode ordinal 2 on the wire.
        assertEquals(
            2,
            encodeScrollbarConfig(ScrollbarConfig(mode = ScrollbarMode.NEVER))[12].toInt(),
        )
        // Diff slots default to translucent green/red (core defaults
        // are transparent); explicit values pass through in order.
        assertContentEquals(
            Bytes().i32(1).i32(2).i32(3).i32(4).i32(5)
                .i32(0x332E7D32).i32(0x33C62828).i32(0x4D2E7D32).i32(0x4DC62828).build(),
            encodeEditorRenderColors(1, 2, 3, 4, 5),
        )
        assertContentEquals(
            Bytes().i32(1).i32(2).i32(3).i32(4).i32(5)
                .i32(6).i32(7).i32(8).i32(9).build(),
            encodeEditorRenderColors(1, 2, 3, 4, 5, 6, 7, 8, 9),
        )
    }

    @Test
    fun encodesDiffChangesAndRemovedLineSpans() {
        val diff = EditorDiff(
            listOf(
                DiffChange(
                    currentStartLine = 1,
                    addedLines = listOf("val x = 2"),
                    originalStartLine = 1,
                    removedLines = listOf("val x = 1", "val y = 3"),
                    removedSpans = listOf(
                        DiffSpan(0, 8, 9, 90),
                        DiffSpan(0, 0, 3, 7, SpanLayer.SYNTAX),
                        DiffSpan(1, 4, 5, 90),
                    ),
                ),
                DiffChange(
                    currentStartLine = 4,
                    addedLines = listOf("tail"),
                    originalStartLine = 5,
                    removedLines = emptyList(),
                ),
            ),
        )
        assertContentEquals(
            Bytes().i32(2) // change count
                .i32(1).i32(1).i32(1) // current start/count, original start
                .i32(2).str("val x = 1").str("val y = 3") // removed lines
                .i32(4).i32(1).i32(5).i32(0) // pure addition, no removed lines
                .build(),
            encodeDiffChanges(diff),
        )
        assertContentEquals(
            Bytes().i32(0).build(),
            encodeDiffChanges(EditorDiff.Empty),
        )
        // Removed spans group by original line, per layer.
        assertContentEquals(
            Bytes().i32(2) // OVERLAY layer
                .i32(2) // entries
                .i32(1).i32(1).i32(8).i32(1).i32(90) // original line 1
                .i32(2).i32(1).i32(4).i32(1).i32(90) // original line 2
                .build(),
            encodeBatchDiffLineSpans(diff, SpanLayer.OVERLAY),
        )
        assertContentEquals(
            Bytes().i32(0).i32(1).i32(1).i32(1).i32(0).i32(3).i32(7).build(),
            encodeBatchDiffLineSpans(diff, SpanLayer.SYNTAX),
        )
        // No spans on a layer: header-only payload.
        assertContentEquals(
            Bytes().i32(1).i32(0).build(),
            encodeBatchDiffLineSpans(diff, SpanLayer.SEMANTIC),
        )
    }

    @Test
    fun diffEncodersRejectMalformedDiffs() {
        // First hunk misaligned between the two documents.
        assertFailsWith<IllegalArgumentException> {
            encodeDiffChanges(EditorDiff(listOf(DiffChange(1, listOf("x"), 0, emptyList()))))
        }
        // Gap lengths differ between documents.
        assertFailsWith<IllegalArgumentException> {
            encodeDiffChanges(
                EditorDiff(
                    listOf(
                        DiffChange(0, listOf("x"), 0, listOf("a")),
                        DiffChange(3, listOf("y"), 2, listOf("b")),
                    ),
                ),
            )
        }
        // Empty hunk and terminator inside a line body.
        assertFailsWith<IllegalArgumentException> {
            encodeDiffChanges(EditorDiff(listOf(DiffChange(0, emptyList(), 0, emptyList()))))
        }
        assertFailsWith<IllegalArgumentException> {
            encodeDiffChanges(EditorDiff(listOf(DiffChange(0, listOf("x\ny"), 0, emptyList()))))
        }
        // Removed span out of bounds / zero length (core rejects both).
        val badSpan = EditorDiff(
            listOf(
                DiffChange(
                    0, listOf("b"), 0, listOf("a"),
                    removedSpans = listOf(DiffSpan(0, 0, 2, 1)),
                ),
            ),
        )
        assertFailsWith<IllegalArgumentException> {
            encodeBatchDiffLineSpans(badSpan, SpanLayer.OVERLAY)
        }
        val zeroSpan = EditorDiff(
            listOf(
                DiffChange(
                    0, listOf("b"), 0, listOf("a"),
                    removedSpans = listOf(DiffSpan(0, 1, 1, 1)),
                ),
            ),
        )
        assertFailsWith<IllegalArgumentException> {
            encodeBatchDiffLineSpans(zeroSpan, SpanLayer.OVERLAY)
        }
    }
}

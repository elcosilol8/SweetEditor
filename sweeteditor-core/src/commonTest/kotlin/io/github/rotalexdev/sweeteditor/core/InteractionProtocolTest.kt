package io.github.rotalexdev.sweeteditor.core

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class InteractionProtocolTest {

    /** Hand-built little-endian writer mirroring the core protocol primitives. */
    private class Bytes {
        private val out = mutableListOf<Byte>()
        fun u8(v: Int): Bytes = apply { out.add(v.toByte()) }
        fun u16(v: Int): Bytes = apply {
            out.add(v.toByte()); out.add((v ushr 8).toByte())
        }
        fun i32(v: Int): Bytes = apply {
            out.add(v.toByte()); out.add((v ushr 8).toByte())
            out.add((v ushr 16).toByte()); out.add((v ushr 24).toByte())
        }
        fun i64(v: Long): Bytes = i32(v.toInt()).i32((v ushr 32).toInt())
        fun f32(v: Float): Bytes = i32(v.toRawBits())
        fun bool(v: Boolean): Bytes = i32(if (v) 1 else 0)
        fun str(s: String): Bytes = apply {
            val utf8 = s.encodeToByteArray()
            i32(utf8.size)
            utf8.forEach { out.add(it) }
        }
        fun pos(line: Int, column: Int): Bytes = i32(line).i32(column)
        fun build(): ByteArray = ByteArray(out.size) { out[it] }
    }

    private fun hexBytes(hex: String): ByteArray =
        hex.split(' ').map { it.toInt(16).toByte() }.toByteArray()

    @Test
    fun encodesGestureEventGoldenBytes() {
        // MOUSE_DOWN, two points, SHIFT|CTRL, wheelY -2.5, directScale 1.
        assertContentEquals(
            hexBytes(
                "07 00 00 00 02 00 00 00 00 00 20 41 00 00 A0 41 " +
                    "00 00 F4 41 00 00 80 BF 03 00 00 00 00 00 00 00 " +
                    "00 00 20 C0 00 00 80 3F",
            ),
            encodeGestureEvent(
                type = 7,
                points = listOf(CorePoint(10f, 20f), CorePoint(30.5f, -1f)),
                modifiers = 3,
                wheelY = -2.5f,
            ),
        )
        // Defaults: no modifiers/wheel, directScale 1, empty point list.
        assertContentEquals(
            Bytes().i32(6).i32(0).i32(0).f32(0f).f32(0f).f32(1f).build(),
            encodeGestureEvent(type = 6, points = emptyList()),
        )
    }

    private fun imeStateBytes(b: Bytes): Bytes = b
        .i32(0) // result OK
        .i64(42) // session id
        .i64(7) // state revision
        .i32(0).i64(10).i64(14).i32(1) // selection: DOCUMENT, anchor, active, UPSTREAM
        .i32(0).i64(-1).i64(-1) // composition range: none

    @Test
    fun decodesEditorActionResult() {
        val b = Bytes()
        b.bool(true).bool(true) // handled, needsRedraw
            .i32(5).i32(1) // source GESTURE, textChangeKind INSERTION
            .bool(true).bool(true).bool(false).bool(false) // cursor/selection/scroll/scale changed
            .bool(true).bool(false).bool(false) // pointerCursor/composition/decoration changed
            .i32(2).i32(0).i32(1) // animationFlags FLING, delay 0, interactionFlags PRIMARY
            .i32(1) // one text change
            .pos(1, 2).pos(1, 2).str("x") // range + new text
            .pos(1, 2).pos(1, 3) // cursor before/after
            .bool(false).bool(true) // has selection before/after
            .pos(1, 2).pos(1, 2) // selection before
            .pos(1, 2).pos(1, 3) // selection after
            .f32(0f).f32(10f).f32(0f).f32(20f) // scroll before/after
            .f32(1f).f32(1.5f) // scale before/after
            .i32(1).i32(2) // pointer cursor TEXT -> HAND
            .i32(3) // ime host action SYNC_EDITING_STATE
        imeStateBytes(b)
        b.i32(1).i32(7) // gesture TAP, event MOUSE_DOWN
            .f32(10f).f32(20f) // tap point
            .i32(5).i32(1).i32(4).i32(0).i32(0) // hit target LINK line 1 col 4
            .i32(2).i32(17) // modifiers CTRL, command 17
        val bytes = b.build()

        val result = decodeEditorActionResult(bytes)
        assertTrue(result.handled)
        assertTrue(result.needsRedraw)
        assertEquals(5, result.source)
        assertEquals(1, result.textChangeKind)
        assertTrue(result.cursorChanged)
        assertTrue(result.selectionChanged)
        assertFalse(result.scrollChanged)
        assertTrue(result.pointerCursorChanged)
        assertEquals(2, result.animationFlags)
        assertEquals(0, result.nextAnimationDelayMs)
        assertEquals(1, result.interactionFlags)
        assertEquals(
            listOf(CoreTextChange(CoreTextRange(CoreTextPosition(1, 2), CoreTextPosition(1, 2)), "x")),
            result.textChanges,
        )
        assertEquals(CoreTextPosition(1, 2), result.cursorBefore)
        assertEquals(CoreTextPosition(1, 3), result.cursorAfter)
        assertFalse(result.hasSelectionBefore)
        assertTrue(result.hasSelectionAfter)
        assertEquals(CoreTextRange(CoreTextPosition(1, 2), CoreTextPosition(1, 3)), result.selectionAfter)
        assertEquals(10f, result.scrollYBefore)
        assertEquals(20f, result.scrollYAfter)
        assertEquals(1f, result.scaleBefore)
        assertEquals(1.5f, result.scaleAfter)
        assertEquals(1, result.pointerCursorBefore)
        assertEquals(2, result.pointerCursorAfter)
        assertEquals(3, result.imeHostAction)
        assertEquals(42L, result.imeState.sessionId)
        assertEquals(7L, result.imeState.stateRevision)
        assertEquals(CoreImeSelection(0, 10, 14, 1), result.imeState.selection)
        assertEquals(CoreImeOffsetRange(0, -1, -1), result.imeState.compositionRange)
        assertEquals(1, result.gestureType)
        assertEquals(7, result.gestureEventType)
        assertEquals(CorePoint(10f, 20f), result.tapPoint)
        assertEquals(CoreHitTarget(5, 1, 4, 0, 0), result.hitTarget)
        assertEquals(2, result.modifiers)
        assertEquals(17, result.command)

        assertFailsWith<IllegalArgumentException> { decodeEditorActionResult(bytes + byteArrayOf(0)) }
        assertFailsWith<IllegalArgumentException> {
            decodeEditorActionResult(bytes.copyOf(bytes.size - 1))
        }
        assertFailsWith<IllegalArgumentException> { decodeEditorActionResult(ByteArray(0)) }
    }

    @Test
    fun decodesScrollAndLayoutMetrics() {
        val scrollBytes = Bytes()
            .f32(1.5f).f32(10f).f32(20f).f32(100f).f32(200f) // scale, scroll, max scroll
            .f32(900f).f32(800f) // content size
            .f32(400f).f32(300f) // viewport size
            .f32(48f).f32(352f) // text area x/width
            .bool(true).bool(false)
            .build()
        assertEquals(
            CoreScrollMetrics(1.5f, 10f, 20f, 100f, 200f, 900f, 800f, 400f, 300f, 48f, 352f, true, false),
            decodeScrollMetrics(scrollBytes),
        )
        assertFailsWith<IllegalArgumentException> { decodeScrollMetrics(scrollBytes + byteArrayOf(0)) }

        val layoutBytes = Bytes()
            .f32(20f).f32(15f).f32(2f).f32(1.25f) // font height/ascent, spacing add/mult
            .f32(10f).f32(30f).f32(4f) // line number margin/width, content padding
            .i32(2) // max gutter icons
            .f32(3f).f32(2f) // inlay padding/margin
            .i32(1) // fold arrow ALWAYS
            .bool(true).bool(true).bool(false) // has folds, gutter sticky, gutter visible
            .build()
        assertEquals(
            CoreLayoutMetrics(20f, 15f, 2f, 1.25f, 10f, 30f, 4f, 2, 3f, 2f, 1, true, true, false),
            decodeLayoutMetrics(layoutBytes),
        )
        assertFailsWith<IllegalArgumentException> {
            decodeLayoutMetrics(layoutBytes.copyOf(layoutBytes.size - 4))
        }
    }

    @Test
    fun encodesImeBatchesAndDecodesImeStateAndContext() {
        assertContentEquals(
            Bytes().i64(42).i32(1) // session, one command
                .i32(3) // COMMIT_TEXT
                .i32(0).i64(10).i64(14) // target range DOCUMENT 10..14
                .i32(0).i64(15).i64(15).i32(0) // selection after
                .str("hé") // multibyte UTF-8
                .i64(0).i64(0).i32(0) // delete counts, UTF16 unit
                .build(),
            encodeImeCommandBatch(
                sessionId = 42,
                commands = listOf(
                    CoreImeCommand(
                        kind = 3,
                        targetRange = CoreImeOffsetRange(0, 10, 14),
                        selectionAfter = CoreImeSelection(0, 15, 15, 0),
                        text = "hé",
                    ),
                ),
            ),
        )
        assertFailsWith<IllegalArgumentException> {
            encodeImeCommandBatch(1, listOf(CoreImeCommand(kind = 6, deleteBefore = -1)))
        }

        assertContentEquals(
            Bytes().i64(42).i64(7).i32(1) // session, expected revision, one step
                .str("old")
                .i32(2).i64(0).i64(3) // patch range CONTEXT_SLICE 0..3
                .str("new!")
                .i32(0).i64(4).i64(4).i32(0) // selection after
                .i32(0).i64(-1).i64(-1) // composition after: none
                .build(),
            encodeImeTextUpdateBatch(
                sessionId = 42,
                expectedStateRevision = 7,
                steps = listOf(
                    CoreImeTextUpdateStep(
                        oldText = "old",
                        patchRange = CoreImeOffsetRange(2, 0, 3),
                        replacementText = "new!",
                        selectionAfter = CoreImeSelection(0, 4, 4, 0),
                    ),
                ),
            ),
        )

        val stateBytes = imeStateBytes(Bytes()).build()
        assertEquals(
            CoreImeState(0, 42, 7, CoreImeSelection(0, 10, 14, 1), CoreImeOffsetRange(0, -1, -1)),
            decodeImeState(stateBytes),
        )
        assertFailsWith<IllegalArgumentException> { decodeImeState(stateBytes + byteArrayOf(0)) }

        val contextBytes = Bytes()
            .i32(0).i64(100).i64(500) // OK, slice start, total length
            .str("slice")
            .i32(2).i64(1).i64(3).i32(0) // selection in CONTEXT_SLICE
            .i32(3).i64(0).i64(5) // composition range in COMPOSITION space
            .build()
        assertEquals(
            CoreImeTextContext(
                0, 100, 500, "slice",
                CoreImeSelection(2, 1, 3, 0),
                CoreImeOffsetRange(3, 0, 5),
            ),
            decodeImeTextContext(contextBytes),
        )
        assertFailsWith<IllegalArgumentException> {
            decodeImeTextContext(contextBytes.copyOf(contextBytes.size - 1))
        }
    }

    @Test
    fun encodesKeymapGoldenBytes() {
        // Ctrl+A -> command 17 (single chord); Shift+Tab then Tab -> 20.
        assertContentEquals(
            hexBytes("02 00 00 00 02 41 00 00 00 00 11 00 00 00 01 09 00 00 09 00 14 00 00 00"),
            encodeKeymap(
                listOf(
                    CoreKeyBinding(CoreKeyChord(modifiers = 2, keyCode = 65), command = 17),
                    CoreKeyBinding(
                        CoreKeyChord(modifiers = 1, keyCode = 9),
                        CoreKeyChord(keyCode = 9),
                        command = 20,
                    ),
                ),
            ),
        )
        assertContentEquals(Bytes().i32(0).build(), encodeKeymap(emptyList()))
        assertFailsWith<IllegalArgumentException> {
            encodeKeymap(listOf(CoreKeyBinding(CoreKeyChord(), command = 1)))
        }
        assertFailsWith<IllegalArgumentException> {
            encodeKeymap(listOf(CoreKeyBinding(CoreKeyChord(modifiers = 256, keyCode = 65), command = 1)))
        }
        assertFailsWith<IllegalArgumentException> {
            encodeKeymap(listOf(CoreKeyBinding(CoreKeyChord(keyCode = 0x10000), command = 1)))
        }
    }

    @Test
    fun encodesTextEditsAndLinkedEditing() {
        assertContentEquals(
            Bytes().i32(2)
                .pos(0, 0).pos(0, 3).str("val")
                .pos(2, 1).pos(3, 0).str("")
                .build(),
            encodeTextEdits(
                listOf(
                    CoreTextEdit(CoreTextRange(CoreTextPosition(0, 0), CoreTextPosition(0, 3)), "val"),
                    CoreTextEdit(CoreTextRange(CoreTextPosition(2, 1), CoreTextPosition(3, 0)), ""),
                ),
            ),
        )
        assertFailsWith<IllegalArgumentException> {
            encodeTextEdits(
                listOf(CoreTextEdit(CoreTextRange(CoreTextPosition(1, 5), CoreTextPosition(1, 2)), "x")),
            )
        }

        assertContentEquals(
            Bytes().i32(2)
                .i32(1).i32(2) // group index 1, two ranges
                .pos(0, 4).pos(0, 5)
                .pos(0, 12).pos(0, 13)
                .str("i")
                .i32(0).i32(1).pos(1, 0).pos(1, 0).str("") // final group
                .build(),
            encodeStartLinkedEditing(
                listOf(
                    CoreTabStopGroup(
                        index = 1,
                        ranges = listOf(
                            CoreTextRange(CoreTextPosition(0, 4), CoreTextPosition(0, 5)),
                            CoreTextRange(CoreTextPosition(0, 12), CoreTextPosition(0, 13)),
                        ),
                        defaultText = "i",
                    ),
                    CoreTabStopGroup(
                        index = 0,
                        ranges = listOf(CoreTextRange(CoreTextPosition(1, 0), CoreTextPosition(1, 0))),
                    ),
                ),
            ),
        )
    }

    @Test
    fun encodesHandleConfigAndRangeEffectStyles() {
        assertContentEquals(
            Bytes()
                .f32(-32.1f).f32(-8f).f32(8f).f32(32.1f) // start hit area (core default)
                .f32(-8f).f32(-8f).f32(32.1f).f32(32.1f) // end hit area
                .build(),
            encodeHandleConfig(CoreHandleConfig.Default),
        )

        val styles = CoreEditorRangeEffectStyles(
            selection = CoreRangeEffectStyle(backgroundColor = 0xFF112233.toInt()),
            diagnosticError = CoreRangeEffectStyle(underlineColor = 0xFFFF0000.toInt(), underlineStyle = 3),
        )
        val encoded = encodeRangeEffectStyles(styles)
        // 14 styles x 5 i32, in wire order: selection first, diagnosticError 11th.
        val expected = Bytes()
        expected.i32(0).i32(0xFF112233.toInt()).i32(0).i32(0).i32(0) // selection
        repeat(9) { expected.i32(0).i32(0).i32(0).i32(0).i32(0) } // search..bracketMatch
        expected.i32(0).i32(0).i32(0).i32(0xFFFF0000.toInt()).i32(3) // diagnosticError
        repeat(3) { expected.i32(0).i32(0).i32(0).i32(0).i32(0) } // warning/info/hint
        assertContentEquals(expected.build(), encoded)
        assertEquals(14 * 5 * 4, encoded.size)
    }

    @Test
    fun encodesDocumentHighlightsBatchAndLine() {
        assertContentEquals(
            Bytes().i32(2) // entries grouped by line
                .i32(0).i32(2).i32(4).i32(1).i32(1).i32(9).i32(1).i32(2) // line 0: READ, WRITE
                .i32(2).i32(1).i32(0).i32(3).i32(0) // line 2: TEXT
                .build(),
            encodeBatchDocumentHighlights(
                listOf(
                    CoreDocumentHighlight(0, 4, 5, kind = 1),
                    CoreDocumentHighlight(2, 0, 3),
                    CoreDocumentHighlight(0, 9, 10, kind = 2),
                ),
            ),
        )
        assertContentEquals(
            Bytes().i32(3).i32(1).i32(2).i32(4).i32(0).build(), // line, count, column, length, kind
            encodeLineDocumentHighlights(3, listOf(CoreDocumentHighlight(3, 2, 6))),
        )
        assertContentEquals(
            Bytes().i32(3).i32(0).build(),
            encodeLineDocumentHighlights(3, emptyList()),
        )
        assertFailsWith<IllegalArgumentException> {
            encodeLineDocumentHighlights(3, listOf(CoreDocumentHighlight(4, 0, 1)))
        }
    }

    @Test
    fun encodesGuides() {
        assertContentEquals(
            Bytes().i32(1).pos(0, 4).pos(5, 4).build(),
            encodeIndentGuides(listOf(CoreIndentGuide(CoreTextPosition(0, 4), CoreTextPosition(5, 4)))),
        )
        assertContentEquals(
            Bytes().i32(1).pos(1, 2).pos(6, 2).i32(2).pos(2, 6).pos(4, 6).build(),
            encodeBracketGuides(
                listOf(
                    CoreBracketGuide(
                        parent = CoreTextPosition(1, 2),
                        end = CoreTextPosition(6, 2),
                        children = listOf(CoreTextPosition(2, 6), CoreTextPosition(4, 6)),
                    ),
                ),
            ),
        )
        assertContentEquals(
            Bytes().i32(1).pos(0, 0).pos(9, 4).build(),
            encodeFlowGuides(listOf(CoreFlowGuide(CoreTextPosition(0, 0), CoreTextPosition(9, 4)))),
        )
        assertContentEquals(
            Bytes().i32(1).i32(3).i32(1).i32(20).i32(12).build(), // line, DOUBLE, count, text end
            encodeSeparatorGuides(listOf(CoreSeparatorGuide(line = 3, style = 1, count = 20, textEndColumn = 12))),
        )
        assertContentEquals(Bytes().i32(0).build(), encodeIndentGuides(emptyList()))
        assertFailsWith<IllegalArgumentException> {
            encodeSeparatorGuides(listOf(CoreSeparatorGuide(line = -1, count = 3, textEndColumn = 0)))
        }
    }

    @Test
    fun encodesSingleLineDecorationsReusingBatchLayouts() {
        assertContentEquals(
            Bytes().i32(2).i32(1).i32(1) // line, SEMANTIC layer, one span
                .i32(0).i32(3).i32(42) // column, length, styleId
                .build(),
            encodeLineSpans(2, SpanLayer.SEMANTIC, listOf(LayerSpan(SpanLayer.SEMANTIC, 2, 0, 3, 42))),
        )
        assertFailsWith<IllegalArgumentException> {
            encodeLineSpans(2, SpanLayer.SYNTAX, listOf(LayerSpan(SpanLayer.SEMANTIC, 2, 0, 3, 42)))
        }
        assertContentEquals(
            Bytes().i32(2).i32(1).i32(0).i32(5).i32(0).str(": Int").build(),
            encodeLineInlayHints(2, listOf(InlayHint(2, 5, ": Int"))),
        )
        assertContentEquals(
            Bytes().i32(0).i32(1).i32(9).str(" // done").build(),
            encodeLineGhostText(0, listOf(GhostText(0, 9, " // done"))),
        )
        assertContentEquals(
            Bytes().i32(0).i32(2).i32(7).i32(8).build(),
            encodeLineGutterIcons(0, listOf(GutterIcon(0, 7), GutterIcon(0, 8))),
        )
        // Command ids map to first-seen indexes within the payload.
        assertContentEquals(
            Bytes().i32(0).i32(3)
                .i32(0).i32(0).str("2 references")
                .i32(0).i32(1).str("run")
                .i32(0).i32(0).str("2 references")
                .build(),
            encodeLineCodeLens(
                0,
                listOf(
                    CodeLens(0, "2 references", "refs"),
                    CodeLens(0, "run", "run"),
                    CodeLens(0, "2 references", "refs"),
                ),
            ),
        )
        assertContentEquals(
            Bytes().i32(0).i32(1).i32(0).i32(3).str("https://example.com").build(),
            encodeLineLinks(0, listOf(EditorLink(0, 0, 3, "https://example.com"))),
        )
        assertContentEquals(
            Bytes().i32(0).i32(1).i32(4).i32(1).i32(1).build(), // column, length, WARNING
            encodeLineDiagnostics(0, listOf(Diagnostic(0, 4, 5, DiagnosticSeverity.WARNING, "unused"))),
        )
        // Empty list on a line clears that line's decorations.
        assertContentEquals(Bytes().i32(5).i32(0).build(), encodeLineDiagnostics(5, emptyList()))
        assertFailsWith<IllegalArgumentException> {
            encodeLineInlayHints(1, listOf(InlayHint(2, 0, "x")))
        }
        assertFailsWith<IllegalArgumentException> { encodeLineGhostText(-1, emptyList()) }
    }

    @Test
    fun encodesBatchTextStylesAndCharPairs() {
        assertContentEquals(
            Bytes().i32(2)
                .i32(10).i32(0xFF112233.toInt()).i32(0).i32(1) // id, color, background, BOLD
                .i32(11).i32(0xFF445566.toInt()).i32(0xFF000000.toInt()).i32(6) // ITALIC|STRIKETHROUGH
                .build(),
            encodeBatchTextStyles(
                listOf(
                    CoreBatchTextStyle(10, 0xFF112233.toInt(), fontStyle = 1),
                    CoreBatchTextStyle(11, 0xFF445566.toInt(), 0xFF000000.toInt(), fontStyle = 6),
                ),
            ),
        )
        assertFailsWith<IllegalArgumentException> {
            encodeBatchTextStyles(listOf(CoreBatchTextStyle(-1, 0)))
        }

        // u32 count, then opens, then closes (shim payload shape).
        assertContentEquals(
            hexBytes("03 00 00 00 28 00 00 00 7B 00 00 00 AB 00 00 00 29 00 00 00 7D 00 00 00 BB 00 00 00"),
            encodeCharPairs(
                listOf(
                    CoreCharPair('('.code, ')'.code),
                    CoreCharPair('{'.code, '}'.code),
                    CoreCharPair(0xAB, 0xBB),
                ),
            ),
        )
        assertContentEquals(hexBytes("00 00 00 00"), encodeCharPairs(emptyList()))
        assertFailsWith<IllegalArgumentException> { encodeCharPairs(listOf(CoreCharPair(0, ')'.code))) }
        assertFailsWith<IllegalArgumentException> { encodeCharPairs(listOf(CoreCharPair(0xD800, 0xDC00))) }
        assertFailsWith<IllegalArgumentException> { encodeCharPairs(listOf(CoreCharPair(0x110000, 0x110001))) }
    }
}

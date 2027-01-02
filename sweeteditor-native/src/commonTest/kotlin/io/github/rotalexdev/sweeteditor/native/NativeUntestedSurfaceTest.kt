package io.github.rotalexdev.sweeteditor.native

import io.github.rotalexdev.sweeteditor.core.CodeLens
import io.github.rotalexdev.sweeteditor.core.CoreBatchTextStyle
import io.github.rotalexdev.sweeteditor.core.CoreBracketGuide
import io.github.rotalexdev.sweeteditor.core.CoreDocumentHighlight
import io.github.rotalexdev.sweeteditor.core.CoreEditorRangeEffectStyles
import io.github.rotalexdev.sweeteditor.core.CoreFlowGuide
import io.github.rotalexdev.sweeteditor.core.CoreHandleConfig
import io.github.rotalexdev.sweeteditor.core.CoreImeOffsetRange
import io.github.rotalexdev.sweeteditor.core.CoreImeSelection
import io.github.rotalexdev.sweeteditor.core.CoreImeTextUpdateStep
import io.github.rotalexdev.sweeteditor.core.CoreIndentGuide
import io.github.rotalexdev.sweeteditor.core.CoreKeyBinding
import io.github.rotalexdev.sweeteditor.core.CoreKeyChord
import io.github.rotalexdev.sweeteditor.core.CorePoint
import io.github.rotalexdev.sweeteditor.core.CoreRangeEffectStyle
import io.github.rotalexdev.sweeteditor.core.CoreSeparatorGuide
import io.github.rotalexdev.sweeteditor.core.CoreTabStopGroup
import io.github.rotalexdev.sweeteditor.core.CoreTextEdit
import io.github.rotalexdev.sweeteditor.core.CoreTextPosition
import io.github.rotalexdev.sweeteditor.core.CoreTextRange
import io.github.rotalexdev.sweeteditor.core.CompletionTextEdit
import io.github.rotalexdev.sweeteditor.core.Diagnostic
import io.github.rotalexdev.sweeteditor.core.EditorBuiltinCommand
import io.github.rotalexdev.sweeteditor.core.KeyChord
import io.github.rotalexdev.sweeteditor.core.Selection
import io.github.rotalexdev.sweeteditor.core.editorKeymap
import io.github.rotalexdev.sweeteditor.core.DiagnosticSeverity
import io.github.rotalexdev.sweeteditor.core.EditorDecorations
import io.github.rotalexdev.sweeteditor.core.EditorLink
import io.github.rotalexdev.sweeteditor.core.GhostText
import io.github.rotalexdev.sweeteditor.core.GutterIcon
import io.github.rotalexdev.sweeteditor.core.InlayHint
import io.github.rotalexdev.sweeteditor.core.LayerSpan
import io.github.rotalexdev.sweeteditor.core.ScrollbarConfig
import io.github.rotalexdev.sweeteditor.core.ScrollbarMode
import io.github.rotalexdev.sweeteditor.core.SpanLayer
import io.github.rotalexdev.sweeteditor.core.decodeEditorActionResult
import io.github.rotalexdev.sweeteditor.core.decodeImeState
import io.github.rotalexdev.sweeteditor.core.decodeImeTextContext
import io.github.rotalexdev.sweeteditor.core.encodeBatchDocumentHighlights
import io.github.rotalexdev.sweeteditor.core.encodeBatchTextStyles
import io.github.rotalexdev.sweeteditor.core.encodeBracketGuides
import io.github.rotalexdev.sweeteditor.core.encodeFlowGuides
import io.github.rotalexdev.sweeteditor.core.encodeGestureEvent
import io.github.rotalexdev.sweeteditor.core.encodeHandleConfig
import io.github.rotalexdev.sweeteditor.core.encodeImeTextUpdateBatch
import io.github.rotalexdev.sweeteditor.core.encodeIndentGuides
import io.github.rotalexdev.sweeteditor.core.encodeKeymap
import io.github.rotalexdev.sweeteditor.core.encodeLineCodeLens
import io.github.rotalexdev.sweeteditor.core.encodeLineDiagnostics
import io.github.rotalexdev.sweeteditor.core.encodeLineDocumentHighlights
import io.github.rotalexdev.sweeteditor.core.encodeLineGhostText
import io.github.rotalexdev.sweeteditor.core.encodeLineGutterIcons
import io.github.rotalexdev.sweeteditor.core.encodeLineInlayHints
import io.github.rotalexdev.sweeteditor.core.encodeLineLinks
import io.github.rotalexdev.sweeteditor.core.encodeLineSpans
import io.github.rotalexdev.sweeteditor.core.encodeRangeEffectStyles
import io.github.rotalexdev.sweeteditor.core.encodeScrollbarConfig
import io.github.rotalexdev.sweeteditor.core.encodeSearchRequest
import io.github.rotalexdev.sweeteditor.core.encodeSeparatorGuides
import io.github.rotalexdev.sweeteditor.core.encodeStartLinkedEditing
import io.github.rotalexdev.sweeteditor.core.encodeTextEdits
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class SurfaceFakeMeasurer : NativeTextMeasurer {
    override fun measureTextWidth(text: String, fontStyle: Int): Float = text.length * 8f
    override fun measureInlayHintWidth(text: String): Float = text.length * 8f
    override fun measureIconWidth(iconId: Int): Float = 8f
    override fun fontMetrics(): FloatArray = floatArrayOf(-11f, 3f)
}

/**
 * Coverage for the linked core surface that no commonTest exercised:
 * the payload-command families other than IME commands and bracket
 * pairs, cursor moves right/up/down, [NativeEditorSession.setSelection],
 * the standalone document bridge, and the direct dispatch members
 * (`setDecorationBatch`, `setMaxGutterIcons`, `setScrollbarConfig`,
 * `searchAction`, `searchStatePayload`) that higher-level helpers
 * otherwise cover only indirectly. Every assertion observes the
 * effect through the public API (text, cursor, selection, render
 * model, queries), not just a non-null action payload.
 */
class NativeUntestedSurfaceTest {

    /** Session on the real core, or null when this target has none loaded. */
    private fun session(text: String): NativeEditorSession? {
        val load = SweetEditorNative.load()
        val created = try {
            createNativeEditorSession(text, SurfaceFakeMeasurer())
        } catch (e: IllegalStateException) {
            assertTrue(!load.available, "session threw but load reported available: ${load.detail}")
            return null
        }
        assertNotNull(created)
        created.setViewport(800, 600)
        return created
    }

    @Test
    fun documentBridgeRoundTripsStandaloneDocument() {
        val bridge = nativeBridge()
        if (!bridge.available) {
            // No compiled core linked/preloaded on this target: the
            // bridge must degrade to 0/null, never crash.
            assertEquals(0L, bridge.createDocument("x"))
            assertNull(bridge.documentText(0L))
            bridge.freeDocument(0L)
            return
        }
        val handle = bridge.createDocument("héllo\nwörld")
        assertTrue(handle != 0L, "bridge must create a native document")
        try {
            assertEquals("héllo\nwörld", bridge.documentText(handle))
        } finally {
            bridge.freeDocument(handle)
        }
    }

    @Test
    fun moveCursorDirectionsAndSetSelectionReachCore() {
        val s = session("val x = 1\nval y = 2\nval z = 3") ?: return
        s.use {
            it.setCursor(1, 2)
            it.moveCursor(1, false) // right
            assertEquals(1, it.cursorLine)
            assertEquals(3, it.cursorColumn)
            it.moveCursor(2, false) // up
            assertEquals(0, it.cursorLine)
            assertEquals(3, it.cursorColumn)
            it.moveCursor(3, false) // down
            assertEquals(1, it.cursorLine)
            assertEquals(3, it.cursorColumn)
            // Extending right grows the selection from the anchor.
            it.moveCursor(1, true)
            assertContentEquals(intArrayOf(1, 3, 1, 4), it.selection)
            assertEquals(" ", it.selectedText())

            it.setSelection(0, 1, 1, 2)
            assertContentEquals(intArrayOf(0, 1, 1, 2), it.selection)
            assertEquals("al x = 1\nva", it.selectedText())
        }
    }

    @Test
    fun singleLineDecorationsRenderAndClearPerFamily() {
        val s = session("val x = 1\nval y = 2") ?: return
        s.use {
            // Batch style registration, then a single-line semantic span
            // referencing it: the run must carry the registered color.
            assertNotNull(
                it.registerBatchTextStyles(
                    encodeBatchTextStyles(listOf(CoreBatchTextStyle(42, 0xFFFF0000.toInt()))),
                ),
            )
            assertNotNull(
                it.setLineSpans(
                    encodeLineSpans(
                        0,
                        SpanLayer.SEMANTIC,
                        listOf(LayerSpan(SpanLayer.SEMANTIC, 0, 0, 3, 42)),
                    ),
                ),
            )
            var model = assertNotNull(it.renderModel())
            val keyword = model.lines[0].runs.first { run -> run.text == "val" }
            assertEquals(0xFFFF0000.toInt(), keyword.color, "semantic span style must resolve")

            assertNotNull(it.setLineInlayHints(encodeLineInlayHints(0, listOf(InlayHint(0, 5, ": Int")))))
            assertNotNull(
                it.setLinePhantomTexts(encodeLineGhostText(1, listOf(GhostText(1, 9, " // done")))),
            )
            it.setMaxGutterIcons(1)
            assertNotNull(it.setLineGutterIcons(encodeLineGutterIcons(0, listOf(GutterIcon(0, 7)))))
            assertNotNull(
                it.setLineCodeLens(encodeLineCodeLens(0, listOf(CodeLens(0, "2 references", "refs")))),
            )
            assertNotNull(
                it.setLineLinks(
                    encodeLineLinks(0, listOf(EditorLink(0, 0, 3, "https://example.com"))),
                ),
            )

            model = assertNotNull(it.renderModel())
            val runTexts = model.lines.flatMap { line -> line.runs }.map { run -> run.text }
            assertTrue(": Int" in runTexts, "inlay hint must render: $runTexts")
            assertTrue(" // done" in runTexts, "phantom text must render: $runTexts")
            assertEquals(1, model.maxGutterIcons)
            assertEquals(listOf(7), model.gutterIcons.map { icon -> icon.iconId })
            assertEquals(0, model.gutterIcons.single().logicalLine)
            // CodeLens renders as its own row kind (2) above the line.
            val lensRow = model.lines.first { line -> line.kind == 2 }
            assertTrue(lensRow.runs.any { run -> run.text == "2 references" }, "codelens: $lensRow")
            assertEquals("https://example.com", it.linkTargetAt(0, 1))

            // Direct per-family clears through setDecorationBatch(null).
            it.setDecorationBatch(DecorationBatchKind.INLAY_HINTS, null)
            it.setDecorationBatch(DecorationBatchKind.PHANTOM_TEXTS, null)
            it.setDecorationBatch(DecorationBatchKind.GUTTER_ICONS, null)
            it.setDecorationBatch(DecorationBatchKind.CODE_LENS, null)
            it.setDecorationBatch(DecorationBatchKind.LINKS, null)
            model = assertNotNull(it.renderModel())
            val clearedTexts = model.lines.flatMap { line -> line.runs }.map { run -> run.text }
            assertTrue(": Int" !in clearedTexts, "cleared inlay hint must not render")
            assertTrue(" // done" !in clearedTexts, "cleared phantom text must not render")
            assertTrue(model.gutterIcons.isEmpty(), "cleared gutter icons must not render")
            assertTrue(model.lines.none { line -> line.kind == 2 }, "cleared codelens row must go")
            assertEquals("", it.linkTargetAt(0, 1) ?: "")
            assertEquals(2, model.lines.size)
        }
    }

    @Test
    fun semanticAndOverlayBatchSpansRenderThroughApplyDecorations() {
        val s = session("val x = 1") ?: return
        s.use {
            it.registerTextStyle(51, 0xFF00FF00.toInt(), 0, 0)
            it.registerTextStyle(52, 0xFF0000FF.toInt(), 0, 0)
            it.applyDecorations(
                EditorDecorations(
                    spans = listOf(
                        LayerSpan(SpanLayer.SEMANTIC, 0, 0, 3, 51),
                        LayerSpan(SpanLayer.OVERLAY, 0, 4, 5, 52),
                    ),
                ),
            )
            val runs = assertNotNull(it.renderModel()).lines[0].runs
            assertEquals(
                0xFF00FF00.toInt(),
                runs.first { run -> run.text == "val" }.color,
                "semantic batch span must render: $runs",
            )
            assertEquals(
                0xFF0000FF.toInt(),
                runs.first { run -> run.text == "x" }.color,
                "overlay batch span must render: $runs",
            )
        }
    }

    @Test
    fun documentHighlightsDiagnosticsAndRangeEffectStylesRender() {
        val s = session("val x = 1\nval y = x") ?: return
        s.use {
            // Range effects only paint once their style is non-default,
            // so set styles first, then the ranges that use them.
            assertNotNull(
                it.setRangeEffectStyles(
                    encodeRangeEffectStyles(
                        CoreEditorRangeEffectStyles(
                            selection = CoreRangeEffectStyle(backgroundColor = 0xFF112233.toInt()),
                            documentHighlightText =
                                CoreRangeEffectStyle(backgroundColor = 0xFF101010.toInt()),
                            documentHighlightRead =
                                CoreRangeEffectStyle(backgroundColor = 0xFF202020.toInt()),
                            documentHighlightWrite =
                                CoreRangeEffectStyle(backgroundColor = 0xFF303030.toInt()),
                            diagnosticError = CoreRangeEffectStyle(
                                underlineColor = 0xFFFF0000.toInt(),
                                underlineStyle = 3,
                            ),
                        ),
                    ),
                ),
            )
            assertNotNull(
                it.setBatchDocumentHighlights(
                    encodeBatchDocumentHighlights(
                        listOf(
                            CoreDocumentHighlight(0, 4, 5, kind = 2), // WRITE
                            CoreDocumentHighlight(1, 8, 9, kind = 1), // READ
                        ),
                    ),
                ),
            )
            var effects = assertNotNull(it.renderModel()).rangeEffects
            // Effect kinds: 4=DOCUMENT_HIGHLIGHT_READ, 5=..._WRITE.
            assertEquals(
                mapOf(5 to 0xFF303030.toInt(), 4 to 0xFF202020.toInt()),
                effects.associate { effect -> effect.kind to effect.backgroundColor },
                "batch document highlights: $effects",
            )

            // Single-line set replaces that line only; the other line's
            // highlight survives. Kind 3=DOCUMENT_HIGHLIGHT_TEXT.
            assertNotNull(
                it.setLineDocumentHighlights(
                    encodeLineDocumentHighlights(0, listOf(CoreDocumentHighlight(0, 0, 3, kind = 0))),
                ),
            )
            effects = assertNotNull(it.renderModel()).rangeEffects
            assertEquals(
                mapOf(3 to 0xFF101010.toInt(), 4 to 0xFF202020.toInt()),
                effects.associate { effect -> effect.kind to effect.backgroundColor },
                "line document highlights: $effects",
            )

            assertNotNull(
                it.setLineDiagnostics(
                    encodeLineDiagnostics(
                        0,
                        listOf(Diagnostic(0, 0, 3, DiagnosticSeverity.ERROR, "boom")),
                    ),
                ),
            )
            effects = assertNotNull(it.renderModel()).rangeEffects
            val diagnostic = effects.first { effect -> effect.kind == 10 } // DIAGNOSTIC_ERROR
            assertEquals(0xFFFF0000.toInt(), diagnostic.underlineColor)
            assertEquals(3, diagnostic.underlineStyle)

            // Selection effect carries the configured background.
            it.setSelection(0, 0, 0, 3)
            effects = assertNotNull(it.renderModel()).rangeEffects
            assertEquals(
                0xFF112233.toInt(),
                effects.first { effect -> effect.kind == 0 }.backgroundColor,
            )

            // Direct diagnostics clear drops the diagnostic effect only.
            it.setDecorationBatch(DecorationBatchKind.DIAGNOSTICS, null)
            effects = assertNotNull(it.renderModel()).rangeEffects
            assertTrue(effects.none { effect -> effect.kind == 10 }, "diagnostic cleared: $effects")
        }
    }

    @Test
    fun guidesRenderAndClear() {
        val s = session("fun f() {\n    val x = 1\n    val y = 2\n}") ?: return
        s.use {
            assertNotNull(
                it.setIndentGuides(
                    encodeIndentGuides(
                        listOf(CoreIndentGuide(CoreTextPosition(1, 4), CoreTextPosition(3, 4))),
                    ),
                ),
            )
            var segments = assertNotNull(it.renderModel()).guideSegments
            assertTrue(segments.isNotEmpty(), "indent guide must render")
            assertTrue(segments.all { segment -> segment.type == 0 }, "indent type: $segments")
            it.clearGuides()
            assertTrue(assertNotNull(it.renderModel()).guideSegments.isEmpty())

            assertNotNull(
                it.setBracketGuides(
                    encodeBracketGuides(
                        listOf(
                            CoreBracketGuide(
                                parent = CoreTextPosition(0, 8),
                                end = CoreTextPosition(3, 0),
                                children = listOf(CoreTextPosition(1, 4)),
                            ),
                        ),
                    ),
                ),
            )
            segments = assertNotNull(it.renderModel()).guideSegments
            assertTrue(segments.isNotEmpty(), "bracket guide must render")
            assertTrue(segments.all { segment -> segment.type == 1 }, "bracket type: $segments")
            it.clearGuides()
            assertTrue(assertNotNull(it.renderModel()).guideSegments.isEmpty())

            assertNotNull(
                it.setFlowGuides(
                    encodeFlowGuides(
                        listOf(CoreFlowGuide(CoreTextPosition(0, 0), CoreTextPosition(3, 0))),
                    ),
                ),
            )
            segments = assertNotNull(it.renderModel()).guideSegments
            assertTrue(segments.isNotEmpty(), "flow guide must render")
            assertTrue(segments.all { segment -> segment.type == 2 }, "flow type: $segments")
            assertTrue(segments.any { segment -> segment.arrowEnd }, "flow guide ends in arrow")
            it.clearGuides()
            assertTrue(assertNotNull(it.renderModel()).guideSegments.isEmpty())

            assertNotNull(
                it.setSeparatorGuides(
                    encodeSeparatorGuides(
                        listOf(CoreSeparatorGuide(line = 3, style = 1, count = 20, textEndColumn = 1)),
                    ),
                ),
            )
            segments = assertNotNull(it.renderModel()).guideSegments
            assertTrue(segments.isNotEmpty(), "separator guide must render")
            assertTrue(segments.all { segment -> segment.type == 3 }, "separator type: $segments")
            it.clearGuides()
            assertTrue(assertNotNull(it.renderModel()).guideSegments.isEmpty())
        }
    }

    @Test
    fun handleConfigAndScrollbarConfigReachCore() {
        val s = session((1..100).joinToString("\n") { line -> "line $line" }) ?: return
        s.use {
            val handleResult = assertNotNull(
                it.setHandleConfig(encodeHandleConfig(CoreHandleConfig.Default)),
            )
            assertTrue(decodeEditorActionResult(handleResult).handled, "handle config handled")

            it.renderModel()
            it.setScrollbarConfig(encodeScrollbarConfig(ScrollbarConfig(mode = ScrollbarMode.NEVER)))
            assertFalse(
                assertNotNull(it.renderModel()).verticalScrollbar.visible,
                "NEVER scrollbar must hide the vertical bar",
            )
            it.setScrollbarConfig(encodeScrollbarConfig(ScrollbarConfig(mode = ScrollbarMode.ALWAYS)))
            assertTrue(
                assertNotNull(it.renderModel()).verticalScrollbar.visible,
                "ALWAYS scrollbar must show the vertical bar on a long document",
            )
        }
    }

    @Test
    fun applyTextEditsIsOneUndoableOperation() {
        val s = session("val x = 1\nval y = 2") ?: return
        s.use {
            val result = assertNotNull(
                it.applyTextEdits(
                    encodeTextEdits(
                        listOf(
                            CoreTextEdit(
                                CoreTextRange(CoreTextPosition(0, 4), CoreTextPosition(0, 5)),
                                "a",
                            ),
                            CoreTextEdit(
                                CoreTextRange(CoreTextPosition(1, 4), CoreTextPosition(1, 5)),
                                "b",
                            ),
                        ),
                    ),
                ),
            )
            assertTrue(decodeEditorActionResult(result).handled)
            assertEquals("val a = 1\nval b = 2", it.text)
            it.undo()
            assertEquals("val x = 1\nval y = 2", it.text, "one undo must revert both edits")
            assertFalse(it.canUndo())
            it.redo()
            assertEquals("val a = 1\nval b = 2", it.text)
        }
    }

    @Test
    fun startLinkedEditingSelectsTabStops() {
        val s = session("for (i in xs) { use(i) }") ?: return
        s.use {
            // Tab stop 1 covers both `i` occurrences (columns 5 and 20);
            // group 0 is the final caret at the end (column 24).
            val result = assertNotNull(
                it.startLinkedEditing(
                    encodeStartLinkedEditing(
                        listOf(
                            CoreTabStopGroup(
                                index = 1,
                                ranges = listOf(
                                    CoreTextRange(CoreTextPosition(0, 5), CoreTextPosition(0, 6)),
                                    CoreTextRange(CoreTextPosition(0, 20), CoreTextPosition(0, 21)),
                                ),
                                defaultText = "i",
                            ),
                            CoreTabStopGroup(
                                index = 0,
                                ranges = listOf(
                                    CoreTextRange(CoreTextPosition(0, 24), CoreTextPosition(0, 24)),
                                ),
                            ),
                        ),
                    ),
                ),
            )
            assertTrue(decodeEditorActionResult(result).handled)
            assertTrue(it.isInLinkedEditing(), "linked editing must be active")
            assertContentEquals(intArrayOf(0, 5, 0, 6), it.selection)

            it.linkedEditingNext()
            assertTrue(it.isInLinkedEditing())
            assertEquals(24, it.cursorColumn, "next tab stop is the final caret")

            it.linkedEditingPrev()
            assertContentEquals(intArrayOf(0, 5, 0, 6), it.selection)

            it.cancelLinkedEditing()
            assertFalse(it.isInLinkedEditing())
        }
    }

    @Test
    fun gestureMouseDownPlacesCursorAndWheelScrolls() {
        val s = session("val x = 1\nval y = 2\nval z = 3") ?: return
        s.use {
            it.renderModel()
            val rect = assertNotNull(it.positionRect(1, 4))
            // MOUSE_DOWN = 7 at the geometry the core itself reported
            // for (1, 4) must place the cursor exactly there.
            val down = assertNotNull(
                it.handleGestureEvent(
                    encodeGestureEvent(7, listOf(CorePoint(rect[0] + 1f, rect[1] + 2f))),
                ),
            )
            val downResult = decodeEditorActionResult(down)
            assertTrue(downResult.handled, "mouse down handled")
            assertEquals(7, downResult.gestureEventType)
            assertEquals(CoreTextPosition(1, 4), downResult.cursorAfter)
            assertEquals(1, it.cursorLine)
            assertEquals(4, it.cursorColumn)
        }

        val long = session((1..100).joinToString("\n") { line -> "line $line" }) ?: return
        long.use {
            it.renderModel()
            // MOUSE_WHEEL = 10, negative delta scrolls down.
            val wheel = assertNotNull(
                it.handleGestureEvent(
                    encodeGestureEvent(10, listOf(CorePoint(100f, 100f)), wheelY = -120f),
                ),
            )
            val wheelResult = decodeEditorActionResult(wheel)
            assertTrue(wheelResult.handled, "wheel handled")
            assertEquals(10, wheelResult.gestureEventType)
            assertTrue(
                wheelResult.scrollYAfter > wheelResult.scrollYBefore,
                "wheel must scroll: ${wheelResult.scrollYBefore} -> ${wheelResult.scrollYAfter}",
            )
            assertEquals(wheelResult.scrollYAfter, assertNotNull(it.renderModel()).scrollY)
        }
    }

    @Test
    fun setKeymapRemapsChordToBuiltinCommand() {
        val s = session("val x = 1\nval y = 2") ?: return
        s.use {
            it.setCursor(0, 0)
            // Ctrl+K -> SELECT_ALL (builtin command 17).
            assertNotNull(
                it.setKeymap(
                    encodeKeymap(
                        listOf(CoreKeyBinding(CoreKeyChord(modifiers = 2, keyCode = 75), command = 17)),
                    ),
                ),
            )
            val result = assertNotNull(it.handleKeyEvent(keyCode = 75, text = null, modifiers = 2))
            val decoded = decodeEditorActionResult(result)
            assertTrue(decoded.handled, "remapped chord handled")
            assertEquals(17, decoded.command, "keymap must resolve to SELECT_ALL")
            assertContentEquals(intArrayOf(0, 0, 1, 9), it.selection)
            assertEquals(it.text, it.selectedText())
        }
    }

    @Test
    fun typedKeymapTwoChordAndCustomCommandResolve() {
        val s = session("val x = 1\nval y = 2") ?: return
        s.use {
            it.setCursor(0, 0)
            val keymap = editorKeymap {
                bind(KeyChord.ctrl('K'), KeyChord.ctrl('A'), EditorBuiltinCommand.SELECT_ALL)
                bindCustom(KeyChord.ctrlShift('P'), commandId = 100)
            }
            assertNotNull(it.setKeymap(keymap.encode()))
            // First chord alone executes nothing yet.
            val first = assertNotNull(it.handleKeyEvent(keyCode = 75, text = null, modifiers = 2))
            decodeEditorActionResult(first)
            assertEquals("", it.selectedText())
            val second = assertNotNull(it.handleKeyEvent(keyCode = 65, text = null, modifiers = 2))
            assertEquals(17, decodeEditorActionResult(second).command)
            assertEquals(it.text, it.selectedText())
            // Host-defined id comes back unexecuted.
            val custom = assertNotNull(it.handleKeyEvent(keyCode = 80, text = null, modifiers = 3))
            assertEquals(100, decodeEditorActionResult(custom).command)
        }
    }

    @Test
    fun completionTextEditPlusAdditionalIsOneUndo() {
        val s = session("pri") ?: return
        s.use {
            it.setCursor(0, 3)
            val main = CompletionTextEdit(Selection(0, 0, 0, 3), "println()")
            val additional = CompletionTextEdit(Selection(0, 0, 0, 0), "import x\n")
            fun core(edit: CompletionTextEdit) = CoreTextEdit(
                CoreTextRange(
                    CoreTextPosition(edit.range.startLine, edit.range.startCol),
                    CoreTextPosition(edit.range.endLine, edit.range.endCol),
                ),
                edit.newText,
            )
            val result = assertNotNull(
                it.applyTextEdits(encodeTextEdits(listOf(core(main), core(additional)))),
            )
            assertTrue(decodeEditorActionResult(result).handled)
            assertEquals("import x\nprintln()", it.text)
            it.undo()
            assertEquals("pri", it.text, "one undo must revert main + additional edits")
        }
    }

    @Test
    fun imeTextUpdatesApplyThroughEditingBuffer() {
        val s = session("hello") ?: return
        s.use {
            it.setCursor(0, 5)
            // Mutation model 1 = TEXT_UPDATE; the step must be built
            // from the core's editing-buffer context (source 2).
            val state = decodeImeState(assertNotNull(it.imeBeginSession(mutationModel = 1)))
            assertEquals(0, state.resultCode)
            assertTrue(state.sessionId != 0L)
            val context = decodeImeTextContext(
                assertNotNull(
                    it.imeContextPayload(state.sessionId, source = 2, startUtf16 = 0, lengthUtf16 = -1),
                ),
            )
            assertEquals(0, context.resultCode)
            assertEquals("hello", context.text)
            val caret = context.selection.activeUtf16
            assertEquals(5L, caret)

            val result = assertNotNull(
                it.imeApplyTextUpdates(
                    encodeImeTextUpdateBatch(
                        sessionId = state.sessionId,
                        expectedStateRevision = state.stateRevision,
                        steps = listOf(
                            CoreImeTextUpdateStep(
                                oldText = context.text,
                                // Coordinate space 1 = EDITING_BUFFER.
                                patchRange = CoreImeOffsetRange(1, caret, caret),
                                replacementText = "!",
                                selectionAfter = CoreImeSelection(1, caret + 1, caret + 1, 0),
                                compositionAfter = CoreImeOffsetRange(1, caret, caret + 1),
                            ),
                        ),
                    ),
                ),
            )
            val decoded = decodeEditorActionResult(result)
            assertTrue(decoded.handled, "text update handled")
            assertEquals(0, decoded.imeState.resultCode, "text update must not be rejected")
            assertEquals("hello!", it.text)
            it.imeEndSession(state.sessionId)
        }
    }

    @Test
    fun searchActionAndStatePayloadDirectDispatch() {
        val s = session("val x = 1\nval y = 2") ?: return
        s.use {
            it.searchAction(SearchActionKind.SEARCH, encodeSearchRequest("val"))
            val payload = assertNotNull(it.searchStatePayload())
            assertTrue(payload.isNotEmpty(), "search state payload must not be empty")
            val state = assertNotNull(it.searchState())
            assertEquals("val", state.pattern)
            assertEquals(2, state.matchCount)

            it.searchAction(SearchActionKind.CLEAR, null)
            val cleared = it.searchState()
            assertTrue(
                cleared == null || cleared.matchCount == 0,
                "direct CLEAR must drop matches: $cleared",
            )
        }
    }
}

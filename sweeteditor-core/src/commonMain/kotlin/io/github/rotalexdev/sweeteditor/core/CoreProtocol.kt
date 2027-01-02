package io.github.rotalexdev.sweeteditor.core

/**
 * Wire codec for the native core's `EditorRenderModel` protocol.
 *
 * The native core serializes little-endian with no padding: booleans and
 * enums as `i32`, list and string lengths as `u32`, floats as raw `f32`
 * bits, and strings as UTF-8 bytes. Decoding mirrors the field order of
 * the core's `write()` functions exactly, so any protocol drift fails on
 * the exact-consumption check instead of silently misaligning fields.
 */

/** One styled text run inside a [CoreVisualLine]; [type] is the core's `VisualRunType` ordinal. */
public data class CoreVisualRun(
    public val type: Int,
    public val x: Float,
    public val y: Float,
    public val text: String,
    public val color: Int,
    public val backgroundColor: Int,
    public val fontStyle: Int,
    public val iconId: Int,
    public val colorValue: Int,
    public val width: Float,
    public val padding: Float,
    public val margin: Float,
    public val active: Boolean,
)

/** One visible row; [kind] and [foldState] are the core's enum ordinals. */
public data class CoreVisualLine(
    public val logicalLine: Int,
    public val wrapIndex: Int,
    public val lineNumberX: Float,
    public val lineNumberY: Float,
    public val runs: List<CoreVisualRun>,
    public val kind: Int,
    public val ownsGutterSemantics: Boolean,
    public val foldState: Int,
    public val lineNumber: Int,
    public val lineBackgroundColor: Int,
    public val gutterBackgroundColor: Int,
)

/** Cursor document position plus its resolved screen geometry. */
public data class CoreCursor(
    public val line: Int,
    public val column: Int,
    public val x: Float,
    public val y: Float,
    public val height: Float,
    public val visible: Boolean,
    public val showDragger: Boolean,
)

/** Selection drag handle anchored at ([x], [y]), the bottom-center of the cursor line. */
public data class CoreSelectionHandle(
    public val x: Float,
    public val y: Float,
    public val height: Float,
    public val visible: Boolean,
)

/** One resolved range highlight; [kind] and [underlineStyle] are the core's enum ordinals. */
public data class CoreRangeEffect(
    public val x: Float,
    public val y: Float,
    public val width: Float,
    public val height: Float,
    public val kind: Int,
    public val foregroundColor: Int,
    public val backgroundColor: Int,
    public val borderColor: Int,
    public val underlineColor: Int,
    public val underlineStyle: Int,
)

/** One code-structure guide segment; [direction], [type] and [style] are the core's enum ordinals. */
public data class CoreGuideSegment(
    public val direction: Int,
    public val type: Int,
    public val style: Int,
    public val startX: Float,
    public val startY: Float,
    public val endX: Float,
    public val endY: Float,
    public val arrowEnd: Boolean,
)

/** One gutter icon with fully resolved geometry, so renderers need no layout of their own. */
public data class CoreGutterIcon(
    public val logicalLine: Int,
    public val iconId: Int,
    public val x: Float,
    public val y: Float,
    public val width: Float,
    public val height: Float,
)

/** One gutter fold toggle; [foldState] is the core's `FoldState` ordinal. */
public data class CoreFoldMarker(
    public val logicalLine: Int,
    public val foldState: Int,
    public val x: Float,
    public val y: Float,
    public val width: Float,
    public val height: Float,
)

/** One scrollbar axis with resolved track and thumb rectangles. */
public data class CoreScrollbar(
    public val visible: Boolean,
    public val alpha: Float,
    public val thumbActive: Boolean,
    public val trackX: Float,
    public val trackY: Float,
    public val trackWidth: Float,
    public val trackHeight: Float,
    public val thumbX: Float,
    public val thumbY: Float,
    public val thumbWidth: Float,
    public val thumbHeight: Float,
)

/**
 * Fully resolved frame from the native core: geometry is final, so a
 * renderer only draws. [currentLineRenderMode] and [pointerCursorType]
 * are the core's enum ordinals, kept raw so new core values never break
 * decoding.
 */
public data class CoreRenderModel(
    public val splitX: Float,
    public val splitLineVisible: Boolean,
    public val scrollX: Float,
    public val scrollY: Float,
    public val viewportWidth: Float,
    public val viewportHeight: Float,
    public val currentLineX: Float,
    public val currentLineY: Float,
    public val currentLineRenderMode: Int,
    public val lines: List<CoreVisualLine>,
    public val cursor: CoreCursor,
    public val rangeEffects: List<CoreRangeEffect>,
    public val selectionStartHandle: CoreSelectionHandle,
    public val selectionEndHandle: CoreSelectionHandle,
    public val guideSegments: List<CoreGuideSegment>,
    public val maxGutterIcons: Int,
    public val gutterIcons: List<CoreGutterIcon>,
    public val foldMarkers: List<CoreFoldMarker>,
    public val verticalScrollbar: CoreScrollbar,
    public val horizontalScrollbar: CoreScrollbar,
    public val gutterSticky: Boolean,
    public val gutterVisible: Boolean,
    public val pointerCursorType: Int,
)

/**
 * Decodes one `EditorRenderModel` payload.
 *
 * Requires exact consumption: truncated input, implausible counts, and
 * trailing bytes all throw [IllegalArgumentException], because a partial
 * or shifted frame would render wrong geometry instead of failing loudly.
 */
public fun decodeCoreRenderModel(bytes: ByteArray): CoreRenderModel {
    val reader = CoreReader(bytes)
    val model = CoreRenderModel(
        splitX = reader.f32(),
        splitLineVisible = reader.bool(),
        scrollX = reader.f32(),
        scrollY = reader.f32(),
        viewportWidth = reader.f32(),
        viewportHeight = reader.f32(),
        currentLineX = reader.f32(),
        currentLineY = reader.f32(),
        currentLineRenderMode = reader.i32(),
        lines = reader.list { visualLine() },
        cursor = reader.cursor(),
        rangeEffects = reader.list { rangeEffect() },
        selectionStartHandle = reader.selectionHandle(),
        selectionEndHandle = reader.selectionHandle(),
        guideSegments = reader.list { guideSegment() },
        maxGutterIcons = reader.i32(),
        gutterIcons = reader.list { gutterIcon() },
        foldMarkers = reader.list { foldMarker() },
        verticalScrollbar = reader.scrollbar(),
        horizontalScrollbar = reader.scrollbar(),
        gutterSticky = reader.bool(),
        gutterVisible = reader.bool(),
        pointerCursorType = reader.i32(),
    )
    require(reader.remaining == 0) {
        "CoreRenderModel payload has ${reader.remaining} trailing byte(s)"
    }
    return model
}

/**
 * Encodes a `SetBatchLineSpansPayload` on span layer 0 (syntax).
 *
 * Spans are grouped by line in first-seen order; each becomes a core
 * `StyleSpan(column, length, style_id)`, where [styleId] maps a token
 * kind to a style previously registered with the core.
 */
public fun encodeBatchLineSpans(spans: List<SyntaxSpan>, styleId: (TokenKind) -> Int): ByteArray {
    val byLine = LinkedHashMap<Int, MutableList<SyntaxSpan>>()
    for (span in spans) {
        require(span.line >= 0 && span.start >= 0 && span.end >= span.start) {
            "Invalid syntax span: $span"
        }
        byLine.getOrPut(span.line) { mutableListOf() }.add(span)
    }
    val writer = CoreWriter()
    writer.i32(0)
    writer.u32(byLine.size)
    for ((line, lineSpans) in byLine) {
        writer.u32(line)
        writer.u32(lineSpans.size)
        for (span in lineSpans) {
            val id = styleId(span.kind)
            require(id >= 0) { "Style id must be non-negative, was $id for ${span.kind}" }
            writer.u32(span.start)
            writer.u32(span.end - span.start)
            writer.u32(id)
        }
    }
    return writer.toByteArray()
}

/**
 * Encodes a `SetFoldRegionsPayload`: a list of
 * `FoldRegion(start_line, end_line, collapsed)` where the collapsed flag
 * is a single byte, unlike the `i32` booleans of the render model.
 */
public fun encodeFoldRegions(folds: List<FoldRange>, collapsed: Set<Int>): ByteArray {
    val writer = CoreWriter()
    writer.u32(folds.size)
    for (fold in folds) {
        require(fold.startLine >= 0 && fold.endLine >= fold.startLine) {
            "Invalid fold range: $fold"
        }
        writer.u32(fold.startLine)
        writer.u32(fold.endLine)
        writer.u8(if (fold.startLine in collapsed) 1 else 0)
    }
    return writer.toByteArray()
}

/**
 * Encodes host [LayerSpan]s for one [SpanLayer] as a
 * `SetBatchLineSpansPayload`. Style ids are host-registered through the
 * session's `registerTextStyle`; setting a line replaces that
 * line+layer's previous spans in the core.
 */
public fun encodeBatchLayerSpans(spans: List<LayerSpan>): ByteArray {
    val layer = spans.firstOrNull()?.layer ?: SpanLayer.SYNTAX
    require(spans.all { it.layer == layer }) {
        "encodeBatchLayerSpans takes one layer per payload; group by layer first"
    }
    val writer = CoreWriter()
    writer.i32(layer.ordinal)
    writer.batchByLine(spans, { it.line }) { span ->
        require(span.line >= 0 && span.start >= 0 && span.end >= span.start && span.styleId >= 0) {
            "Invalid layer span: $span"
        }
        u32(span.start)
        u32(span.end - span.start)
        u32(span.styleId)
    }
    return writer.toByteArray()
}

/** Encodes a `SetBatchLineInlayHintsPayload` (`InlayHint` items). */
public fun encodeBatchInlayHints(hints: List<InlayHint>): ByteArray {
    val writer = CoreWriter()
    writer.batchByLine(hints, { it.line }) { hint ->
        require(hint.line >= 0 && hint.col >= 0) { "Invalid inlay hint: $hint" }
        // Core InlayType: 0=TEXT, 1=ICON, 2=COLOR. TYPE/PARAMETER are
        // both text labels; ICON carries no host icon id in our model,
        // so it renders its text label with int_value 0.
        i32(if (hint.kind == InlayKind.ICON) 1 else 0)
        u32(hint.col)
        i32(0)
        string(hint.text)
    }
    return writer.toByteArray()
}

/** Encodes a `SetBatchLinePhantomTextsPayload` from ghost text. */
public fun encodeBatchGhostText(ghosts: List<GhostText>): ByteArray {
    val writer = CoreWriter()
    writer.batchByLine(ghosts, { it.line }) { ghost ->
        require(ghost.line >= 0 && ghost.col >= 0) { "Invalid ghost text: $ghost" }
        u32(ghost.col)
        string(ghost.text)
    }
    return writer.toByteArray()
}

/** Encodes a `SetBatchLineGutterIconsPayload` (`GutterIcon` items). */
public fun encodeBatchGutterIcons(icons: List<GutterIcon>): ByteArray {
    val writer = CoreWriter()
    writer.batchByLine(icons, { it.line }) { icon ->
        require(icon.line >= 0) { "Invalid gutter icon: $icon" }
        i32(icon.iconId)
    }
    return writer.toByteArray()
}

/**
 * Encodes a `SetBatchLineCodeLensPayload`. The core's `command_id` is
 * an `Int` the platform gets back on click; our [CodeLens.commandId]
 * is a host string, so distinct ids are mapped to stable indexes in
 * first-seen order within this payload. Anchor column is 0 (our model
 * is line-anchored).
 */
public fun encodeBatchCodeLens(items: List<CodeLens>): ByteArray {
    val commandIds = LinkedHashMap<String, Int>()
    val writer = CoreWriter()
    writer.batchByLine(items, { it.line }) { item ->
        require(item.line >= 0) { "Invalid code lens: $item" }
        i32(0)
        i32(commandIds.getOrPut(item.commandId) { commandIds.size })
        string(item.title)
    }
    return writer.toByteArray()
}

/** Encodes a `SetBatchLineLinksPayload` (`LinkSpan` items). */
public fun encodeBatchLinks(links: List<EditorLink>): ByteArray {
    val writer = CoreWriter()
    writer.batchByLine(links, { it.line }) { link ->
        require(link.line >= 0 && link.start >= 0 && link.end >= link.start) {
            "Invalid editor link: $link"
        }
        u32(link.start)
        u32(link.end - link.start)
        string(link.target)
    }
    return writer.toByteArray()
}

/**
 * Encodes a `SetBatchLineDiagnosticsPayload`. Severity ordinals match
 * the core's `DiagnosticSeverity` (0=ERROR..3=HINT); message/source
 * stay host-side because the core decoration carries no text.
 */
public fun encodeBatchDiagnostics(diagnostics: List<Diagnostic>): ByteArray {
    val writer = CoreWriter()
    writer.batchByLine(diagnostics, { it.line }) { diagnostic ->
        require(diagnostic.line >= 0 && diagnostic.start >= 0 && diagnostic.end >= diagnostic.start) {
            "Invalid diagnostic: $diagnostic"
        }
        u32(diagnostic.start)
        u32(diagnostic.end - diagnostic.start)
        i32(diagnostic.severity.ordinal)
    }
    return writer.toByteArray()
}

/**
 * Encodes a `SetDiffChangesPayload`: `u32 change_count`, then per
 * change `u32 current_start_line, u32 current_line_count,
 * u32 original_start_line, List<U8String> removed_lines`.
 *
 * Added-line text is not on the wire (those lines are in the document;
 * only their count is), but it is validated anyway because a line body
 * containing a terminator means the host built the hunk wrong.
 * The [DiffChange] invariants are checked here so a malformed diff
 * fails loudly in Kotlin instead of being silently rejected by the
 * core, which reports no reason.
 */
public fun encodeDiffChanges(diff: EditorDiff): ByteArray {
    val writer = CoreWriter()
    writer.u32(diff.changes.size)
    var previous: DiffChange? = null
    for (change in diff.changes) {
        require(change.currentStartLine >= 0 && change.originalStartLine >= 0) {
            "Diff change lines must be non-negative: $change"
        }
        require(change.addedLines.isNotEmpty() || change.removedLines.isNotEmpty()) {
            "Diff change must add or remove at least one line: $change"
        }
        for (line in change.addedLines + change.removedLines) {
            require('\n' !in line && '\r' !in line) {
                "Diff line bodies must not contain line endings: \"$line\""
            }
        }
        val prev = previous
        if (prev == null) {
            require(change.currentStartLine == change.originalStartLine) {
                "First diff change must start at the same line in both documents: $change"
            }
        } else {
            require(change.currentStartLine >= prev.currentEndLine) {
                "Diff changes must be sorted and non-overlapping in the current document: $prev then $change"
            }
            require(change.originalStartLine >= prev.originalEndLine) {
                "Diff changes must be sorted and non-overlapping in the original document: $prev then $change"
            }
            require(
                change.currentStartLine - prev.currentEndLine ==
                    change.originalStartLine - prev.originalEndLine,
            ) {
                "Unchanged gap between diff changes must have the same length in both documents: " +
                    "$prev then $change"
            }
        }
        writer.u32(change.currentStartLine)
        writer.u32(change.addedLines.size)
        writer.u32(change.originalStartLine)
        writer.u32(change.removedLines.size)
        for (line in change.removedLines) writer.string(line)
        previous = change
    }
    return writer.toByteArray()
}

/**
 * Encodes a `SetBatchDiffLineSpansPayload` for one [layer]: the layer
 * ordinal, then per original line a `List<StyleSpan>` for the removed
 * lines' [DiffChange.removedSpans] on that layer.
 *
 * Must be sent after the matching `encodeDiffChanges` payload: the
 * core drops all diff spans whenever the changes are replaced, and
 * rejects spans for original lines that are not removed lines of the
 * current diff. Span bounds are validated against the removed line
 * bodies here for the same fail-loud reason as [encodeDiffChanges];
 * zero-length spans are rejected because the core rejects them.
 * Returns a header-only payload (zero entries) when the diff has no
 * removed spans on [layer].
 */
public fun encodeBatchDiffLineSpans(diff: EditorDiff, layer: SpanLayer): ByteArray {
    val entries = ArrayList<Pair<Int, DiffSpan>>()
    for (change in diff.changes) {
        for (span in change.removedSpans) {
            if (span.layer != layer) continue
            require(span.lineIndex in change.removedLines.indices) {
                "Removed diff span lineIndex ${span.lineIndex} outside hunk at " +
                    "original line ${change.originalStartLine} (${change.removedLines.size} removed lines)"
            }
            val lineLength = change.removedLines[span.lineIndex].length
            require(span.start >= 0 && span.end > span.start && span.end <= lineLength) {
                "Invalid removed diff span $span for line of length $lineLength"
            }
            require(span.styleId >= 0) { "Diff span style id must be non-negative: $span" }
            entries += (change.originalStartLine + span.lineIndex) to span
        }
    }
    val writer = CoreWriter()
    writer.i32(layer.ordinal)
    writer.batchByLine(entries, { it.first }) { (_, span) ->
        u32(span.start)
        u32(span.end - span.start)
        u32(span.styleId)
    }
    return writer.toByteArray()
}

/**
 * Encodes a full `ScrollbarConfig` payload for
 * `editor_set_scrollbar_config`, in the core codec's field order:
 * `f32 thickness, f32 min_thumb, f32 thumb_hit_padding,
 * enum_i32 mode, bool_u8 thumb_draggable, enum_i32 track_tap_mode,
 * u16 fade_delay_ms, u16 fade_duration_ms` (25 bytes). Enum ordinals
 * are the wire values; [ScrollbarConfig] already validated the
 * numeric ranges, so encoding cannot overflow the `u16` timings.
 */
public fun encodeScrollbarConfig(config: ScrollbarConfig): ByteArray {
    val writer = CoreWriter()
    writer.f32(config.thicknessPx)
    writer.f32(config.minThumbPx)
    writer.f32(config.thumbHitPaddingPx)
    writer.i32(config.mode.ordinal)
    writer.u8(if (config.thumbDraggable) 1 else 0)
    writer.i32(config.trackTapMode.ordinal)
    writer.u16(config.fadeDelayMs)
    writer.u16(config.fadeDurationMs)
    return writer.toByteArray()
}

/**
 * Encodes an `EditorRenderColors` payload (9 ARGB i32): text, link,
 * active link, code lens, active code lens, then the diff line/gutter
 * backgrounds. The core has no diff colors of its own (its defaults
 * are transparent, which would make added/removed rows
 * indistinguishable), so the diff slots default to translucent
 * green/red tints and hosts with a theme override them.
 */
public fun encodeEditorRenderColors(
    text: Int,
    link: Int,
    activeLink: Int,
    codeLens: Int,
    activeCodeLens: Int,
    diffAddedLineBackground: Int = 0x332E7D32,
    diffRemovedLineBackground: Int = 0x33C62828,
    diffAddedGutterBackground: Int = 0x4D2E7D32,
    diffRemovedGutterBackground: Int = 0x4DC62828,
): ByteArray {
    val writer = CoreWriter()
    writer.i32(text)
    writer.i32(link)
    writer.i32(activeLink)
    writer.i32(codeLens)
    writer.i32(activeCodeLens)
    writer.i32(diffAddedLineBackground)
    writer.i32(diffRemovedLineBackground)
    writer.i32(diffAddedGutterBackground)
    writer.i32(diffRemovedGutterBackground)
    return writer.toByteArray()
}

/**
 * Encodes a core `SearchRequest`: `U8String pattern` + `SearchOptions`
 * (four bool_i32 + u32 max_matches; bool width verified against the
 * core's generated protocol codec).
 */
public fun encodeSearchRequest(
    pattern: String,
    caseSensitive: Boolean = false,
    wholeWord: Boolean = false,
    useRegex: Boolean = false,
    wrapAround: Boolean = true,
    maxMatches: Int = 10_000,
): ByteArray {
    require(maxMatches >= 0) { "maxMatches must be non-negative, was $maxMatches" }
    val writer = CoreWriter()
    writer.string(pattern)
    writer.i32(if (caseSensitive) 1 else 0)
    writer.i32(if (wholeWord) 1 else 0)
    writer.i32(if (useRegex) 1 else 0)
    writer.i32(if (wrapAround) 1 else 0)
    writer.u32(maxMatches)
    return writer.toByteArray()
}

/** Encodes a bare `U8String` payload (search replacement text). */
public fun encodeU8StringPayload(text: String): ByteArray {
    val writer = CoreWriter()
    writer.string(text)
    return writer.toByteArray()
}

/**
 * Decoded core `SearchState`. [status] is the core ordinal
 * (0=INACTIVE, 1=SEARCHING, 2=READY, 3=STALE, 4=FAILED);
 * [currentIndex] is -1 with no current match. The current range is
 * 0-based lines with UTF-16 columns.
 */
public data class CoreSearchState(
    public val status: Int,
    public val pattern: String,
    public val caseSensitive: Boolean,
    public val wholeWord: Boolean,
    public val useRegex: Boolean,
    public val wrapAround: Boolean,
    public val maxMatches: Int,
    public val generation: Long,
    public val matchCount: Int,
    public val currentIndex: Int,
    public val hasCurrentMatch: Boolean,
    public val currentStartLine: Int,
    public val currentStartColumn: Int,
    public val currentEndLine: Int,
    public val currentEndColumn: Int,
    public val errorMessage: String,
)

/** Decodes one `SearchState` payload; exact consumption required. */
public fun decodeCoreSearchState(bytes: ByteArray): CoreSearchState {
    val reader = CoreReader(bytes)
    val state = CoreSearchState(
        status = reader.i32(),
        pattern = reader.string(),
        caseSensitive = reader.bool(),
        wholeWord = reader.bool(),
        useRegex = reader.bool(),
        wrapAround = reader.bool(),
        maxMatches = reader.i32(),
        generation = reader.i64(),
        matchCount = reader.i32(),
        currentIndex = reader.i32(),
        hasCurrentMatch = reader.bool(),
        currentStartLine = reader.i32(),
        currentStartColumn = reader.i32(),
        currentEndLine = reader.i32(),
        currentEndColumn = reader.i32(),
        errorMessage = reader.string(),
    )
    require(reader.remaining == 0) {
        "SearchState payload has ${reader.remaining} trailing byte(s)"
    }
    return state
}

private class CoreReader(private val bytes: ByteArray) {
    private var pos: Int = 0

    val remaining: Int get() = bytes.size - pos

    fun i32(): Int {
        require(remaining >= 4) { "Truncated CoreRenderModel payload at offset $pos" }
        val value = (bytes[pos].toInt() and 0xFF) or
            ((bytes[pos + 1].toInt() and 0xFF) shl 8) or
            ((bytes[pos + 2].toInt() and 0xFF) shl 16) or
            ((bytes[pos + 3].toInt() and 0xFF) shl 24)
        pos += 4
        return value
    }

    fun f32(): Float = Float.fromBits(i32())

    fun i64(): Long {
        val low = i32().toLong() and 0xFFFFFFFFL
        val high = i32().toLong()
        return (high shl 32) or low
    }

    fun bool(): Boolean = i32() != 0

    fun string(): String {
        val length = i32()
        require(length >= 0 && length <= remaining) {
            "Invalid string length $length at offset ${pos - 4}"
        }
        val text = bytes.decodeToString(pos, pos + length)
        pos += length
        return text
    }

    fun <T> list(readItem: CoreReader.() -> T): List<T> {
        val count = i32()
        // Every item occupies at least one byte on the wire, so a larger
        // count than the remaining payload can only be corruption.
        require(count >= 0 && count <= remaining) {
            "Invalid list count $count at offset ${pos - 4}"
        }
        return List(count) { readItem() }
    }

    fun visualRun(): CoreVisualRun = CoreVisualRun(
        type = i32(),
        x = f32(),
        y = f32(),
        text = string(),
        color = i32(),
        backgroundColor = i32(),
        fontStyle = i32(),
        iconId = i32(),
        colorValue = i32(),
        width = f32(),
        padding = f32(),
        margin = f32(),
        active = bool(),
    )

    fun visualLine(): CoreVisualLine = CoreVisualLine(
        logicalLine = i32(),
        wrapIndex = i32(),
        lineNumberX = f32(),
        lineNumberY = f32(),
        runs = list { visualRun() },
        kind = i32(),
        ownsGutterSemantics = bool(),
        foldState = i32(),
        lineNumber = i32(),
        lineBackgroundColor = i32(),
        gutterBackgroundColor = i32(),
    )

    fun cursor(): CoreCursor = CoreCursor(
        line = i32(),
        column = i32(),
        x = f32(),
        y = f32(),
        height = f32(),
        visible = bool(),
        showDragger = bool(),
    )

    fun selectionHandle(): CoreSelectionHandle = CoreSelectionHandle(
        x = f32(),
        y = f32(),
        height = f32(),
        visible = bool(),
    )

    fun rangeEffect(): CoreRangeEffect = CoreRangeEffect(
        x = f32(),
        y = f32(),
        width = f32(),
        height = f32(),
        kind = i32(),
        foregroundColor = i32(),
        backgroundColor = i32(),
        borderColor = i32(),
        underlineColor = i32(),
        underlineStyle = i32(),
    )

    fun guideSegment(): CoreGuideSegment = CoreGuideSegment(
        direction = i32(),
        type = i32(),
        style = i32(),
        startX = f32(),
        startY = f32(),
        endX = f32(),
        endY = f32(),
        arrowEnd = bool(),
    )

    fun gutterIcon(): CoreGutterIcon = CoreGutterIcon(
        logicalLine = i32(),
        iconId = i32(),
        x = f32(),
        y = f32(),
        width = f32(),
        height = f32(),
    )

    fun foldMarker(): CoreFoldMarker = CoreFoldMarker(
        logicalLine = i32(),
        foldState = i32(),
        x = f32(),
        y = f32(),
        width = f32(),
        height = f32(),
    )

    fun scrollbar(): CoreScrollbar = CoreScrollbar(
        visible = bool(),
        alpha = f32(),
        thumbActive = bool(),
        trackX = f32(),
        trackY = f32(),
        trackWidth = f32(),
        trackHeight = f32(),
        thumbX = f32(),
        thumbY = f32(),
        thumbWidth = f32(),
        thumbHeight = f32(),
    )
}

private class CoreWriter {
    private var buffer: ByteArray = ByteArray(64)
    private var size: Int = 0

    fun u8(value: Int) {
        ensure(1)
        buffer[size++] = value.toByte()
    }

    fun u32(value: Int) {
        ensure(4)
        buffer[size++] = value.toByte()
        buffer[size++] = (value ushr 8).toByte()
        buffer[size++] = (value ushr 16).toByte()
        buffer[size++] = (value ushr 24).toByte()
    }

    fun i32(value: Int): Unit = u32(value)

    fun u16(value: Int) {
        ensure(2)
        buffer[size++] = value.toByte()
        buffer[size++] = (value ushr 8).toByte()
    }

    fun f32(value: Float): Unit = i32(value.toRawBits())

    /** `U8String`: u32 byte length + UTF-8 bytes. */
    fun string(text: String) {
        val utf8 = text.encodeToByteArray()
        u32(utf8.size)
        ensure(utf8.size)
        utf8.copyInto(buffer, size)
        size += utf8.size
    }

    /**
     * Batch decoration shape shared by every family:
     * `u32 entry_count`, then per entry `u32 line, List<Item>`.
     * Entries are grouped by line in first-seen order.
     */
    fun <T> batchByLine(items: List<T>, lineOf: (T) -> Int, writeItem: CoreWriter.(T) -> Unit) {
        val byLine = LinkedHashMap<Int, MutableList<T>>()
        for (item in items) byLine.getOrPut(lineOf(item)) { mutableListOf() }.add(item)
        u32(byLine.size)
        for ((line, lineItems) in byLine) {
            require(line >= 0) { "Decoration line must be non-negative, was $line" }
            u32(line)
            u32(lineItems.size)
            for (item in lineItems) writeItem(item)
        }
    }

    fun toByteArray(): ByteArray = buffer.copyOf(size)

    private fun ensure(extra: Int) {
        if (size + extra > buffer.size) {
            buffer = buffer.copyOf(maxOf(buffer.size * 2, size + extra))
        }
    }
}

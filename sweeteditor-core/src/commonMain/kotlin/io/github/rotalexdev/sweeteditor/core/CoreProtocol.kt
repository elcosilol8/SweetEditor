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

    fun toByteArray(): ByteArray = buffer.copyOf(size)

    private fun ensure(extra: Int) {
        if (size + extra > buffer.size) {
            buffer = buffer.copyOf(maxOf(buffer.size * 2, size + extra))
        }
    }
}

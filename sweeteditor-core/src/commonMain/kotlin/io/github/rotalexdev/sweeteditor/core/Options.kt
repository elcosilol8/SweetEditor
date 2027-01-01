package io.github.rotalexdev.sweeteditor.core

public enum class WrapMode { NONE, CHAR_BREAK, WORD_BREAK }
public enum class FoldArrowMode { AUTO, ALWAYS, HIDDEN }
public enum class WhitespaceMode { NONE, BOUNDARY, SELECTION, TRAILING, ALL }

/** How the core marks the cursor line; ordinals are core wire values. */
public enum class CurrentLineMode { BACKGROUND, BORDER, NONE }

/**
 * Public editor options (immutable; copy to change). Mirrors the MIT core
 * option surface behaviorally. Defaults live in [SweetEditorDefaults].
 *
 * Every core option setter has a field here: the live setters are
 * forwarded by `applyOptions` in sweeteditor-native, while the
 * create-time fields ([touchSlop], [doubleTapTimeoutMs], [longPressMs],
 * [flingFriction], [flingMinVelocity], [flingMaxVelocity],
 * [maxUndoStackSize], [keyChordTimeoutMs],
 * [revealSelectionEndOnSelectAll]) are encoded into the `create_editor`
 * payload, so changing them needs a new session. [lineNumbers],
 * [indentGuides] and [bracketMatching] have no core setter and stay
 * host-side declarations.
 */
public data class EditorOptions(
    public val wrapMode: WrapMode = WrapMode.NONE,
    public val tabSize: Int = 4,
    public val insertSpaces: Boolean = true,
    public val autoIndent: Boolean = true,
    public val foldArrowMode: FoldArrowMode = FoldArrowMode.AUTO,
    public val gutterVisible: Boolean = true,
    public val gutterSticky: Boolean = false,
    public val lineNumbers: Boolean = true,
    public val renderWhitespace: WhitespaceMode = WhitespaceMode.NONE,
    public val renderLineBreaks: Boolean = false,
    public val indentGuides: Boolean = true,
    public val bracketMatching: Boolean = true,
    public val scrollbarVisible: Boolean = true,
    public val touchSlop: Float = 10f,
    public val doubleTapTimeoutMs: Long = 300,
    public val longPressMs: Long = 500,
    public val maxUndoStackSize: Int = 512,
    public val keyChordTimeoutMs: Long = 2000,
    /** Cursor-line marking; live setter `editor_set_current_line_render_mode`. */
    public val currentLineMode: CurrentLineMode = CurrentLineMode.BACKGROUND,
    /** Gutter split line between line numbers and text; live setter. */
    public val showSplitLine: Boolean = true,
    /**
     * Backspace in leading whitespace deletes one indent level instead
     * of one character; live setter `editor_set_backspace_unindent`.
     */
    public val backspaceUnindent: Boolean = true,
    /** Editor scale factor (1.0 = 100%); live float setter. */
    public val scale: Float = 1f,
    /** Extra line height in px, added after [lineSpacingMultiplier]. */
    public val lineSpacingAddPx: Float = 0f,
    /** Line height multiplier over the font height; live float setter. */
    public val lineSpacingMultiplier: Float = 1.2f,
    /** Padding in px between the gutter split line and the text start. */
    public val contentStartPaddingPx: Float = 0f,
    /** Create-time fling friction (core default 3.5). */
    public val flingFriction: Float = 3.5f,
    /** Create-time minimum fling velocity in px/s (core default 50). */
    public val flingMinVelocity: Float = 50f,
    /** Create-time maximum fling velocity in px/s (core default 8000). */
    public val flingMaxVelocity: Float = 8000f,
    /** Create-time: select-all reveals the selection end (core default false). */
    public val revealSelectionEndOnSelectAll: Boolean = false,
)

/** Defaults object, Compose-style. */
public object SweetEditorDefaults {
    public val options: EditorOptions = EditorOptions()
    public const val FONT_SIZE_SP: Float = 14f
    public const val LINE_HEIGHT_MULTIPLIER: Float = 1.45f
}

/** Injected text measurer (host font); width in px for [fontStyle] flags. */
public interface EditorTextMeasurer {
    public fun measureTextWidth(text: String, fontStyle: Int = 0): Float
    public fun fontMetrics(): Pair<Float, Float>
}

/** Monospace approximation measurer for tests/headless use. */
public class MonospaceMeasurer(private val charWidth: Float = 8.4f, private val ascent: Float = -11f, private val descent: Float = 3f) : EditorTextMeasurer {
    override fun measureTextWidth(text: String, fontStyle: Int): Float = text.length * charWidth
    override fun fontMetrics(): Pair<Float, Float> = ascent to descent
}

/** Search match range (UTF-16 offsets) in the document snapshot. */
public data class SearchMatch(public val start: Int, public val end: Int)

/**
 * Immutable UI snapshot for state-hoisting hosts. Undo/redo availability
 * is not mirrored: the compiled core session owns the undo stack.
 */
public data class EditorUiState(
    public val document: EditorDocument,
    public val cursor: Cursor,
    public val selection: Selection?,
    public val readOnly: Boolean,
    public val decorations: EditorDecorations,
)

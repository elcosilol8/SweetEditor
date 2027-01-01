package io.github.rotalexdev.sweeteditor.core

public enum class WrapMode { NONE, CHAR_BREAK, WORD_BREAK }
public enum class FoldArrowMode { AUTO, ALWAYS, HIDDEN }
public enum class WhitespaceMode { NONE, BOUNDARY, SELECTION, TRAILING, ALL }

/**
 * Public editor options (immutable; copy to change). Mirrors the MIT core
 * option surface behaviorally. Defaults live in [SweetEditorDefaults].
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

/** One batch text edit (UTF-16 offsets), applied atomically. */
public data class TextEdit(public val start: Int, public val end: Int, public val newText: String)

/** Search match range. */
public data class SearchMatch(public val start: Int, public val end: Int)

/** Immutable UI snapshot for state-hoisting hosts. */
public data class EditorUiState(
    public val document: EditorDocument,
    public val cursor: Cursor,
    public val selection: Selection?,
    public val readOnly: Boolean,
    public val canUndo: Boolean,
    public val canRedo: Boolean,
    public val decorations: EditorDecorations,
)

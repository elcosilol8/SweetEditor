package io.github.rotalexdev.sweeteditor.core

/** Soft-wrap behavior; ordinals are the core's wire values, so never reorder. */
public enum class WrapMode { NONE, CHAR_BREAK, WORD_BREAK }

/** Fold-arrow visibility in the gutter; ordinals are the core's wire values, so never reorder. */
public enum class FoldArrowMode { AUTO, ALWAYS, HIDDEN }

/** Which whitespace characters are drawn as marks; ordinals are the core's wire values, so never reorder. */
public enum class WhitespaceMode { NONE, BOUNDARY, SELECTION, TRAILING, ALL }

/** How the core marks the cursor line; ordinals are core wire values. */
public enum class CurrentLineMode { BACKGROUND, BORDER, NONE }

/**
 * Scrollbar visibility; ordinals are the core's `ScrollbarMode` wire
 * values. [TRANSIENT] shows the bars while scrolling/interacting and
 * fades them out after [ScrollbarConfig.fadeDelayMs].
 */
public enum class ScrollbarMode { ALWAYS, TRANSIENT, NEVER }

/**
 * What tapping the scrollbar track does; ordinals are the core's
 * `ScrollbarTrackTapMode` wire values. [JUMP] scrolls to the tapped
 * position, [DISABLED] ignores track taps (thumb drag still follows
 * [ScrollbarConfig.thumbDraggable]).
 */
public enum class ScrollbarTrackTapMode { JUMP, DISABLED }

/**
 * Full scrollbar geometry and behavior, mirroring the core's
 * `ScrollbarConfig`; defaults are the core's own, so applying the
 * default config to a fresh session changes nothing. One config drives
 * both axes — the core resolves the vertical and horizontal
 * track/thumb rectangles from it.
 *
 * The floors are the core's: it clamps thickness to at least 1 px,
 * the minimum thumb to at least the thickness, and hit padding to at
 * least 0. Values below them are rejected here instead of silently
 * rendering a different bar than the one configured; fade timings are
 * `u16` on the wire, so they must fit 0..65535.
 */
public data class ScrollbarConfig(
    /** Track/thumb thickness in px (core default 12). */
    public val thicknessPx: Float = 12f,
    /** Minimum thumb length in px along its axis (core default 24). */
    public val minThumbPx: Float = 24f,
    /** Extra thumb hit-test padding in px, all sides (core default 0). */
    public val thumbHitPaddingPx: Float = 0f,
    /** Visibility mode (core default [ScrollbarMode.ALWAYS]). */
    public val mode: ScrollbarMode = ScrollbarMode.ALWAYS,
    /** Whether the thumb can be dragged (core default true). */
    public val thumbDraggable: Boolean = true,
    /** Track tap behavior (core default [ScrollbarTrackTapMode.JUMP]). */
    public val trackTapMode: ScrollbarTrackTapMode = ScrollbarTrackTapMode.JUMP,
    /** Delay before fade-out in [ScrollbarMode.TRANSIENT] (core default 700). */
    public val fadeDelayMs: Int = 700,
    /** Fade-in/out duration in [ScrollbarMode.TRANSIENT] (core default 300). */
    public val fadeDurationMs: Int = 300,
) {
    init {
        require(thicknessPx.isFinite() && thicknessPx >= 1f) {
            "thicknessPx must be finite and >= 1, was $thicknessPx"
        }
        require(minThumbPx.isFinite() && minThumbPx >= thicknessPx) {
            "minThumbPx must be finite and >= thicknessPx ($thicknessPx), was $minThumbPx"
        }
        require(thumbHitPaddingPx.isFinite() && thumbHitPaddingPx >= 0f) {
            "thumbHitPaddingPx must be finite and >= 0, was $thumbHitPaddingPx"
        }
        require(fadeDelayMs in 0..UShort.MAX_VALUE.toInt()) {
            "fadeDelayMs must fit u16 (0..65535), was $fadeDelayMs"
        }
        require(fadeDurationMs in 0..UShort.MAX_VALUE.toInt()) {
            "fadeDurationMs must fit u16 (0..65535), was $fadeDurationMs"
        }
    }
}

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
 * [relativeLineNumbers], [indentGuides] and [bracketMatching] have
 * no core setter: the view honors them host-side (the painter skips
 * or relativizes line numbers, providers gate guides/matching), so
 * they are real options, just not core-forwarded. The gutter width
 * itself stays core-owned even with [lineNumbers] off.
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
    /** Scrollbar geometry/behavior for both axes; live setter. */
    public val scrollbar: ScrollbarConfig = ScrollbarConfig(),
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
    /** Relative line numbers (distance from caret line, caret absolute); painter-honored. */
    public val relativeLineNumbers: Boolean = false,
) {
    init {
        // Reject values the core would silently clamp or misread, the
        // same policy ScrollbarConfig already applies: a configured
        // option must mean what it says.
        require(tabSize in 1..32) { "tabSize must be in 1..32, was $tabSize" }
        require(touchSlop.isFinite() && touchSlop >= 0f) {
            "touchSlop must be finite and >= 0, was $touchSlop"
        }
        require(doubleTapTimeoutMs >= 0) {
            "doubleTapTimeoutMs must be >= 0, was $doubleTapTimeoutMs"
        }
        require(longPressMs >= 0) { "longPressMs must be >= 0, was $longPressMs" }
        require(maxUndoStackSize >= 1) {
            "maxUndoStackSize must be >= 1, was $maxUndoStackSize"
        }
        require(keyChordTimeoutMs >= 0) {
            "keyChordTimeoutMs must be >= 0, was $keyChordTimeoutMs"
        }
        require(scale.isFinite() && scale > 0f) { "scale must be finite and > 0, was $scale" }
        require(lineSpacingAddPx.isFinite()) {
            "lineSpacingAddPx must be finite, was $lineSpacingAddPx"
        }
        require(lineSpacingMultiplier.isFinite() && lineSpacingMultiplier > 0f) {
            "lineSpacingMultiplier must be finite and > 0, was $lineSpacingMultiplier"
        }
        require(contentStartPaddingPx.isFinite() && contentStartPaddingPx >= 0f) {
            "contentStartPaddingPx must be finite and >= 0, was $contentStartPaddingPx"
        }
        require(flingFriction.isFinite() && flingFriction >= 0f) {
            "flingFriction must be finite and >= 0, was $flingFriction"
        }
        require(flingMinVelocity.isFinite() && flingMinVelocity >= 0f) {
            "flingMinVelocity must be finite and >= 0, was $flingMinVelocity"
        }
        require(flingMaxVelocity.isFinite() && flingMaxVelocity >= flingMinVelocity) {
            "flingMaxVelocity must be finite and >= flingMinVelocity " +
                "($flingMinVelocity), was $flingMaxVelocity"
        }
    }
}

/** Defaults object, Compose-style. */
public object SweetEditorDefaults {
    /** The default [EditorOptions]; copy it to change anything. */
    public val options: EditorOptions = EditorOptions()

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

package io.github.rotalexdev.sweeteditor.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class OptionsTest {
    @Test
    fun defaultsCoverEveryCoreOptionSetter() {
        val options = EditorOptions()
        // Live integer setters.
        assertEquals(CurrentLineMode.BACKGROUND, options.currentLineMode)
        assertTrue(options.showSplitLine)
        assertTrue(options.backspaceUnindent)
        // Live float setters.
        assertEquals(1f, options.scale)
        assertEquals(0f, options.lineSpacingAddPx)
        assertEquals(1.2f, options.lineSpacingMultiplier)
        assertEquals(0f, options.contentStartPaddingPx)
        // Create-time payload fields: documented core defaults.
        assertEquals(3.5f, options.flingFriction)
        assertEquals(50f, options.flingMinVelocity)
        assertEquals(8000f, options.flingMaxVelocity)
        assertFalse(options.revealSelectionEndOnSelectAll)
        assertEquals(options, SweetEditorDefaults.options)
    }

    @Test
    fun currentLineModeOrdinalsAreCoreWireValues() {
        // editor_set_current_line_render_mode: 0=BACKGROUND 1=BORDER 2=NONE.
        assertEquals(0, CurrentLineMode.BACKGROUND.ordinal)
        assertEquals(1, CurrentLineMode.BORDER.ordinal)
        assertEquals(2, CurrentLineMode.NONE.ordinal)
    }

    @Test
    fun scrollbarDefaultsAreCoreDefaults() {
        // editor_types.h ScrollbarConfig: 12 / 24 / 0 / ALWAYS / true /
        // JUMP / 700 / 300. EditorOptions carries the whole config.
        val scrollbar = EditorOptions().scrollbar
        assertEquals(ScrollbarConfig(), scrollbar)
        assertEquals(12f, scrollbar.thicknessPx)
        assertEquals(24f, scrollbar.minThumbPx)
        assertEquals(0f, scrollbar.thumbHitPaddingPx)
        assertEquals(ScrollbarMode.ALWAYS, scrollbar.mode)
        assertTrue(scrollbar.thumbDraggable)
        assertEquals(ScrollbarTrackTapMode.JUMP, scrollbar.trackTapMode)
        assertEquals(700, scrollbar.fadeDelayMs)
        assertEquals(300, scrollbar.fadeDurationMs)
    }

    @Test
    fun scrollbarEnumOrdinalsAreCoreWireValues() {
        // ScrollbarMode: 0=ALWAYS 1=TRANSIENT 2=NEVER.
        assertEquals(0, ScrollbarMode.ALWAYS.ordinal)
        assertEquals(1, ScrollbarMode.TRANSIENT.ordinal)
        assertEquals(2, ScrollbarMode.NEVER.ordinal)
        // ScrollbarTrackTapMode: 0=JUMP 1=DISABLED.
        assertEquals(0, ScrollbarTrackTapMode.JUMP.ordinal)
        assertEquals(1, ScrollbarTrackTapMode.DISABLED.ordinal)
    }

    @Test
    fun scrollbarConfigRejectsBelowCoreFloors() {
        // The core clamps thickness >= 1, min_thumb >= thickness,
        // padding >= 0; the typed config rejects instead of silently
        // rendering a different bar. Fade timings are u16 on the wire.
        assertFailsWith<IllegalArgumentException> { ScrollbarConfig(thicknessPx = 0.5f) }
        assertFailsWith<IllegalArgumentException> { ScrollbarConfig(thicknessPx = Float.NaN) }
        assertFailsWith<IllegalArgumentException> {
            ScrollbarConfig(thicknessPx = 20f, minThumbPx = 10f)
        }
        assertFailsWith<IllegalArgumentException> { ScrollbarConfig(thumbHitPaddingPx = -1f) }
        assertFailsWith<IllegalArgumentException> { ScrollbarConfig(fadeDelayMs = -1) }
        assertFailsWith<IllegalArgumentException> { ScrollbarConfig(fadeDurationMs = 65_536) }
        // Boundary values are accepted.
        ScrollbarConfig(
            thicknessPx = 1f,
            minThumbPx = 1f,
            fadeDelayMs = 0,
            fadeDurationMs = 65_535,
        )
    }

    @Test
    fun copyChangesOnlyNamedFields() {
        val changed = EditorOptions().copy(
            currentLineMode = CurrentLineMode.NONE,
            showSplitLine = false,
            backspaceUnindent = false,
            flingFriction = 2f,
        )
        assertEquals(CurrentLineMode.NONE, changed.currentLineMode)
        assertFalse(changed.showSplitLine)
        assertFalse(changed.backspaceUnindent)
        assertEquals(2f, changed.flingFriction)
        assertEquals(EditorOptions().tabSize, changed.tabSize)
        assertEquals(EditorOptions().scale, changed.scale)
    }

    @Test
    fun invalidOptionsFailAtConstruction() {
        assertFailsWith<IllegalArgumentException> { EditorOptions(tabSize = 0) }
        assertFailsWith<IllegalArgumentException> { EditorOptions(scale = Float.NaN) }
        assertFailsWith<IllegalArgumentException> { EditorOptions(scale = 0f) }
        assertFailsWith<IllegalArgumentException> { EditorOptions(touchSlop = -1f) }
        assertFailsWith<IllegalArgumentException> { EditorOptions(longPressMs = -1) }
        assertFailsWith<IllegalArgumentException> {
            EditorOptions(flingMinVelocity = 100f, flingMaxVelocity = 50f)
        }
    }

    @Test
    fun wireOrdinalsArePinned() {
        // Ordinals cross to the compiled core (style ids are
        // TokenKind.ordinal + 1); reordering any of these silently
        // recolors or misdispatches. Append, never reorder.
        assertEquals(
            listOf(
                "KEYWORD", "STRING", "NUMBER", "COMMENT", "TYPE", "PLAIN",
                "FUNCTION", "PROPERTY", "ANNOTATION", "OPERATOR", "PUNCTUATION",
                "TAG", "ATTRIBUTE", "CONSTANT", "PREPROCESSOR",
                "PARAMETER", "VARIABLE", "INVALID",
            ),
            TokenKind.entries.map { it.name },
        )
        assertEquals(listOf("SYNTAX", "SEMANTIC", "OVERLAY"), SpanLayer.entries.map { it.name })
        assertEquals(listOf("TOP", "CENTER", "BOTTOM"), GotoBehavior.entries.map { it.name })
        assertEquals(
            listOf("ERROR", "WARNING", "INFO", "HINT"),
            DiagnosticSeverity.entries.map { it.name },
        )
        assertEquals(
            listOf("TEXT", "READ", "WRITE"),
            DocumentHighlightKind.entries.map { it.name },
        )
        assertEquals(listOf("NONE", "CHAR_BREAK", "WORD_BREAK"), WrapMode.entries.map { it.name })
        assertEquals(listOf("AUTO", "ALWAYS", "HIDDEN"), FoldArrowMode.entries.map { it.name })
        assertEquals(
            listOf("NONE", "BOUNDARY", "SELECTION", "TRAILING", "ALL"),
            WhitespaceMode.entries.map { it.name },
        )
    }
}

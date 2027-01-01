package io.github.rotalexdev.sweeteditor.core

import kotlin.test.Test
import kotlin.test.assertEquals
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
}

package io.github.rotalexdev.sweeteditor.compose

import androidx.compose.ui.input.key.Key
import io.github.rotalexdev.sweeteditor.core.EditorBuiltinCommand
import io.github.rotalexdev.sweeteditor.core.KeyChord
import io.github.rotalexdev.sweeteditor.core.editorKeymap
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ContextMenuTest {
    @Test
    fun menuShapeIsStableWithGreyedActions() {
        assertEquals(
            listOf(
                SelectionToolbarAction.CUT to true,
                SelectionToolbarAction.COPY to true,
                SelectionToolbarAction.PASTE to true,
                SelectionToolbarAction.SELECT_ALL to true,
            ),
            contextMenuActions(hasSelection = true, editable = true, clipboardHasText = true),
        )
        assertEquals(
            listOf(
                SelectionToolbarAction.CUT to false,
                SelectionToolbarAction.COPY to false,
                SelectionToolbarAction.PASTE to false,
                SelectionToolbarAction.SELECT_ALL to true,
            ),
            contextMenuActions(hasSelection = false, editable = true, clipboardHasText = false),
        )
        // Read-only keeps Copy/Select all, greys Cut/Paste.
        assertEquals(
            listOf(
                SelectionToolbarAction.CUT to false,
                SelectionToolbarAction.COPY to true,
                SelectionToolbarAction.PASTE to false,
                SelectionToolbarAction.SELECT_ALL to true,
            ),
            contextMenuActions(hasSelection = true, editable = false, clipboardHasText = true),
        )
    }
}

class KeyChordMappingTest {
    @Test
    fun composeKeysMapToCoreCodes() {
        assertEquals(75, editorKeyCode(Key.K))
        assertEquals(65, editorKeyCode(Key.A))
        assertEquals(48, editorKeyCode(Key.Zero))
        assertEquals(57, editorKeyCode(Key.Nine))
        assertEquals(8, editorKeyCode(Key.Backspace))
        assertEquals(13, editorKeyCode(Key.Enter))
        assertEquals(27, editorKeyCode(Key.Escape))
        assertEquals(37, editorKeyCode(Key.DirectionLeft))
        assertEquals(46, editorKeyCode(Key.Delete))
        assertNull(editorKeyCode(Key.F1))
        assertNull(editorKeyCode(Key.CtrlLeft))
    }

    @Test
    fun bindingResolutionHonoursSequences() {
        val keymap = editorKeymap {
            bind(KeyChord.ctrl('K'), EditorBuiltinCommand.SELECT_ALL)
            bind(KeyChord.ctrl('K'), KeyChord.ctrl('C'), EditorBuiltinCommand.COPY)
            bindCustom(KeyChord.ctrlShift('P'), commandId = 100)
        }
        val ctrlK = KeyChord.ctrl('K')
        // Single-chord binding wins on the first press; the sequence
        // is also armed, so Ctrl+K then Ctrl+C resolves to COPY.
        assertEquals(
            EditorBuiltinCommand.SELECT_ALL,
            resolveKeyBinding(keymap.bindings, null, ctrlK)?.builtinCommand,
        )
        assertTrue(isSequenceStart(keymap.bindings, ctrlK))
        assertEquals(
            EditorBuiltinCommand.COPY,
            resolveKeyBinding(keymap.bindings, ctrlK, KeyChord.ctrl('C'))?.builtinCommand,
        )
        assertEquals(
            100,
            resolveKeyBinding(keymap.bindings, null, KeyChord.ctrlShift('P'))?.commandId,
        )
        assertNull(resolveKeyBinding(keymap.bindings, null, KeyChord.ctrl('Q')))
        assertFalse(isSequenceStart(keymap.bindings, KeyChord.ctrl('Q')))
    }
}

class LineNumberLabelTest {
    @Test
    fun absoluteRelativeAndOff() {
        assertEquals("12", lineNumberLabel(12, cursorLine = 4, relative = false))
        assertEquals("12", lineNumberLabel(12, cursorLine = 11, relative = true))
        assertEquals("7", lineNumberLabel(12, cursorLine = 4, relative = true))
        assertEquals("3", lineNumberLabel(2, cursorLine = 4, relative = true))
        assertNull(lineNumberLabel(0, cursorLine = 4, relative = true))
    }
}

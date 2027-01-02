package io.github.rotalexdev.sweeteditor.core

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class KeymapTest {
    @Test
    fun builtinOrdinalsMatchCoreWireIds() {
        assertEquals(0, EditorBuiltinCommand.NONE.ordinal)
        assertEquals(17, EditorBuiltinCommand.SELECT_ALL.ordinal)
        assertEquals(31, EditorBuiltinCommand.COPY.ordinal)
        assertEquals(34, EditorBuiltinCommand.TRIGGER_COMPLETION.ordinal)
        assertEquals(EditorBuiltinCommand.SELECT_ALL, EditorBuiltinCommand.fromId(17))
        assertNull(EditorBuiltinCommand.fromId(100))
    }

    @Test
    fun chordFactoriesEncodeWireBits() {
        assertEquals(CoreKeyChord(modifiers = 2, keyCode = 75), KeyChord.ctrl('k').toCore())
        assertEquals(CoreKeyChord(modifiers = 8, keyCode = 75), KeyChord.meta('K').toCore())
        assertEquals(CoreKeyChord(modifiers = 3, keyCode = 80), KeyChord.ctrlShift('P').toCore())
        assertEquals(CoreKeyChord(modifiers = 4, keyCode = 13), KeyChord(setOf(KeyModifier.ALT), EditorKey.ENTER.keyCode).toCore())
        assertFailsWith<IllegalArgumentException> { KeyChord.letter('1') }
        assertFailsWith<IllegalArgumentException> { KeyChord(keyCode = 0) }
    }

    @Test
    fun dslBuildsBindingsAndEncodesLikeRawProtocol() {
        val keymap = editorKeymap {
            bind(KeyChord.ctrl('K'), EditorBuiltinCommand.SELECT_ALL)
            bind(KeyChord.ctrl('K'), KeyChord.ctrl('C'), EditorBuiltinCommand.COPY)
            bindCustom(KeyChord.ctrlShift('P'), commandId = 100)
        }
        assertEquals(3, keymap.bindings.size)
        assertEquals(EditorBuiltinCommand.SELECT_ALL, keymap.bindings[0].builtinCommand)
        assertNull(keymap.bindings[2].builtinCommand)
        assertContentEquals(
            encodeKeymap(
                listOf(
                    CoreKeyBinding(CoreKeyChord(2, 75), command = 17),
                    CoreKeyBinding(CoreKeyChord(2, 75), CoreKeyChord(2, 67), command = 31),
                    CoreKeyBinding(CoreKeyChord(3, 80), command = 100),
                ),
            ),
            keymap.encode(),
        )
        assertFailsWith<IllegalArgumentException> {
            editorKeymap { bindCustom(KeyChord.ctrl('P'), commandId = 17) }
        }
    }

    @Test
    fun emptyKeymapClearsCustomBindings() {
        assertContentEquals(encodeKeymap(emptyList()), EditorKeymap.Empty.encode())
    }
}

class CompletionTextEditTest {
    @Test
    fun filterTextDrivesPrefixMatching() {
        val state = SweetEditorState(EditorDocument("pri"))
        state.syncFromNative("pri", 0, 3, null)
        val provider = object : CompletionProvider {
            override val enabled: Boolean = true
            override fun complete(context: CompletionContext): List<CompletionItem> = listOf(
                CompletionItem(
                    label = "println(...)",
                    filterText = "println",
                    textEdit = CompletionTextEdit(Selection(0, 0, 0, 3), "println($1)"),
                    snippet = true,
                    additionalTextEdits = listOf(
                        CompletionTextEdit(Selection(0, 0, 0, 0), "import x\n"),
                    ),
                ),
                CompletionItem(label = "other"),
            )
        }
        val items = state.completions(provider)
        assertEquals(listOf("println(...)"), items.map { it.label })
        assertEquals("println($1)", items.single().textEdit?.newText)
        assertEquals(1, items.single().additionalTextEdits.size)
    }
}

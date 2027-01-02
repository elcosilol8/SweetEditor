package io.github.rotalexdev.sweeteditor.compose

import kotlin.test.Test
import kotlin.test.assertEquals

class SelectionToolbarTest {
    @Test
    fun readOnlySelectionOffersCopyAndSelectAll() {
        assertEquals(
            listOf(SelectionToolbarAction.COPY, SelectionToolbarAction.SELECT_ALL),
            selectionToolbarActions(hasSelection = true, editable = false, clipboardHasText = true),
        )
    }

    @Test
    fun editableWithoutSelectionOffersPasteAndSelectAll() {
        assertEquals(
            listOf(SelectionToolbarAction.PASTE, SelectionToolbarAction.SELECT_ALL),
            selectionToolbarActions(hasSelection = false, editable = true, clipboardHasText = true),
        )
        assertEquals(
            listOf(SelectionToolbarAction.SELECT_ALL),
            selectionToolbarActions(hasSelection = false, editable = true, clipboardHasText = false),
        )
    }

    @Test
    fun editableSelectionOffersEverything() {
        assertEquals(
            SelectionToolbarAction.entries,
            selectionToolbarActions(hasSelection = true, editable = true, clipboardHasText = true),
        )
    }
}

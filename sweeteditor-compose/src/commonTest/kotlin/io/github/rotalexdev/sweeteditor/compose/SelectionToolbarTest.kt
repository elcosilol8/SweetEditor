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

class SelectionToolbarOffsetTest {
    private fun offset(
        anchorCenterX: Float = 200f,
        selectionTop: Float = 300f,
        selectionBottom: Float = 340f,
    ) = selectionToolbarOffset(
        anchorCenterX = anchorCenterX,
        selectionTop = selectionTop,
        selectionBottom = selectionBottom,
        toolbarWidth = 240f,
        toolbarHeight = 48f,
        viewportWidth = 400f,
        viewportHeight = 800f,
        gap = 8f,
        margin = 8f,
    )

    @Test
    fun floatsAboveSelectionCenteredOnIt() {
        val o = offset()
        assertEquals(80f, o.x)
        assertEquals(244f, o.y)
    }

    @Test
    fun dropsBelowSelectionNearTopEdge() {
        val o = offset(selectionTop = 20f, selectionBottom = 60f)
        assertEquals(68f, o.y)
    }

    @Test
    fun clampsInsideViewportAtCorners() {
        assertEquals(8f, offset(anchorCenterX = 0f).x)
        assertEquals(152f, offset(anchorCenterX = 400f).x)
        val bottom = offset(selectionTop = 0f, selectionBottom = 790f)
        assertEquals(744f, bottom.y)
    }
}

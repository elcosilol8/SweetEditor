package io.github.rotalexdev.sweeteditor.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class OutlineTest {

    private val tree = listOf(
        DocumentSymbol(
            "Outer", SymbolKind.CLASS, line = 0, column = 6, endLine = 20,
            children = listOf(
                DocumentSymbol(
                    "inner", SymbolKind.METHOD, line = 2, column = 8, endLine = 9,
                    children = listOf(
                        DocumentSymbol(
                            "local", SymbolKind.FUNCTION, line = 4, column = 12, endLine = 6,
                        ),
                    ),
                ),
                DocumentSymbol("name", SymbolKind.PROPERTY, line = 11, column = 8),
                DocumentSymbol(
                    "other", SymbolKind.METHOD, line = 13, column = 8, endLine = 19,
                ),
            ),
        ),
        DocumentSymbol("top", SymbolKind.FUNCTION, line = 22, column = 4, endLine = 25),
    )

    @Test
    fun flattenIsDepthFirstDocumentOrder() {
        assertEquals(
            listOf("Outer", "inner", "local", "name", "other", "top"),
            tree.flattenOutline().map { it.name },
        )
    }

    @Test
    fun enclosingChainIsBreadcrumbPath() {
        assertEquals(
            listOf("Outer", "inner", "local"),
            tree.enclosingSymbols(5).map { it.name },
        )
        assertEquals(listOf("Outer"), tree.enclosingSymbols(10).map { it.name })
        assertTrue(tree.enclosingSymbols(21).isEmpty())
    }

    @Test
    fun stickyHidesVisibleDeclarationAndCapsDeepest() {
        // First visible line inside `local`: all three declarations
        // are above the viewport, so all three pin.
        assertEquals(
            listOf("Outer", "inner", "local"),
            tree.stickySymbols(firstVisibleLine = 5).map { it.name },
        )
        // Declaration line itself visible: no sticky copy of it.
        assertEquals(
            listOf("Outer", "inner"),
            tree.stickySymbols(firstVisibleLine = 4).map { it.name },
        )
        // Cap keeps the deepest rows (closest context).
        assertEquals(
            listOf("inner", "local"),
            tree.stickySymbols(firstVisibleLine = 5, maxCount = 2).map { it.name },
        )
        assertTrue(tree.stickySymbols(firstVisibleLine = 0).isEmpty())
        assertTrue(tree.stickySymbols(firstVisibleLine = 5, maxCount = 0).isEmpty())
    }

    @Test
    fun leafPropertyNeverSticks() {
        // Line 12 is past the property on line 11; only the class pins.
        assertEquals(
            listOf("Outer"),
            tree.stickySymbols(firstVisibleLine = 12).map { it.name },
        )
    }
}

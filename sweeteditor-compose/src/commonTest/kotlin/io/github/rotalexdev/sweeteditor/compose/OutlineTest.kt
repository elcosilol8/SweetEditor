package io.github.rotalexdev.sweeteditor.compose

import io.github.rotalexdev.sweeteditor.core.DocumentSymbol
import io.github.rotalexdev.sweeteditor.core.SymbolKind
import kotlin.test.Test
import kotlin.test.assertEquals

class OutlineTest {

    @Test
    fun rowsCarryTreeDepth() {
        val tree = listOf(
            DocumentSymbol(
                "Outer", SymbolKind.CLASS, line = 0, column = 6, endLine = 9,
                children = listOf(
                    DocumentSymbol(
                        "inner", SymbolKind.METHOD, line = 1, column = 8, endLine = 3,
                    ),
                ),
            ),
            DocumentSymbol("main", SymbolKind.FUNCTION, line = 11, column = 4, endLine = 13),
        )
        val rows = outlineRows(tree)
        assertEquals(
            listOf("Outer" to 0, "inner" to 1, "main" to 0),
            rows.map { it.symbol.name to it.depth },
        )
        assertEquals("class", SymbolKind.CLASS.label())
        assertEquals("fun", SymbolKind.FUNCTION.label())
    }
}

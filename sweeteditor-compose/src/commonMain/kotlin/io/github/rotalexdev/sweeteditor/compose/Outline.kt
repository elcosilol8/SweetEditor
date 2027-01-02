package io.github.rotalexdev.sweeteditor.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.rotalexdev.sweeteditor.core.DocumentSymbol
import io.github.rotalexdev.sweeteditor.core.SymbolKind
import io.github.rotalexdev.sweeteditor.core.stickySymbols

/** One outline row: a symbol plus its tree [depth] for indentation. */
public data class OutlineRow(
    /** Symbol shown on this row. */
    public val symbol: DocumentSymbol,
    /** Nesting depth, 0 for roots. */
    public val depth: Int,
)

/** Flatten a symbol tree to indented rows, depth-first. */
public fun outlineRows(symbols: List<DocumentSymbol>): List<OutlineRow> {
    val out = mutableListOf<OutlineRow>()
    fun walk(level: List<DocumentSymbol>, depth: Int) {
        for (symbol in level) {
            out += OutlineRow(symbol, depth)
            walk(symbol.children, depth + 1)
        }
    }
    walk(symbols, 0)
    return out
}

/** Short kind tag a panel shows before the name, e.g. `class`. */
public fun SymbolKind.label(): String = when (this) {
    SymbolKind.MODULE -> "module"
    SymbolKind.NAMESPACE -> "namespace"
    SymbolKind.CLASS -> "class"
    SymbolKind.INTERFACE -> "interface"
    SymbolKind.STRUCT -> "struct"
    SymbolKind.ENUM -> "enum"
    SymbolKind.OBJECT -> "object"
    SymbolKind.TRAIT -> "trait"
    SymbolKind.FUNCTION -> "fun"
    SymbolKind.METHOD -> "method"
    SymbolKind.CONSTRUCTOR -> "init"
    SymbolKind.PROPERTY -> "property"
    SymbolKind.FIELD -> "field"
    SymbolKind.VARIABLE -> "var"
    SymbolKind.CONSTANT -> "const"
    SymbolKind.TYPE -> "type"
    SymbolKind.HEADING -> "heading"
    SymbolKind.KEY -> "key"
    SymbolKind.SECTION -> "section"
    SymbolKind.TAG -> "tag"
    SymbolKind.SELECTOR -> "selector"
    SymbolKind.TABLE -> "table"
}

/**
 * Sticky-scroll header: the declarations enclosing the first
 * visible line, pinned at the top of the viewport so context (which
 * class/function am I in) survives scrolling. Rows are the
 * [stickySymbols] chain; clicking one reports it through [onPick]
 * (the view jumps to its declaration). Renders nothing when the
 * chain is empty, so hosts can place it unconditionally.
 */
@Composable
public fun SweetEditorStickyScroll(
    symbols: List<DocumentSymbol>,
    firstVisibleLine: Int,
    theme: SweetEditorTheme,
    modifier: Modifier = Modifier,
    maxRows: Int = 5,
    fontSizeSp: Float = 13f,
    onPick: (DocumentSymbol) -> Unit = {},
) {
    val rows = symbols.stickySymbols(firstVisibleLine, maxRows)
    if (rows.isEmpty()) return
    Column(
        modifier = modifier
            .background(theme.background.copy(alpha = 0.96f))
            .semantics { contentDescription = "Sticky scroll" },
    ) {
        rows.forEachIndexed { index, symbol ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onPick(symbol) }
                    .padding(
                        start = (12 + index * 16).dp,
                        end = 12.dp,
                        top = 3.dp,
                        bottom = 3.dp,
                    ),
            ) {
                Text(
                    text = symbol.kind.label(),
                    color = theme.keyword,
                    fontSize = fontSizeSp.sp,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.padding(end = 8.dp),
                )
                Text(
                    text = symbol.name,
                    color = theme.foreground,
                    fontSize = fontSizeSp.sp,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                symbol.detail?.let { detail ->
                    Text(
                        text = detail,
                        color = theme.gutter,
                        fontSize = fontSizeSp.sp,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                    )
                }
            }
        }
        HorizontalDivider(color = theme.gutter.copy(alpha = 0.35f))
    }
}

/**
 * Outline panel: the symbol tree as indented Material 3 rows,
 * scrolling on its own. Clicking a row reports the symbol through
 * [onPick]; the host decides navigation (typically
 * `state.requestGoto(symbol.line, symbol.column)`). The symbol
 * enclosing [currentLine] is highlighted so the panel tracks the
 * caret. Empty symbols render an honest empty state, not a blank.
 */
@Composable
public fun SweetEditorOutline(
    symbols: List<DocumentSymbol>,
    theme: SweetEditorTheme,
    modifier: Modifier = Modifier,
    currentLine: Int = -1,
    fontSizeSp: Float = 13f,
    onPick: (DocumentSymbol) -> Unit = {},
) {
    val rows = outlineRows(symbols)
    Column(
        modifier = modifier
            .background(theme.background)
            .verticalScroll(rememberScrollState())
            .semantics { contentDescription = "Outline" },
    ) {
        if (rows.isEmpty()) {
            Text(
                text = "No symbols",
                color = theme.gutter,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(12.dp),
            )
        }
        for (row in rows) {
            val symbol = row.symbol
            val current = currentLine >= 0 && symbol.contains(currentLine) &&
                symbol.children.none { it.contains(currentLine) }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        if (current) theme.selection else theme.background,
                    )
                    .clickable { onPick(symbol) }
                    .padding(
                        start = (12 + row.depth * 16).dp,
                        end = 12.dp,
                        top = 4.dp,
                        bottom = 4.dp,
                    ),
            ) {
                Text(
                    text = symbol.kind.label(),
                    color = theme.keyword,
                    fontSize = fontSizeSp.sp,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.padding(end = 8.dp),
                )
                Text(
                    text = symbol.name,
                    color = theme.foreground,
                    fontSize = fontSizeSp.sp,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "${symbol.line + 1}",
                    color = theme.gutter,
                    fontSize = fontSizeSp.sp,
                    fontFamily = FontFamily.Monospace,
                )
            }
        }
    }
}

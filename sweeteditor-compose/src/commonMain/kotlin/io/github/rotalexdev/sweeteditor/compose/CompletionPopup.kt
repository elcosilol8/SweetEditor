package io.github.rotalexdev.sweeteditor.compose

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.rotalexdev.sweeteditor.core.CompletionItem
import io.github.rotalexdev.sweeteditor.core.CompletionKind

/**
 * Material 3 completion popup: a raised [Surface] holding a scrollable
 * list of [items], one row per item with its kind badge, label and
 * detail. The row at [selectedIndex] is highlighted with the theme's
 * secondary container colors and kept visible by scrolling the list
 * when the selection moves out of view, so the host can drive
 * [selectedIndex] from the keyboard while this popup only renders
 * state and reports picks through [onSelect] (state hoisting: the
 * popup owns no selection of its own).
 *
 * An out-of-range [selectedIndex] simply highlights nothing. An empty
 * [items] list renders an honest empty state instead of a blank box,
 * so the host may show the popup while a provider returns nothing.
 * Positioning (anchoring to the caret) is the host's job; pass it
 * through [modifier].
 */
@Composable
public fun CompletionPopup(
    items: List<CompletionItem>,
    selectedIndex: Int,
    onSelect: (CompletionItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.widthIn(min = 240.dp, max = 420.dp),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
        tonalElevation = 3.dp,
        shadowElevation = 8.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        if (items.isEmpty()) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                Text(
                    text = "No completions",
                    style = MaterialTheme.typography.titleSmall,
                )
                Text(
                    text = "Nothing matches the current prefix.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            val listState = rememberLazyListState()
            LaunchedEffect(selectedIndex, items.size) {
                if (selectedIndex in items.indices &&
                    listState.layoutInfo.visibleItemsInfo.none { it.index == selectedIndex }
                ) {
                    listState.animateScrollToItem(selectedIndex)
                }
            }
            LazyColumn(
                state = listState,
                modifier = Modifier.heightIn(max = 320.dp),
            ) {
                itemsIndexed(items) { index, item ->
                    if (index > 0) {
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                        )
                    }
                    CompletionRow(
                        item = item,
                        isSelected = index == selectedIndex,
                        onClick = { onSelect(item) },
                    )
                }
            }
        }
    }
}

/** One completion row: kind badge, label/detail, kind name. */
@Composable
private fun CompletionRow(
    item: CompletionItem,
    isSelected: Boolean,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val container = if (isSelected) scheme.secondaryContainer else Color.Transparent
    val headline = if (isSelected) scheme.onSecondaryContainer else scheme.onSurface
    val supporting = if (isSelected) {
        scheme.onSecondaryContainer.copy(alpha = 0.8f)
    } else {
        scheme.onSurfaceVariant
    }
    ListItem(
        headlineContent = {
            Text(
                text = item.label,
                style = MaterialTheme.typography.bodyMedium,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        supportingContent = item.detail?.let { detail ->
            @Composable {
                Text(
                    text = detail,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
        leadingContent = { KindBadge(item.kind) },
        trailingContent = {
            Text(
                text = item.kind.displayName(),
                style = MaterialTheme.typography.labelSmall,
            )
        },
        colors = ListItemDefaults.colors(
            containerColor = container,
            headlineColor = headline,
            supportingColor = supporting,
            leadingIconColor = headline,
            trailingIconColor = supporting,
        ),
        modifier = Modifier
            .semantics { selected = isSelected }
            .clickable(onClick = onClick),
    )
}

/** Small tonal badge with the kind abbreviation, colored per kind. */
@Composable
private fun KindBadge(kind: CompletionKind) {
    val scheme = MaterialTheme.colorScheme
    val (container, content) = when (kind) {
        CompletionKind.TEXT -> scheme.surfaceVariant to scheme.onSurfaceVariant
        CompletionKind.KEYWORD -> scheme.primaryContainer to scheme.onPrimaryContainer
        CompletionKind.FUNCTION -> scheme.tertiaryContainer to scheme.onTertiaryContainer
        CompletionKind.CLASS -> scheme.secondaryContainer to scheme.onSecondaryContainer
        CompletionKind.PROPERTY -> scheme.surfaceContainerHighest to scheme.onSurface
        CompletionKind.SNIPPET -> scheme.inverseSurface to scheme.inverseOnSurface
    }
    Surface(
        shape = MaterialTheme.shapes.small,
        color = container,
        contentColor = content,
        border = BorderStroke(1.dp, scheme.outlineVariant),
        modifier = Modifier.size(width = 32.dp, height = 24.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = kind.abbreviation(),
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
            )
        }
    }
}

private fun CompletionKind.abbreviation(): String = when (this) {
    CompletionKind.TEXT -> "Tx"
    CompletionKind.KEYWORD -> "Kw"
    CompletionKind.FUNCTION -> "Fn"
    CompletionKind.CLASS -> "Cl"
    CompletionKind.PROPERTY -> "Pr"
    CompletionKind.SNIPPET -> "Sn"
}

private fun CompletionKind.displayName(): String = when (this) {
    CompletionKind.TEXT -> "Text"
    CompletionKind.KEYWORD -> "Keyword"
    CompletionKind.FUNCTION -> "Function"
    CompletionKind.CLASS -> "Class"
    CompletionKind.PROPERTY -> "Property"
    CompletionKind.SNIPPET -> "Snippet"
}

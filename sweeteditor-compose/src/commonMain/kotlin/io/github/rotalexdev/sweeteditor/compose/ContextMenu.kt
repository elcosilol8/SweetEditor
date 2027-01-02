package io.github.rotalexdev.sweeteditor.compose

import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * Host item appended to the editor context menu, below the built-in
 * clipboard actions. Why a plain value: the menu is rebuilt on every
 * right-click from the current selection/clipboard state, so hosts
 * pass items computed for that moment instead of registering
 * callbacks up front.
 */
public data class EditorContextMenuItem(
    public val label: String,
    public val enabled: Boolean = true,
    /** Draw a divider above this item (host items after built-ins). */
    public val dividerBefore: Boolean = false,
    public val onClick: () -> Unit,
)

/**
 * Built-in context-menu entries with their enabled state, in display
 * order. Why disabled instead of hidden (unlike the touch selection
 * toolbar): a desktop menu keeps a stable shape, so Cut/Copy/Paste
 * grey out instead of making the menu jump between right-clicks.
 */
public fun contextMenuActions(
    hasSelection: Boolean,
    editable: Boolean,
    clipboardHasText: Boolean,
): List<Pair<SelectionToolbarAction, Boolean>> = listOf(
    SelectionToolbarAction.CUT to (hasSelection && editable),
    SelectionToolbarAction.COPY to hasSelection,
    SelectionToolbarAction.PASTE to (editable && clipboardHasText),
    SelectionToolbarAction.SELECT_ALL to true,
)

/** Display label for a built-in context-menu [action]. */
internal fun contextMenuLabel(action: SelectionToolbarAction): String = when (action) {
    SelectionToolbarAction.CUT -> "Cut"
    SelectionToolbarAction.COPY -> "Copy"
    SelectionToolbarAction.PASTE -> "Paste"
    SelectionToolbarAction.SELECT_ALL -> "Select all"
}

/**
 * Material 3 desktop context menu over [items] (built-ins first,
 * host items after a divider). State-hoisted like the selection
 * toolbar: the view owns visibility/anchor, builds the item list
 * from the current selection/clipboard state on every right-click,
 * and executes built-ins through the core session.
 */
@Composable
public fun SweetEditorContextMenu(
    expanded: Boolean,
    items: List<EditorContextMenuItem>,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        modifier = modifier,
    ) {
        for (item in items) {
            if (item.dividerBefore) HorizontalDivider()
            DropdownMenuItem(
                text = { Text(item.label) },
                enabled = item.enabled,
                onClick = {
                    onDismiss()
                    item.onClick()
                },
            )
        }
    }
}

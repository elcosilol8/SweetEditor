package io.github.rotalexdev.sweeteditor.compose

import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Actions offered by [SweetEditorSelectionToolbar]. */
public enum class SelectionToolbarAction { COPY, CUT, PASTE, SELECT_ALL }

/**
 * Which toolbar actions make sense right now. Why a pure function:
 * the enablement rule (copy/cut need a selection, cut/paste need an
 * editable editor, paste needs clipboard text) is testable without a
 * composition, and the view and any host toolbar share one rule.
 */
public fun selectionToolbarActions(
    hasSelection: Boolean,
    editable: Boolean,
    clipboardHasText: Boolean,
): List<SelectionToolbarAction> = buildList {
    if (hasSelection) add(SelectionToolbarAction.COPY)
    if (hasSelection && editable) add(SelectionToolbarAction.CUT)
    if (editable && clipboardHasText) add(SelectionToolbarAction.PASTE)
    add(SelectionToolbarAction.SELECT_ALL)
}

/**
 * Material 3 selection toolbar shown after long-press / word select.
 * Why built in: touch hosts have no hardware Ctrl+C/X/V, so without
 * this the clipboard the core session supports is unreachable on a
 * phone. State-hoisted like the search bar: the view owns visibility
 * and executes [onAction] through the core session.
 */
@Composable
public fun SweetEditorSelectionToolbar(
    actions: List<SelectionToolbarAction>,
    onAction: (SelectionToolbarAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (actions.isEmpty()) return
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shadowElevation = 6.dp,
    ) {
        Row {
            for (action in actions) {
                TextButton(onClick = { onAction(action) }) {
                    Text(
                        when (action) {
                            SelectionToolbarAction.COPY -> "Copy"
                            SelectionToolbarAction.CUT -> "Cut"
                            SelectionToolbarAction.PASTE -> "Paste"
                            SelectionToolbarAction.SELECT_ALL -> "Select all"
                        },
                    )
                }
            }
        }
    }
}

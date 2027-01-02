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

/** Top-left offset in px for the selection toolbar. */
internal data class SelectionToolbarOffset(val x: Float, val y: Float)

/**
 * Where the toolbar floats for a selection, in viewport px.
 *
 * Why anchored instead of fixed at the top: on a phone the actions
 * belong next to the selected text, above it when there is room and
 * below it near the top edge, always clamped inside the viewport so
 * a selection at a corner never pushes the toolbar off-screen.
 * [anchorCenterX] is the selection's horizontal center,
 * [selectionTop]/[selectionBottom] its vertical extent; all geometry
 * comes from the core render model, this only places the box.
 */
internal fun selectionToolbarOffset(
    anchorCenterX: Float,
    selectionTop: Float,
    selectionBottom: Float,
    toolbarWidth: Float,
    toolbarHeight: Float,
    viewportWidth: Float,
    viewportHeight: Float,
    gap: Float,
    margin: Float,
): SelectionToolbarOffset {
    val maxX = maxOf(margin, viewportWidth - toolbarWidth - margin)
    val x = (anchorCenterX - toolbarWidth / 2f).coerceIn(margin, maxX)
    val above = selectionTop - toolbarHeight - gap
    val y = if (above >= margin) {
        above
    } else {
        val maxY = maxOf(margin, viewportHeight - toolbarHeight - margin)
        (selectionBottom + gap).coerceIn(margin, maxY)
    }
    return SelectionToolbarOffset(x, y)
}

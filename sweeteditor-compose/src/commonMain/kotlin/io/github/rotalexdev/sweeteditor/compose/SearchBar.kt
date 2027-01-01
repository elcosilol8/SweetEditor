package io.github.rotalexdev.sweeteditor.compose

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp

/**
 * Material 3 find/replace bar for the editor, fully state-hoisted:
 * the host owns [query], the match bookkeeping ([matchCount] and the
 * zero-based [currentMatchIndex], `-1` when there is no current
 * match) and every action; this bar only renders them and reports
 * edits and button presses. It never searches the document itself.
 *
 * The counter reads `current / total` (for example `3 / 12`), says
 * "No matches" when a non-empty [query] matched nothing, and stays
 * blank for an empty query. Previous/next are disabled while
 * [matchCount] is zero. Enter jumps to the next match, Shift+Enter
 * to the previous one and Escape closes the bar, matching desktop
 * editor conventions; the query field grabs focus on first
 * composition unless [autoFocus] is false.
 *
 * The replace row appears only when the host opts in by passing
 * [replaceText] or a replace callback; its buttons stay disabled
 * until there is at least one match to replace. Positioning (for
 * example overlaying the editor's top end) is the host's job; pass
 * it through [modifier].
 *
 * Note the name intentionally mirrors the Material 3 search bar
 * concept; a host that also imports
 * `androidx.compose.material3.SearchBar` should alias one of them.
 */
@Composable
public fun SweetEditorSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    matchCount: Int,
    currentMatchIndex: Int,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    replaceText: String? = null,
    onReplaceTextChange: ((String) -> Unit)? = null,
    onReplace: (() -> Unit)? = null,
    onReplaceAll: (() -> Unit)? = null,
    autoFocus: Boolean = true,
) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(autoFocus) {
        if (autoFocus) focusRequester.requestFocus()
    }
    val hasMatches = matchCount > 0
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
        tonalElevation = 3.dp,
        shadowElevation = 4.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier.padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                OutlinedTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    placeholder = { Text("Find") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { if (hasMatches) onNext() }),
                    modifier = Modifier
                        .weight(1f)
                        .focusRequester(focusRequester)
                        .onPreviewKeyEvent { event ->
                            if (event.type != KeyEventType.KeyDown) {
                                false
                            } else {
                                when (event.key) {
                                    Key.Enter, Key.NumPadEnter -> {
                                        if (hasMatches) {
                                            if (event.isShiftPressed) onPrevious() else onNext()
                                        }
                                        true
                                    }
                                    Key.Escape -> {
                                        onClose()
                                        true
                                    }
                                    else -> false
                                }
                            }
                        },
                )
                Text(
                    text = matchCounterText(query, matchCount, currentMatchIndex),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (query.isNotEmpty() && !hasMatches) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.widthIn(min = 64.dp).padding(horizontal = 4.dp),
                )
                GlyphIconButton(
                    glyph = "↑",
                    description = "Previous match",
                    enabled = hasMatches,
                    onClick = onPrevious,
                )
                GlyphIconButton(
                    glyph = "↓",
                    description = "Next match",
                    enabled = hasMatches,
                    onClick = onNext,
                )
                GlyphIconButton(
                    glyph = "✕",
                    description = "Close search",
                    enabled = true,
                    onClick = onClose,
                )
            }
            if (replaceText != null || onReplace != null || onReplaceAll != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    OutlinedTextField(
                        value = replaceText ?: "",
                        onValueChange = { onReplaceTextChange?.invoke(it) },
                        placeholder = { Text("Replace with") },
                        singleLine = true,
                        enabled = onReplaceTextChange != null,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = { onReplace?.invoke() },
                        enabled = hasMatches && onReplace != null,
                    ) {
                        Text("Replace")
                    }
                    TextButton(
                        onClick = { onReplaceAll?.invoke() },
                        enabled = hasMatches && onReplaceAll != null,
                    ) {
                        Text("Replace all")
                    }
                }
            }
        }
    }
}

/**
 * Material 3 [IconButton] with a text glyph instead of an icon
 * vector: this module has no material-icons dependency, and adding
 * one just for three arrows is not worth it. The accessible name
 * comes from [description], never from the glyph itself.
 */
@Composable
private fun GlyphIconButton(
    glyph: String,
    description: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.semantics { contentDescription = description },
    ) {
        Text(
            text = glyph,
            style = MaterialTheme.typography.titleMedium,
            color = if (enabled) {
                MaterialTheme.colorScheme.onSurfaceVariant
            } else {
                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
            },
        )
    }
}

/** Counter label: blank, "No matches", or 1-based `current / total`. */
private fun matchCounterText(query: String, matchCount: Int, currentMatchIndex: Int): String =
    when {
        query.isEmpty() -> ""
        matchCount <= 0 -> "No matches"
        currentMatchIndex in 0 until matchCount -> "${currentMatchIndex + 1} / $matchCount"
        else -> "– / $matchCount"
    }

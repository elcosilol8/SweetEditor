package io.github.rotalexdev.sweeteditor.compose

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.rotalexdev.sweeteditor.core.Diagnostic
import io.github.rotalexdev.sweeteditor.core.DiagnosticSeverity

/**
 * Diagnostics whose range covers ([line], [column]), most severe
 * first. Why this exists: the compiled core only receives severity
 * and range, so [Diagnostic.message] and [Diagnostic.source] never
 * reach the screen unless the wrapper surfaces them; this is the
 * pure rule the view (and any host card) uses to decide what the
 * caret is standing on.
 *
 * The end column is inclusive: a caret parked right after the last
 * underlined character is still "on" the diagnostic, which is where
 * it lands after typing the offending token. A zero-width diagnostic
 * (`start == end`) matches only that exact column. Columns are
 * 0-based UTF-16 code units, like everywhere else in the wrapper.
 */
public fun diagnosticsAt(
    diagnostics: List<Diagnostic>,
    line: Int,
    column: Int,
): List<Diagnostic> = diagnostics
    .filter { it.line == line && column in it.start..it.end }
    .sortedWith(compareBy({ it.severity.ordinal }, { it.start }, { it.end }))

/**
 * The next ([forward]) or previous diagnostic relative to
 * ([line], [column]), wrapping around the document ends, or null
 * when [diagnostics] is empty.
 *
 * Comparison is by diagnostic start and strict: a diagnostic starting
 * exactly at the given position is skipped, so repeated calls walk
 * problem to problem instead of staying put, and several diagnostics
 * sharing one start are visited as one stop. Callers standing inside
 * a diagnostic should pass its start (the view does) so "previous"
 * does not return the diagnostic already shown.
 */
public fun adjacentDiagnostic(
    diagnostics: List<Diagnostic>,
    line: Int,
    column: Int,
    forward: Boolean,
): Diagnostic? {
    if (diagnostics.isEmpty()) return null
    val ordered = diagnostics.sortedWith(
        compareBy({ it.line }, { it.start }, { it.severity.ordinal }, { it.end }),
    )
    return if (forward) {
        ordered.firstOrNull { it.line > line || (it.line == line && it.start > column) }
            ?: ordered.first()
    } else {
        // Resolve to the first diagnostic of the target stop, so a
        // same-start group lands on its most severe member (the
        // ordering above) from either direction.
        val stop = ordered.lastOrNull {
            it.line < line || (it.line == line && it.start < column)
        } ?: ordered.last()
        ordered.first { it.line == stop.line && it.start == stop.start }
    }
}

/**
 * Material 3 card showing the diagnostics under the caret: severity
 * badge, message, and source/position per problem, with previous /
 * next problem navigation and a dismiss button.
 *
 * Why built in: without it a host diagnostic is only an underline —
 * its message and source stay host-side and the user cannot read
 * what is wrong or jump between problems, which every code editor
 * offers (hover/tap card plus F8 navigation). State-hoisted like
 * the search bar and selection toolbar: the view owns visibility,
 * anchoring and caret movement; this card only renders [diagnostics]
 * and reports [onPrevious] / [onNext] / [onDismiss]. An empty list
 * renders nothing, so hosts may compose it unconditionally.
 * Positioning is the host's job; pass it through [modifier].
 */
@Composable
public fun SweetEditorDiagnosticCard(
    diagnostics: List<Diagnostic>,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (diagnostics.isEmpty()) return
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier = modifier
            .widthIn(min = 240.dp, max = 440.dp)
            .semantics {
                contentDescription = buildString {
                    append(diagnostics.size)
                    append(if (diagnostics.size == 1) " problem: " else " problems: ")
                    append(
                        diagnostics.joinToString("; ") {
                            "${it.severity.displayName()}: ${it.message}"
                        },
                    )
                }
            },
        shape = MaterialTheme.shapes.medium,
        color = scheme.surfaceContainerHigh,
        contentColor = scheme.onSurface,
        tonalElevation = 3.dp,
        shadowElevation = 8.dp,
        border = BorderStroke(1.dp, scheme.outlineVariant),
    ) {
        Column {
            Row(
                modifier = Modifier.padding(start = 12.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = if (diagnostics.size == 1) {
                        "1 problem"
                    } else {
                        "${diagnostics.size} problems"
                    },
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.weight(1f),
                )
                DiagnosticGlyphButton("↑", "Previous problem", onPrevious)
                DiagnosticGlyphButton("↓", "Next problem", onNext)
                DiagnosticGlyphButton("✕", "Dismiss problems", onDismiss)
            }
            HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.5f))
            Column(
                modifier = Modifier
                    .heightIn(max = 240.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                for (diagnostic in diagnostics) {
                    DiagnosticRow(diagnostic)
                }
            }
        }
    }
}

/** One problem: severity badge beside message and source/position. */
@Composable
private fun DiagnosticRow(diagnostic: Diagnostic) {
    val scheme = MaterialTheme.colorScheme
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SeverityBadge(diagnostic.severity)
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = diagnostic.message,
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                text = buildString {
                    diagnostic.source?.takeIf { it.isNotBlank() }?.let {
                        append(it)
                        append(" · ")
                    }
                    append("Line ${diagnostic.line + 1}, column ${diagnostic.start + 1}")
                },
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
        }
    }
}

/** Tonal severity badge, colored from the Material 3 scheme roles. */
@Composable
private fun SeverityBadge(severity: DiagnosticSeverity) {
    val scheme = MaterialTheme.colorScheme
    val (container, content) = when (severity) {
        DiagnosticSeverity.ERROR -> scheme.errorContainer to scheme.onErrorContainer
        DiagnosticSeverity.WARNING -> scheme.tertiaryContainer to scheme.onTertiaryContainer
        DiagnosticSeverity.INFO -> scheme.secondaryContainer to scheme.onSecondaryContainer
        DiagnosticSeverity.HINT -> scheme.surfaceVariant to scheme.onSurfaceVariant
    }
    Surface(
        shape = MaterialTheme.shapes.small,
        color = container,
        contentColor = content,
        border = BorderStroke(1.dp, scheme.outlineVariant),
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = severity.displayName(),
                style = MaterialTheme.typography.labelSmall,
            )
        }
    }
}

/**
 * Material 3 [IconButton] with a text glyph: this module has no
 * material-icons dependency (same choice as the search bar), and the
 * accessible name comes from [description], never the glyph.
 */
@Composable
private fun DiagnosticGlyphButton(
    glyph: String,
    description: String,
    onClick: () -> Unit,
) {
    IconButton(
        onClick = onClick,
        modifier = Modifier.semantics { contentDescription = description },
    ) {
        Text(
            text = glyph,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun DiagnosticSeverity.displayName(): String = when (this) {
    DiagnosticSeverity.ERROR -> "Error"
    DiagnosticSeverity.WARNING -> "Warning"
    DiagnosticSeverity.INFO -> "Info"
    DiagnosticSeverity.HINT -> "Hint"
}

/** Top-left offset in px for the diagnostic card. */
internal data class DiagnosticCardOffset(val x: Float, val y: Float)

/**
 * Where the diagnostic card floats for a caret line, in viewport px.
 *
 * Below the line when it fits (the underline and the code being read
 * stay visible, unlike the selection toolbar which prefers above),
 * above it near the bottom edge, always clamped inside the viewport
 * so a problem at a corner never pushes the card off-screen.
 * [anchorX] is the caret's x, [lineTop]/[lineBottom] the caret
 * line's vertical extent; geometry comes from the core render model,
 * this only places the box.
 */
internal fun diagnosticCardOffset(
    anchorX: Float,
    lineTop: Float,
    lineBottom: Float,
    cardWidth: Float,
    cardHeight: Float,
    viewportWidth: Float,
    viewportHeight: Float,
    gap: Float,
    margin: Float,
): DiagnosticCardOffset {
    val maxX = maxOf(margin, viewportWidth - cardWidth - margin)
    val x = anchorX.coerceIn(margin, maxX)
    val below = lineBottom + gap
    val y = if (below + cardHeight <= viewportHeight - margin) {
        below
    } else {
        val maxY = maxOf(margin, viewportHeight - cardHeight - margin)
        (lineTop - cardHeight - gap).coerceIn(margin, maxY)
    }
    return DiagnosticCardOffset(x, y)
}

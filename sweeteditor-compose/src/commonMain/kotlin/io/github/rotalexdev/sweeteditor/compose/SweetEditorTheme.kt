package io.github.rotalexdev.sweeteditor.compose

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import io.github.rotalexdev.sweeteditor.core.TokenKind

/**
 * Editor colors as a plain immutable value: the host owns the choice
 * (state hoisting) and passes it to [SweetEditorView], or passes
 * nothing and lets the view derive one from the surrounding
 * Material 3 theme via [fromColorScheme].
 *
 * The no-arg default is the original dark scheme, kept so existing
 * hosts that construct `SweetEditorTheme()` explicitly see no
 * change. For a theme that follows the app, use
 * [sweetEditorThemeFromMaterialTheme] or
 * `SweetEditorTheme.fromColorScheme(MaterialTheme.colorScheme)` and
 * `copy(...)` the roles that need a different accent; syntax colors
 * are a starting point, not a full syntax palette.
 */
public data class SweetEditorTheme(
    val background: Color = Color(0xFF0A1128), val foreground: Color = Color(0xFFF8F9FA),
    val keyword: Color = Color(0xFFFFC300), val string: Color = Color(0xFF06D6A0),
    val number: Color = Color(0xFF4CC9F0), val comment: Color = Color(0xFF9AA5B1),
    val type: Color = Color(0xFF4CC9F0), val gutter: Color = Color(0xFF9AA5B1),
    val selection: Color = Color(0x664CC9F0), val cursor: Color = Color(0xFFFFC300),
    val function: Color = Color(0xFF82AAFF), val property: Color = Color(0xFFADD7FF),
    val annotation: Color = Color(0xFFFFCB6B), val operator: Color = Color(0xFF89DDFF),
    val punctuation: Color = Color(0xFF9AA5B1), val tag: Color = Color(0xFFFF7A93),
    val attribute: Color = Color(0xFFFFCB6B), val constant: Color = Color(0xFFF78C6C),
    val preprocessor: Color = Color(0xFFC792EA),
    val parameter: Color = Color(0xFFFFCB6B), val variable: Color = Color(0xFFF8F9FA),
    val invalid: Color = Color(0xFFFF5370),
) {
    /** Color registered with the core for syntax spans of [kind]. */
    public fun color(kind: TokenKind): Color = when (kind) {
        TokenKind.KEYWORD -> keyword
        TokenKind.STRING -> string
        TokenKind.NUMBER -> number
        TokenKind.COMMENT -> comment
        TokenKind.TYPE -> type
        TokenKind.PLAIN -> foreground
        TokenKind.FUNCTION -> function
        TokenKind.PROPERTY -> property
        TokenKind.ANNOTATION -> annotation
        TokenKind.OPERATOR -> operator
        TokenKind.PUNCTUATION -> punctuation
        TokenKind.TAG -> tag
        TokenKind.ATTRIBUTE -> attribute
        TokenKind.CONSTANT -> constant
        TokenKind.PREPROCESSOR -> preprocessor
        TokenKind.PARAMETER -> parameter
        TokenKind.VARIABLE -> variable
        TokenKind.INVALID -> invalid
    }

    public companion object {
        /**
         * Derives an editor theme from a Material 3 [colorScheme], so
         * the editor follows the app's light/dark and dynamic color
         * instead of carrying its own palette. Pure and
         * non-composable: pass `MaterialTheme.colorScheme` (or a
         * scheme built with `lightColorScheme()` /
         * `darkColorScheme()`) from wherever the host owns it.
         *
         * Role mapping: background `surface`, foreground
         * `onSurface`, keyword and cursor `primary`, string
         * `tertiary`, number `secondary`, type
         * `onPrimaryContainer` (a distinct shade of the primary
         * family, readable on `surface` in both light and dark
         * schemes), comment and gutter `onSurfaceVariant`, selection
         * `primary` at 30% alpha. Accent roles are designed as
         * foregrounds on `surface`, which is why they double as
         * syntax colors; hosts wanting a richer syntax palette
         * `copy(...)` over the result.
         */
        public fun fromColorScheme(colorScheme: ColorScheme): SweetEditorTheme =
            SweetEditorTheme(
                background = colorScheme.surface,
                foreground = colorScheme.onSurface,
                keyword = colorScheme.primary,
                string = colorScheme.tertiary,
                number = colorScheme.secondary,
                comment = colorScheme.onSurfaceVariant,
                type = colorScheme.onPrimaryContainer,
                gutter = colorScheme.onSurfaceVariant,
                selection = colorScheme.primary.copy(alpha = 0.30f),
                cursor = colorScheme.primary,
                function = colorScheme.onPrimaryContainer,
                property = colorScheme.onSecondaryContainer,
                annotation = colorScheme.onTertiaryContainer,
                operator = colorScheme.secondary,
                punctuation = colorScheme.onSurfaceVariant,
                tag = colorScheme.primary,
                attribute = colorScheme.onTertiaryContainer,
                constant = colorScheme.error,
                preprocessor = colorScheme.tertiary,
                parameter = colorScheme.onTertiaryContainer,
                variable = colorScheme.onSurface,
                invalid = colorScheme.error,
            )
    }
}

/**
 * [SweetEditorTheme] derived from the surrounding [MaterialTheme]:
 * `SweetEditorTheme.fromColorScheme(MaterialTheme.colorScheme)`.
 * This is what [SweetEditorView] uses when its `theme` parameter is
 * left null, so an editor inside a Material 3 app matches the app
 * (including dark mode and dynamic color) with no wiring. Without
 * a [MaterialTheme] ancestor it falls back to the default light
 * color scheme, the same default Material 3 itself uses.
 */
@Composable
public fun sweetEditorThemeFromMaterialTheme(): SweetEditorTheme =
    SweetEditorTheme.fromColorScheme(MaterialTheme.colorScheme)

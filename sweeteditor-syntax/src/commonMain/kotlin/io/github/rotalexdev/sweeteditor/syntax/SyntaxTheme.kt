package io.github.rotalexdev.sweeteditor.syntax

import io.github.rotalexdev.sweeteditor.core.TokenKind

/**
 * Syntax colors as plain ARGB ints, one per [TokenKind], plus the
 * editor background/foreground they sit on. Why ints and not Compose
 * `Color`: this module is UI-free, so hosts on any target (and the
 * core's `registerTextStyle`, which takes ARGB) consume it directly;
 * the Compose sample converts with `Color(argb)`.
 *
 * [Dark] and [Light] are the shipped presets. Their hues follow the
 * Material 3 role logic the editor theme uses (primary-family
 * keywords, tertiary strings, secondary numbers, error constants) at
 * contrast readable on their background in both modes; hosts wanting
 * exact app colors derive from their `ColorScheme` instead via
 * `SweetEditorTheme.fromColorScheme` and use this theme only as the
 * span-color source for non-Compose hosts.
 */
public data class SyntaxTheme(
    /** Editor background ARGB. */
    public val background: Int,
    /** Default text ARGB. */
    public val foreground: Int,
    /** Per-kind ARGB; kinds missing here fall back to [foreground]. */
    public val colors: Map<TokenKind, Int>,
) {
    /** ARGB for [kind], [foreground] when the theme does not color it. */
    public fun color(kind: TokenKind): Int = colors[kind] ?: foreground

    /** Style id the view registers for [kind] (`ordinal + 1`, core convention). */
    public fun styleId(kind: TokenKind): Int = kind.ordinal + 1

    public companion object {
        /** Dark preset on the editor's `#0A1128` background. */
        public val Dark: SyntaxTheme = SyntaxTheme(
            background = 0xFF0A1128.toInt(),
            foreground = 0xFFF8F9FA.toInt(),
            colors = mapOf(
                TokenKind.KEYWORD to 0xFFFFC300.toInt(),
                TokenKind.STRING to 0xFF06D6A0.toInt(),
                TokenKind.NUMBER to 0xFF4CC9F0.toInt(),
                TokenKind.COMMENT to 0xFF9AA5B1.toInt(),
                TokenKind.TYPE to 0xFF4CC9F0.toInt(),
                TokenKind.FUNCTION to 0xFF82AAFF.toInt(),
                TokenKind.PROPERTY to 0xFFADD7FF.toInt(),
                TokenKind.ANNOTATION to 0xFFFFCB6B.toInt(),
                TokenKind.OPERATOR to 0xFF89DDFF.toInt(),
                TokenKind.PUNCTUATION to 0xFF9AA5B1.toInt(),
                TokenKind.TAG to 0xFFFF7A93.toInt(),
                TokenKind.ATTRIBUTE to 0xFFFFCB6B.toInt(),
                TokenKind.CONSTANT to 0xFFF78C6C.toInt(),
                TokenKind.PREPROCESSOR to 0xFFC792EA.toInt(),
                TokenKind.PARAMETER to 0xFFFFCB6B.toInt(),
                TokenKind.VARIABLE to 0xFFF8F9FA.toInt(),
                TokenKind.INVALID to 0xFFFF5370.toInt(),
            ),
        )

        /** Light preset on a near-white background. */
        public val Light: SyntaxTheme = SyntaxTheme(
            background = 0xFFF8F9FA.toInt(),
            foreground = 0xFF0A1128.toInt(),
            colors = mapOf(
                TokenKind.KEYWORD to 0xFF9A6B00.toInt(),
                TokenKind.STRING to 0xFF067A5B.toInt(),
                TokenKind.NUMBER to 0xFF0369A1.toInt(),
                TokenKind.COMMENT to 0xFF5B6770.toInt(),
                TokenKind.TYPE to 0xFF0369A1.toInt(),
                TokenKind.FUNCTION to 0xFF1D4ED8.toInt(),
                TokenKind.PROPERTY to 0xFF0F766E.toInt(),
                TokenKind.ANNOTATION to 0xFFB45309.toInt(),
                TokenKind.OPERATOR to 0xFF0369A1.toInt(),
                TokenKind.PUNCTUATION to 0xFF5B6770.toInt(),
                TokenKind.TAG to 0xFFBE123C.toInt(),
                TokenKind.ATTRIBUTE to 0xFFB45309.toInt(),
                TokenKind.CONSTANT to 0xFFC2410C.toInt(),
                TokenKind.PREPROCESSOR to 0xFF7C3AED.toInt(),
                TokenKind.PARAMETER to 0xFFB45309.toInt(),
                TokenKind.VARIABLE to 0xFF0A1128.toInt(),
                TokenKind.INVALID to 0xFFB91C1C.toInt(),
            ),
        )
    }
}

/** Builder for [syntaxTheme]; unset kinds inherit from [base]. */
public class SyntaxThemeBuilder internal constructor(
    private val base: SyntaxTheme,
) {
    private var background: Int = base.background
    private var foreground: Int = base.foreground
    private val colors: MutableMap<TokenKind, Int> = base.colors.toMutableMap()

    /** Overrides the editor background ARGB. */
    public fun background(argb: Int): Unit { background = argb }

    /** Overrides the default text ARGB. */
    public fun foreground(argb: Int): Unit { foreground = argb }

    /** Overrides the color of one token [kind]. */
    public fun color(kind: TokenKind, argb: Int): Unit { colors[kind] = argb }

    internal fun build(): SyntaxTheme = SyntaxTheme(background, foreground, colors.toMap())
}

/**
 * Builds a [SyntaxTheme] from [base] (dark by default):
 *
 * ```
 * val theme = syntaxTheme(SyntaxTheme.Light) {
 *     color(TokenKind.KEYWORD, 0xFF7C3AED.toInt())
 * }
 * ```
 */
public fun syntaxTheme(
    base: SyntaxTheme = SyntaxTheme.Dark,
    block: SyntaxThemeBuilder.() -> Unit,
): SyntaxTheme = SyntaxThemeBuilder(base).apply(block).build()

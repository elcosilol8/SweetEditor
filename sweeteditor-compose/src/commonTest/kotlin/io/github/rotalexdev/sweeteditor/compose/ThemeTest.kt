package io.github.rotalexdev.sweeteditor.compose

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import io.github.rotalexdev.sweeteditor.core.TokenKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class ThemeTest {
    @Test fun themeMapsEveryTokenKind() {
        val theme = SweetEditorTheme()
        assertEquals(theme.keyword, theme.color(TokenKind.KEYWORD))
        assertEquals(theme.string, theme.color(TokenKind.STRING))
        assertEquals(theme.number, theme.color(TokenKind.NUMBER))
        assertEquals(theme.comment, theme.color(TokenKind.COMMENT))
        assertEquals(theme.type, theme.color(TokenKind.TYPE))
        assertEquals(theme.foreground, theme.color(TokenKind.PLAIN))
    }

    @Test fun fromColorSchemeMapsMaterialRoles() {
        val scheme = lightColorScheme()
        val theme = SweetEditorTheme.fromColorScheme(scheme)
        assertEquals(scheme.surface, theme.background)
        assertEquals(scheme.onSurface, theme.foreground)
        assertEquals(scheme.primary, theme.keyword)
        assertEquals(scheme.tertiary, theme.string)
        assertEquals(scheme.secondary, theme.number)
        assertEquals(scheme.onSurfaceVariant, theme.comment)
        assertEquals(scheme.onPrimaryContainer, theme.type)
        assertEquals(scheme.onSurfaceVariant, theme.gutter)
        assertEquals(scheme.primary.copy(alpha = 0.30f), theme.selection)
        assertEquals(scheme.primary, theme.cursor)
    }

    @Test fun fromColorSchemeFollowsLightAndDark() {
        val light = SweetEditorTheme.fromColorScheme(lightColorScheme())
        val dark = SweetEditorTheme.fromColorScheme(darkColorScheme())
        assertNotEquals(light.background, dark.background)
        assertNotEquals(light.foreground, dark.foreground)
        // The derived theme is a starting point: copy() overrides stick.
        assertEquals(light.keyword, dark.copy(keyword = light.keyword).keyword)
    }
}

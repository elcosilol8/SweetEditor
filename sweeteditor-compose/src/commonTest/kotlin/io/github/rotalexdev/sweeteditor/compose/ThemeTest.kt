package io.github.rotalexdev.sweeteditor.compose
import io.github.rotalexdev.sweeteditor.core.TokenKind
import kotlin.test.Test
import kotlin.test.assertEquals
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
}

package io.github.rotalexdev.sweeteditor.compose

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import io.github.rotalexdev.sweeteditor.core.EditorKeyBinding
import io.github.rotalexdev.sweeteditor.core.KeyChord
import io.github.rotalexdev.sweeteditor.core.KeyModifier

/**
 * Compose [Key] to the core's `KeyCode` wire value, or null for keys
 * the keymap cannot bind (function keys, media keys, bare
 * modifiers). Letters/digits use ASCII, named keys the core's own
 * codes (Backspace 8, Tab 9, Enter 13, Escape 27, Space 32,
 * PageUp/Down 33/34, End 35, Home 36, arrows 37..40, Delete 46).
 * Period has no code of its own: ASCII 46 is the core's Delete.
 */
internal fun editorKeyCode(key: Key): Int? = when (key) {
    Key.Backspace -> 8
    Key.Tab -> 9
    Key.Enter, Key.NumPadEnter -> 13
    Key.Escape -> 27
    Key.Spacebar -> 32
    Key.PageUp -> 33
    Key.PageDown -> 34
    Key.MoveEnd -> 35
    Key.MoveHome -> 36
    Key.DirectionLeft -> 37
    Key.DirectionUp -> 38
    Key.DirectionRight -> 39
    Key.DirectionDown -> 40
    Key.Delete -> 46
    Key.Minus -> 45
    Key.Equals -> 61
    Key.Comma -> 44
    Key.Slash -> 47
    Key.Semicolon -> 59
    Key.Apostrophe -> 39
    Key.LeftBracket -> 91
    Key.RightBracket -> 93
    Key.Backslash -> 92
    Key.Grave -> 96
    else -> LETTER_KEYS[key] ?: DIGIT_KEYS[key]
}

private val LETTER_KEYS: Map<Key, Int> = listOf(
    Key.A, Key.B, Key.C, Key.D, Key.E, Key.F, Key.G, Key.H, Key.I,
    Key.J, Key.K, Key.L, Key.M, Key.N, Key.O, Key.P, Key.Q, Key.R,
    Key.S, Key.T, Key.U, Key.V, Key.W, Key.X, Key.Y, Key.Z,
).mapIndexed { index, key -> key to ('A'.code + index) }.toMap()

private val DIGIT_KEYS: Map<Key, Int> = listOf(
    Key.Zero, Key.One, Key.Two, Key.Three, Key.Four,
    Key.Five, Key.Six, Key.Seven, Key.Eight, Key.Nine,
).mapIndexed { index, key -> key to ('0'.code + index) }.toMap()

/** The chord a Compose key-down [event] represents, or null if unbindable. */
internal fun keyChordOf(event: KeyEvent): KeyChord? {
    val code = editorKeyCode(event.key) ?: return null
    val modifiers = buildSet {
        if (event.isShiftPressed) add(KeyModifier.SHIFT)
        if (event.isCtrlPressed) add(KeyModifier.CTRL)
        if (event.isAltPressed) add(KeyModifier.ALT)
        if (event.isMetaPressed) add(KeyModifier.META)
    }
    return KeyChord(modifiers, code)
}

/**
 * Which binding a [chord] press resolves to, given the [pending]
 * first chord of a two-chord sequence (null when none). Returns the
 * binding to execute, or null when the press starts/continues no
 * binding. A press matching a two-chord first chord executes
 * nothing yet: [isSequenceStart] tells the caller to arm [pending]
 * and forward the press so the core's own sequence state agrees.
 */
internal fun resolveKeyBinding(
    bindings: List<EditorKeyBinding>,
    pending: KeyChord?,
    chord: KeyChord,
): EditorKeyBinding? {
    if (pending != null) {
        bindings.firstOrNull { it.first == pending && it.second == chord }
            ?.let { return it }
    }
    return bindings.firstOrNull { it.second == null && it.first == chord }
}

/** True when [chord] starts a two-chord sequence in [bindings]. */
internal fun isSequenceStart(bindings: List<EditorKeyBinding>, chord: KeyChord): Boolean =
    bindings.any { it.second != null && it.first == chord }

package io.github.rotalexdev.sweeteditor.core

/**
 * Built-in editor commands a key binding can resolve to. Ordinals are
 * the core's `EditorBuiltinCommand` wire ids (0=[NONE] ..
 * 34=[TRIGGER_COMPLETION]), so never reorder. Host-defined commands
 * use ids above [TRIGGER_COMPLETION]'s ordinal and come back to the
 * host instead of executing in the core.
 */
public enum class EditorBuiltinCommand {
    NONE,
    CURSOR_LEFT,
    CURSOR_RIGHT,
    CURSOR_UP,
    CURSOR_DOWN,
    CURSOR_LINE_START,
    CURSOR_LINE_END,
    CURSOR_PAGE_UP,
    CURSOR_PAGE_DOWN,
    SELECT_LEFT,
    SELECT_RIGHT,
    SELECT_UP,
    SELECT_DOWN,
    SELECT_LINE_START,
    SELECT_LINE_END,
    SELECT_PAGE_UP,
    SELECT_PAGE_DOWN,
    SELECT_ALL,
    BACKSPACE,
    DELETE_FORWARD,
    INSERT_TAB,
    INSERT_NEWLINE,
    INSERT_LINE_ABOVE,
    INSERT_LINE_BELOW,
    UNDO,
    REDO,
    MOVE_LINE_UP,
    MOVE_LINE_DOWN,
    COPY_LINE_UP,
    COPY_LINE_DOWN,
    DELETE_LINE,
    COPY,
    PASTE,
    CUT,
    TRIGGER_COMPLETION,
    ;

    public companion object {
        /** Command for a wire [id], or null when it is host-defined. */
        public fun fromId(id: Int): EditorBuiltinCommand? = entries.getOrNull(id)
    }
}

/** Modifier keys of a [KeyChord]; [bit] is the core wire bitmask. */
public enum class KeyModifier(public val bit: Int) {
    SHIFT(1),
    CTRL(2),
    ALT(4),
    META(8),
}

/**
 * Named keys a chord can bind, with the core's `KeyCode` wire values.
 * Letters and digits bind by their ASCII code through
 * [KeyChord.letter] / [KeyChord.digit]; the core only names the few
 * letters its default map uses, but any ASCII code resolves.
 */
public enum class EditorKey(public val keyCode: Int) {
    BACKSPACE(8),
    TAB(9),
    ENTER(13),
    ESCAPE(27),
    SPACE(32),
    PAGE_UP(33),
    PAGE_DOWN(34),
    END(35),
    HOME(36),
    LEFT(37),
    UP(38),
    RIGHT(39),
    DOWN(40),
    DELETE(46),
    MINUS(45),
    EQUALS(61),
    COMMA(44),
    SLASH(47),
    SEMICOLON(59),
    APOSTROPHE(39),
    LEFT_BRACKET(91),
    RIGHT_BRACKET(93),
    BACKSLASH(92),
    GRAVE(96),
}

/**
 * One key press: [modifiers] held plus a [keyCode]. Why a typed
 * chord over the raw wire pair: hosts write
 * `KeyChord.ctrl('K')` instead of memorizing modifier bits and ASCII
 * codes, and the conversion to the wire form stays in one place.
 */
public data class KeyChord(
    public val modifiers: Set<KeyModifier> = emptySet(),
    public val keyCode: Int,
) {
    init {
        require(keyCode in 1..0xFFFF) { "Key chord keyCode out of range: $keyCode" }
    }

    /** Wire form for `editor_set_keymap`. */
    public fun toCore(): CoreKeyChord = CoreKeyChord(
        modifiers = modifiers.fold(0) { acc, modifier -> acc or modifier.bit },
        keyCode = keyCode,
    )

    public companion object {
        /** Plain key, no modifiers. */
        public fun key(key: EditorKey): KeyChord = KeyChord(keyCode = key.keyCode)

        /** Letter key (case-insensitive), no modifiers. */
        public fun letter(letter: Char): KeyChord {
            require(letter.isLetter()) { "Not a letter key: $letter" }
            return KeyChord(keyCode = letter.uppercaseChar().code)
        }

        /** Digit key, no modifiers. */
        public fun digit(digit: Char): KeyChord {
            require(digit.isDigit()) { "Not a digit key: $digit" }
            return KeyChord(keyCode = digit.code)
        }

        /** Ctrl+letter (Cmd on macOS hosts usually binds [meta] too). */
        public fun ctrl(letter: Char): KeyChord =
            letter(letter).copy(modifiers = setOf(KeyModifier.CTRL))

        /** Cmd/Meta+letter. */
        public fun meta(letter: Char): KeyChord =
            letter(letter).copy(modifiers = setOf(KeyModifier.META))

        /** Ctrl+Shift+letter. */
        public fun ctrlShift(letter: Char): KeyChord =
            letter(letter).copy(modifiers = setOf(KeyModifier.CTRL, KeyModifier.SHIFT))

        /** Alt+letter. */
        public fun alt(letter: Char): KeyChord =
            letter(letter).copy(modifiers = setOf(KeyModifier.ALT))
    }
}

/**
 * One binding: [first] (plus [second] for two-chord sequences, null
 * for single-chord) resolves to [commandId] — a built-in ordinal or
 * a host-defined id above the built-in range.
 */
public data class EditorKeyBinding(
    public val first: KeyChord,
    public val second: KeyChord? = null,
    public val commandId: Int,
) {
    init {
        require(commandId > 0) { "Key binding commandId must be positive: $commandId" }
    }

    /** Binding to a built-in [command]. */
    public constructor(
        first: KeyChord,
        command: EditorBuiltinCommand,
        second: KeyChord? = null,
    ) : this(first, second, command.ordinal)

    /** The built-in command, or null when [commandId] is host-defined. */
    public val builtinCommand: EditorBuiltinCommand?
        get() = EditorBuiltinCommand.fromId(commandId)

    /** Wire form for `editor_set_keymap`. */
    public fun toCore(): CoreKeyBinding = CoreKeyBinding(
        first = first.toCore(),
        second = second?.toCore() ?: CoreKeyChord(),
        command = commandId,
    )
}

/**
 * Host key map: an immutable list of [EditorKeyBinding]s handed to
 * the editor view as a composable input. Why immutable: swapping the
 * instance is how a host rebinds keys, and the view re-feeds the core
 * only when the instance changes. [Empty] clears custom bindings,
 * restoring the core defaults.
 */
public data class EditorKeymap(
    public val bindings: List<EditorKeyBinding> = emptyList(),
) {
    /** Wire payload for `editor_set_keymap`. */
    public fun encode(): ByteArray = encodeKeymap(bindings.map { it.toCore() })

    public companion object {
        /** No custom bindings; core defaults apply. */
        public val Empty: EditorKeymap = EditorKeymap()
    }
}

/** Builder behind [editorKeymap]; bindings append in call order. */
public class EditorKeymapBuilder {
    private val bindings = mutableListOf<EditorKeyBinding>()

    /** Bind [chord] to a built-in [command]. */
    public fun bind(chord: KeyChord, command: EditorBuiltinCommand) {
        bindings += EditorKeyBinding(chord, command)
    }

    /** Bind a two-chord sequence ([first] then [second]) to [command]. */
    public fun bind(first: KeyChord, second: KeyChord, command: EditorBuiltinCommand) {
        bindings += EditorKeyBinding(first, command, second)
    }

    /**
     * Bind [chord] to a host-defined [commandId] (above the built-in
     * range); the view reports it back instead of executing it.
     */
    public fun bindCustom(chord: KeyChord, commandId: Int) {
        require(commandId > EditorBuiltinCommand.TRIGGER_COMPLETION.ordinal) {
            "Custom commandId must exceed the built-in range: $commandId"
        }
        bindings += EditorKeyBinding(chord, commandId = commandId)
    }

    internal fun build(): EditorKeymap = EditorKeymap(bindings.toList())
}

/**
 * Build an [EditorKeymap]:
 * ```
 * val keymap = editorKeymap {
 *     bind(KeyChord.ctrl('K'), EditorBuiltinCommand.SELECT_ALL)
 *     bind(KeyChord.ctrl('K'), KeyChord.ctrl('C'), EditorBuiltinCommand.COPY)
 *     bindCustom(KeyChord.ctrlShift('P'), commandId = 100)
 * }
 * ```
 */
public fun editorKeymap(block: EditorKeymapBuilder.() -> Unit): EditorKeymap =
    EditorKeymapBuilder().apply(block).build()

package io.github.rotalexdev.sweeteditor.textmate

/**
 * Minimal JSON value model for grammar files. Why own instead of
 * kotlinx-serialization: the project has no serialization dependency,
 * a grammar is a plain tree of objects/arrays/strings, and pulling a
 * serialization runtime into every target for one optional module
 * would inflate all consumers. This parser is deliberately small and
 * strict: it accepts exactly RFC 8259 JSON and reports the character
 * position of every failure.
 */
internal sealed interface JsonValue {
    class Obj(val entries: Map<String, JsonValue>) : JsonValue
    class Arr(val items: List<JsonValue>) : JsonValue
    class Str(val value: String) : JsonValue
    class Num(val raw: String) : JsonValue
    class Bool(val value: Boolean) : JsonValue
    object Null : JsonValue
}

/** Parses [json] or throws [TextMateException] with the error position. */
internal fun parseJson(json: String): JsonValue = JsonParser(json).parse()

private class JsonParser(private val text: String) {
    private var pos: Int = 0

    fun parse(): JsonValue {
        val value = readValue(depth = 0)
        skipWhitespace()
        if (pos != text.length) fail("trailing content after JSON value")
        return value
    }

    private fun fail(message: String): Nothing =
        throw TextMateException("invalid grammar JSON: $message", pos)

    private fun skipWhitespace() {
        while (pos < text.length &&
            (text[pos] == ' ' || text[pos] == '\t' || text[pos] == '\n' || text[pos] == '\r')
        ) {
            pos++
        }
    }

    private fun readValue(depth: Int): JsonValue {
        if (depth > MAX_DEPTH) fail("JSON nested deeper than $MAX_DEPTH levels")
        skipWhitespace()
        if (pos >= text.length) fail("unexpected end of input")
        return when (text[pos]) {
            '{' -> readObject(depth)
            '[' -> readArray(depth)
            '"' -> JsonValue.Str(readString())
            't' -> readLiteral("true", JsonValue.Bool(true))
            'f' -> readLiteral("false", JsonValue.Bool(false))
            'n' -> readLiteral("null", JsonValue.Null)
            '-', in '0'..'9' -> readNumber()
            else -> fail("unexpected character '${text[pos]}'")
        }
    }

    private fun readObject(depth: Int): JsonValue {
        pos++ // '{'
        val entries = LinkedHashMap<String, JsonValue>()
        skipWhitespace()
        if (pos < text.length && text[pos] == '}') {
            pos++
            return JsonValue.Obj(entries)
        }
        while (true) {
            skipWhitespace()
            if (pos >= text.length || text[pos] != '"') fail("expected object key string")
            val key = readString()
            skipWhitespace()
            if (pos >= text.length || text[pos] != ':') fail("expected ':' after object key")
            pos++
            // Duplicate keys: last wins, matching common JSON readers;
            // grammars in the wild rely on it when overriding entries.
            entries[key] = readValue(depth + 1)
            skipWhitespace()
            if (pos >= text.length) fail("unterminated object")
            when (text[pos]) {
                ',' -> pos++
                '}' -> {
                    pos++
                    return JsonValue.Obj(entries)
                }
                else -> fail("expected ',' or '}' in object")
            }
        }
    }

    private fun readArray(depth: Int): JsonValue {
        pos++ // '['
        val items = ArrayList<JsonValue>()
        skipWhitespace()
        if (pos < text.length && text[pos] == ']') {
            pos++
            return JsonValue.Arr(items)
        }
        while (true) {
            items += readValue(depth + 1)
            skipWhitespace()
            if (pos >= text.length) fail("unterminated array")
            when (text[pos]) {
                ',' -> pos++
                ']' -> {
                    pos++
                    return JsonValue.Arr(items)
                }
                else -> fail("expected ',' or ']' in array")
            }
        }
    }

    private fun readString(): String {
        pos++ // opening quote
        val sb = StringBuilder()
        while (true) {
            if (pos >= text.length) fail("unterminated string")
            val c = text[pos++]
            when (c) {
                '"' -> return sb.toString()
                '\\' -> {
                    if (pos >= text.length) fail("unterminated escape in string")
                    when (val e = text[pos++]) {
                        '"' -> sb.append('"')
                        '\\' -> sb.append('\\')
                        '/' -> sb.append('/')
                        'b' -> sb.append('\b')
                        'f' -> sb.append('\u000C')
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'u' -> sb.append(readUnicodeEscape())
                        else -> fail("invalid string escape '\\$e'")
                    }
                }
                else -> {
                    if (c < ' ') fail("unescaped control character in string")
                    sb.append(c)
                }
            }
        }
    }

    private fun readUnicodeEscape(): Char {
        if (pos + 4 > text.length) fail("truncated \\u escape in string")
        var value = 0
        repeat(4) {
            val digit = text[pos++].digitToIntOrNull(16)
                ?: fail("invalid hex digit in \\u escape")
            value = value * 16 + digit
        }
        // Surrogate pairs arrive as two \u escapes and recombine in
        // the UTF-16 string on their own; lone surrogates pass
        // through, as in most JSON readers.
        return value.toChar()
    }

    private fun readLiteral(word: String, value: JsonValue): JsonValue {
        if (!text.startsWith(word, pos)) fail("invalid literal, expected '$word'")
        pos += word.length
        return value
    }

    private fun readNumber(): JsonValue {
        val start = pos
        if (text[pos] == '-') pos++
        if (pos >= text.length) fail("truncated number")
        if (text[pos] == '0') {
            pos++
        } else {
            if (text[pos] !in '1'..'9') fail("invalid number")
            while (pos < text.length && text[pos].isDigit()) pos++
        }
        if (pos < text.length && text[pos] == '.') {
            pos++
            if (pos >= text.length || !text[pos].isDigit()) fail("invalid number fraction")
            while (pos < text.length && text[pos].isDigit()) pos++
        }
        if (pos < text.length && (text[pos] == 'e' || text[pos] == 'E')) {
            pos++
            if (pos < text.length && (text[pos] == '+' || text[pos] == '-')) pos++
            if (pos >= text.length || !text[pos].isDigit()) fail("invalid number exponent")
            while (pos < text.length && text[pos].isDigit()) pos++
        }
        return JsonValue.Num(text.substring(start, pos))
    }

    private companion object {
        const val MAX_DEPTH: Int = 512
    }
}

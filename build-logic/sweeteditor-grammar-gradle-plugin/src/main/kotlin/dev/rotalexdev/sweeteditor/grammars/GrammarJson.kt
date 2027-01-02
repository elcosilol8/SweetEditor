package dev.rotalexdev.sweeteditor.grammars

/**
 * Minimal JSON reader for build-time grammar validation. The plugin
 * carries no JSON dependency: grammar files are host input, and a
 * parse failure must name the file and offset, never a stack trace
 * from a library the host did not choose.
 */
internal sealed interface JsonValue {
    data class Obj(val entries: Map<String, JsonValue>) : JsonValue
    data class Arr(val items: List<JsonValue>) : JsonValue
    data class Str(val value: String) : JsonValue
    data class Num(val raw: String) : JsonValue
    data class Bool(val value: Boolean) : JsonValue
    data object Null : JsonValue
}

internal class GrammarJsonException(message: String) : Exception(message)

internal object GrammarJson {
    fun parse(text: String, source: String): JsonValue {
        val parser = Parser(text, source)
        val value = parser.value()
        parser.skipWhitespace()
        if (!parser.atEnd()) parser.fail("trailing content after JSON value")
        return value
    }

    private class Parser(
        private val text: String,
        private val source: String,
    ) {
        private var pos = 0

        fun atEnd(): Boolean = pos >= text.length

        fun fail(reason: String): Nothing =
            throw GrammarJsonException("$source: $reason at offset $pos")

        fun skipWhitespace() {
            while (pos < text.length && text[pos].isWhitespace()) pos++
        }

        fun value(): JsonValue {
            skipWhitespace()
            if (atEnd()) fail("unexpected end of input")
            return when (text[pos]) {
                '{' -> obj()
                '[' -> arr()
                '"' -> JsonValue.Str(string())
                't' -> literal("true", JsonValue.Bool(true))
                'f' -> literal("false", JsonValue.Bool(false))
                'n' -> literal("null", JsonValue.Null)
                else -> number()
            }
        }

        private fun literal(word: String, value: JsonValue): JsonValue {
            if (!text.startsWith(word, pos)) fail("invalid literal")
            pos += word.length
            return value
        }

        private fun obj(): JsonValue.Obj {
            pos++ // {
            val entries = LinkedHashMap<String, JsonValue>()
            skipWhitespace()
            if (!atEnd() && text[pos] == '}') {
                pos++
                return JsonValue.Obj(entries)
            }
            while (true) {
                skipWhitespace()
                if (atEnd() || text[pos] != '"') fail("expected object key")
                val key = string()
                skipWhitespace()
                if (atEnd() || text[pos] != ':') fail("expected ':' after key '$key'")
                pos++
                val value = value()
                if (entries.put(key, value) != null) fail("duplicate key '$key'")
                skipWhitespace()
                if (atEnd()) fail("unterminated object")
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

        private fun arr(): JsonValue.Arr {
            pos++ // [
            val items = mutableListOf<JsonValue>()
            skipWhitespace()
            if (!atEnd() && text[pos] == ']') {
                pos++
                return JsonValue.Arr(items)
            }
            while (true) {
                items += value()
                skipWhitespace()
                if (atEnd()) fail("unterminated array")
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

        private fun string(): String {
            pos++ // opening quote
            val out = StringBuilder()
            while (true) {
                if (atEnd()) fail("unterminated string")
                val c = text[pos++]
                when (c) {
                    '"' -> return out.toString()
                    '\\' -> {
                        if (atEnd()) fail("unterminated escape")
                        when (val e = text[pos++]) {
                            '"', '\\', '/' -> out.append(e)
                            'b' -> out.append('\b')
                            'f' -> out.append('\u000C')
                            'n' -> out.append('\n')
                            'r' -> out.append('\r')
                            't' -> out.append('\t')
                            'u' -> {
                                if (pos + 4 > text.length) fail("truncated \\u escape")
                                val hex = text.substring(pos, pos + 4)
                                val code = hex.toIntOrNull(16)
                                    ?: fail("invalid \\u escape '$hex'")
                                out.append(code.toChar())
                                pos += 4
                            }
                            else -> fail("invalid escape '\\$e'")
                        }
                    }
                    else -> out.append(c)
                }
            }
        }

        private fun number(): JsonValue.Num {
            val start = pos
            if (!atEnd() && text[pos] == '-') pos++
            while (!atEnd() && text[pos].isDigit()) pos++
            if (!atEnd() && text[pos] == '.') {
                pos++
                while (!atEnd() && text[pos].isDigit()) pos++
            }
            if (!atEnd() && (text[pos] == 'e' || text[pos] == 'E')) {
                pos++
                if (!atEnd() && (text[pos] == '+' || text[pos] == '-')) pos++
                while (!atEnd() && text[pos].isDigit()) pos++
            }
            if (pos == start) fail("unexpected character '${text[pos]}'")
            return JsonValue.Num(text.substring(start, pos))
        }
    }
}

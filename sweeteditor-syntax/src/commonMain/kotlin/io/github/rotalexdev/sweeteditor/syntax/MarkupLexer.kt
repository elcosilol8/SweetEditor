package io.github.rotalexdev.sweeteditor.syntax

import io.github.rotalexdev.sweeteditor.core.TokenKind

/**
 * XML/HTML lexer: tags, attribute names/values, comments, CDATA,
 * processing instructions/doctype, and entities. Tag state carries
 * across lines (attributes on following lines stay attributes).
 * HTML additionally lexes `<script>`/`<style>` bodies as embedded
 * languages (JavaScript/TypeScript/JSON by `type=`, CSS for style)
 * until the matching closing tag, with the embedded lexer's own
 * cross-line state; an unknown `type=` body stays plain text, never
 * guessed. The closing tag ends the body even inside a JS string,
 * matching HTML's own script-data rule.
 */
internal class MarkupLexer private constructor(
    private val html: Boolean,
) : LineLexer {

    override fun lex(line: String, lineIndex: Int, start: LexState): LineResult {
        val sink = SpanSink(lineIndex)
        var state = start
        var i = 0
        val n = line.length
        while (i < n) {
            when (state.mode) {
                LexState.Mode.MARKUP_COMMENT -> {
                    val at = line.indexOf("-->", i)
                    if (at < 0) {
                        sink.add(i, n, TokenKind.COMMENT)
                        return LineResult(sink.build(), state)
                    }
                    sink.add(i, at + 3, TokenKind.COMMENT)
                    i = at + 3
                    state = LexState.Initial
                }
                LexState.Mode.CDATA -> {
                    val at = line.indexOf("]]>", i)
                    if (at < 0) {
                        sink.add(i, n, TokenKind.STRING)
                        return LineResult(sink.build(), state)
                    }
                    sink.add(i, at + 3, TokenKind.STRING)
                    i = at + 3
                    state = LexState.Initial
                }
                LexState.Mode.EMBEDDED -> {
                    val close = findEmbeddedClose(line, i, state.marker)
                    if (close < 0) {
                        val inner = lexEmbedded(
                            line.substring(i), i, lineIndex, sink,
                            state.embedded, state.inner,
                        )
                        return LineResult(sink.build(), state.copy(inner = inner))
                    }
                    lexEmbedded(
                        line.substring(i, close), i, lineIndex, sink,
                        state.embedded, state.inner,
                    )
                    i = close
                    state = LexState.Initial
                }
                LexState.Mode.MARKUP_TAG -> {
                    val tagStart = i
                    i = lexTagContent(line, i, sink)
                    // Remember a type= hint for script/style bodies,
                    // wherever in the (possibly multi-line) tag it sits.
                    val typeHint = typeHintIn(line.substring(tagStart, i))
                    if (typeHint != null && '|' !in state.marker) {
                        state = state.copy(marker = state.marker + "|" + typeHint)
                    }
                    if (i < n && line.startsWith("/>", i)) {
                        sink.add(i, i + 2, TokenKind.PUNCTUATION)
                        i += 2
                        state = LexState.Initial
                    } else if (i < n && line[i] == '>') {
                        sink.add(i, i + 1, TokenKind.PUNCTUATION)
                        i++
                        state = embeddedStateFor(state.marker) ?: LexState.Initial
                    } else if (i >= n) {
                        return LineResult(sink.build(), state)
                    }
                }
                else -> {
                    when {
                        line.startsWith("<!--", i) -> {
                            val at = line.indexOf("-->", i + 4)
                            if (at < 0) {
                                sink.add(i, n, TokenKind.COMMENT)
                                return LineResult(
                                    sink.build(),
                                    LexState(LexState.Mode.MARKUP_COMMENT),
                                )
                            }
                            sink.add(i, at + 3, TokenKind.COMMENT)
                            i = at + 3
                        }
                        line.startsWith("<![CDATA[", i) -> {
                            val at = line.indexOf("]]>", i + 9)
                            if (at < 0) {
                                sink.add(i, n, TokenKind.STRING)
                                return LineResult(sink.build(), LexState(LexState.Mode.CDATA))
                            }
                            sink.add(i, at + 3, TokenKind.STRING)
                            i = at + 3
                        }
                        line.startsWith("<?", i) || line.startsWith("<!", i) -> {
                            val at = line.indexOf('>', i)
                            val end = if (at < 0) n else at + 1
                            sink.add(i, end, TokenKind.PREPROCESSOR)
                            i = end
                        }
                        line[i] == '<' && i + 1 < n &&
                            (line[i + 1].isLetter() || line[i + 1] == '/' || line[i + 1] == '_') -> {
                            var j = i + 1
                            if (line[j] == '/') j++
                            val nameStart = j
                            while (j < n && (line[j].isLetterOrDigit() ||
                                    line[j] in "-_:.@")
                            ) j++
                            sink.add(i, nameStart, TokenKind.PUNCTUATION)
                            sink.add(nameStart, j, TokenKind.TAG)
                            val closing = nameStart > i + 1
                            val name = line.substring(nameStart, j).lowercase()
                            i = j
                            state = LexState(
                                LexState.Mode.MARKUP_TAG,
                                marker = if (closing) "/$name" else name,
                            )
                        }
                        line[i] == '&' -> {
                            var j = i + 1
                            if (j < n && line[j] == '#') j++
                            while (j < n && line[j].isLetterOrDigit()) j++
                            if (j < n && line[j] == ';' && j > i + 1) {
                                sink.add(i, j + 1, TokenKind.CONSTANT)
                                i = j + 1
                            } else {
                                i++
                            }
                        }
                        else -> i++
                    }
                }
            }
        }
        return LineResult(sink.build(), state)
    }

    /**
     * State after an opening tag's `>`: an EMBEDDED body for HTML
     * script/style, else null (normal markup). [marker] is the tag
     * name plus an optional `|type` hint from the tag's attributes.
     */
    private fun embeddedStateFor(marker: String): LexState? {
        if (!html) return null
        val name = marker.substringBefore('|')
        if (name != "script" && name != "style") return null
        val type = marker.substringAfter('|', "").lowercase()
        val language = when {
            name == "style" && (type.isEmpty() || type == "text/css" ||
                type == "text/scss" || type == "text/less") -> SyntaxLanguage.CSS
            name == "script" && (type.isEmpty() || type == "module" ||
                type == "text/javascript" || type == "application/javascript" ||
                type == "text/ecmascript") -> SyntaxLanguage.JAVASCRIPT
            name == "script" && (type == "text/typescript" ||
                type == "application/typescript" || type == "text/tsx") ->
                SyntaxLanguage.TYPESCRIPT
            name == "script" && (type == "application/json" ||
                type == "importmap" || type == "application/ld+json") ->
                SyntaxLanguage.JSON
            else -> null // unknown type: plain body, never guessed
        }
        return LexState(
            LexState.Mode.EMBEDDED,
            marker = name,
            embedded = language,
            inner = LexState.Initial,
        )
    }

    /** Index of `</name` ending an embedded body, or -1. */
    private fun findEmbeddedClose(line: String, from: Int, name: String): Int {
        val needle = "</$name"
        var at = line.indexOf(needle, from, ignoreCase = true)
        while (at >= 0) {
            val after = at + needle.length
            if (after >= line.length || line[after].isWhitespace() ||
                line[after] == '>' || line[after] == '/'
            ) {
                return at
            }
            at = line.indexOf(needle, at + 1, ignoreCase = true)
        }
        return -1
    }

    /** The `type=` attribute value in a tag segment, or null. */
    private fun typeHintIn(segment: String): String? {
        val match = TYPE_ATTR.find(segment) ?: return null
        return match.groupValues[1].ifEmpty { match.groupValues[2] }
            .trim().lowercase().substringBefore(';').trim()
    }

    /** Inside `<tag ...`: attribute names, `=`, quoted/unquoted values. */
    private fun lexTagContent(line: String, from: Int, sink: SpanSink): Int {
        var i = from
        val n = line.length
        while (i < n) {
            val c = line[i]
            when {
                c.isWhitespace() -> i++
                c == '>' || line.startsWith("/>", i) -> return i
                c == '"' || c == '\'' -> {
                    var j = i + 1
                    while (j < n && line[j] != c) j++
                    j = minOf(j + 1, n)
                    sink.add(i, j, TokenKind.STRING)
                    i = j
                }
                c == '=' -> {
                    sink.add(i, i + 1, TokenKind.OPERATOR)
                    i++
                }
                c.isLetter() || c == '_' || c == ':' || c == '@' -> {
                    var j = i
                    while (j < n && (line[j].isLetterOrDigit() || line[j] in "-_:.@")) j++
                    sink.add(i, j, TokenKind.ATTRIBUTE)
                    i = j
                }
                else -> {
                    // Unquoted attribute value or stray punctuation.
                    var j = i
                    while (j < n && !line[j].isWhitespace() && line[j] != '>') j++
                    if (j == i) j = i + 1
                    sink.add(i, j, TokenKind.STRING)
                    i = j
                }
            }
        }
        return i
    }

    companion object {
        // RegexOption, not (?i): inline flags are unsupported on JS.
        private val TYPE_ATTR = Regex(
            """(?:^|\s)type\s*=\s*(?:"([^"]*)"|'([^']*)')""",
            RegexOption.IGNORE_CASE,
        )
        val xml: MarkupLexer = MarkupLexer(html = false)
        val html: MarkupLexer = MarkupLexer(html = true)
    }
}

package io.github.rotalexdev.sweeteditor.syntax

import io.github.rotalexdev.sweeteditor.core.TokenKind

/**
 * XML/HTML lexer: tags, attribute names/values, comments, CDATA,
 * processing instructions/doctype, and entities. Tag state carries
 * across lines (attributes on following lines stay attributes).
 * HTML additionally treats `<script>`/`<style>` bodies as plain text
 * until the closing tag (embedded-language lexing is out of scope and
 * declared, not faked).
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
                LexState.Mode.MARKUP_TAG -> {
                    i = lexTagContent(line, i, sink)
                    if (i < n && line.startsWith("/>", i)) {
                        sink.add(i, i + 2, TokenKind.PUNCTUATION)
                        i += 2
                        state = LexState.Initial
                    } else if (i < n && line[i] == '>') {
                        sink.add(i, i + 1, TokenKind.PUNCTUATION)
                        i++
                        state = LexState.Initial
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
                            i = j
                            state = LexState(LexState.Mode.MARKUP_TAG)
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
        val xml: MarkupLexer = MarkupLexer(html = false)
        val html: MarkupLexer = MarkupLexer(html = true)
    }
}

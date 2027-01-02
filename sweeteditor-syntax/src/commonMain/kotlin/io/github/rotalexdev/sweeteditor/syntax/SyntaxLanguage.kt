package io.github.rotalexdev.sweeteditor.syntax

/**
 * Languages with a real lexer in this module. [id] is the
 * `EditorDocument.languageId` value hosts set; [extensions] drive
 * [detect] for hosts that only have a file name.
 */
public enum class SyntaxLanguage(
    /** Stable language id, e.g. `kotlin`. */
    public val id: String,
    /** File extensions (no dot, lowercase) that select this language. */
    public val extensions: Set<String>,
) {
    KOTLIN("kotlin", setOf("kt", "kts")),
    JAVA("java", setOf("java")),
    C("c", setOf("c", "h")),
    CPP("cpp", setOf("cpp", "cc", "cxx", "hpp", "hh", "hxx")),
    XML("xml", setOf("xml", "xsd", "svg", "plist")),
    HTML("html", setOf("html", "htm", "xhtml")),
    JSON("json", setOf("json", "jsonc")),
    CSS("css", setOf("css", "scss", "less")),
    MARKDOWN("markdown", setOf("md", "markdown")),
    ;

    public companion object {
        /** Language for an [EditorDocument.languageId]-style id or alias, or null. */
        public fun fromId(id: String?): SyntaxLanguage? = when (id?.lowercase()) {
            "kotlin", "kt", "kts" -> KOTLIN
            "java" -> JAVA
            "c" -> C
            "cpp", "c++", "cxx" -> CPP
            "xml" -> XML
            "html" -> HTML
            "json", "jsonc" -> JSON
            "css", "scss", "less" -> CSS
            "markdown", "md" -> MARKDOWN
            else -> null
        }

        /** Language for a file name/path by extension, or null when unknown. */
        public fun detect(fileName: String): SyntaxLanguage? {
            val ext = fileName.substringAfterLast('.', "").lowercase()
            if (ext.isEmpty()) return null
            return entries.firstOrNull { ext in it.extensions }
        }
    }
}

package io.github.rotalexdev.sweeteditor.syntax

/**
 * Languages with a real lexer in this module. [id] is the
 * `EditorDocument.languageId` value hosts set; [extensions] drive
 * [detect] for hosts that only have a file name. The same ids and
 * aliases resolve Markdown fence info strings and HTML
 * `<script type=...>` / `<style type=...>` embedded languages.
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
    JAVASCRIPT("javascript", setOf("js", "mjs", "cjs", "jsx")),
    TYPESCRIPT("typescript", setOf("ts", "tsx", "mts", "cts")),
    PYTHON("python", setOf("py", "pyi")),
    RUST("rust", setOf("rs")),
    GO("go", setOf("go")),
    SHELL("shell", setOf("sh", "bash", "zsh")),
    YAML("yaml", setOf("yaml", "yml")),
    SQL("sql", setOf("sql")),
    SWIFT("swift", setOf("swift")),
    DART("dart", setOf("dart")),
    PHP("php", setOf("php", "phtml")),
    RUBY("ruby", setOf("rb", "rake", "gemspec")),
    TOML("toml", setOf("toml")),
    LUA("lua", setOf("lua")),
    SCALA("scala", setOf("scala", "sc", "sbt")),
    GROOVY("groovy", setOf("groovy", "gradle", "gvy", "gy", "gsh")),
    HASKELL("haskell", setOf("hs", "lhs", "hsc")),
    ;

    public companion object {
        /** Language for an [EditorDocument.languageId]-style id or alias, or null. */
        public fun fromId(id: String?): SyntaxLanguage? = when (id?.trim()?.lowercase()) {
            "kotlin", "kt", "kts" -> KOTLIN
            "java" -> JAVA
            "c", "h" -> C
            "cpp", "c++", "cxx", "cc", "hpp", "hh", "hxx" -> CPP
            "xml", "xsd", "svg", "plist" -> XML
            "html", "htm", "xhtml" -> HTML
            "json", "jsonc" -> JSON
            "css", "scss", "less" -> CSS
            "markdown", "md" -> MARKDOWN
            "javascript", "js", "mjs", "cjs", "jsx", "node" -> JAVASCRIPT
            "typescript", "ts", "tsx", "mts", "cts" -> TYPESCRIPT
            "python", "py", "pyi" -> PYTHON
            "rust", "rs" -> RUST
            "go", "golang" -> GO
            "shell", "sh", "bash", "zsh" -> SHELL
            "yaml", "yml" -> YAML
            "sql" -> SQL
            "swift" -> SWIFT
            "dart" -> DART
            "php", "phtml" -> PHP
            "ruby", "rb", "rake", "gemspec" -> RUBY
            "toml" -> TOML
            "lua" -> LUA
            "scala", "sc", "sbt" -> SCALA
            "groovy", "gradle", "gvy", "gy", "gsh" -> GROOVY
            "haskell", "hs", "lhs", "hsc" -> HASKELL
            else -> null
        }

        /** Language for a file name/path by extension, or null when unknown. */
        public fun detect(fileName: String): SyntaxLanguage? {
            val base = fileName.substringAfterLast('/').substringAfterLast('\\')
            when (base) {
                "Gemfile", "Rakefile", "Podfile", "Brewfile" -> return RUBY
                "Cargo.toml", "pyproject.toml" -> return TOML
            }
            val ext = base.substringAfterLast('.', "").lowercase()
            if (ext.isEmpty() || ext == base.lowercase()) return null
            return entries.firstOrNull { ext in it.extensions }
        }
    }
}

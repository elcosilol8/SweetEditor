package dev.rotalexdev.sweeteditor.grammars

import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.provider.Property

/**
 * Host inputs for the grammar tasks. Nothing is bundled: the host
 * points at its own TextMate grammar JSON files and lexer manifest,
 * exactly like the runtime modules bundle no grammars.
 */
abstract class SweetEditorGrammarsExtension {
    /** TextMate grammar JSON files (`*.tmLanguage.json`) to validate and register. */
    abstract val textMateGrammars: ConfigurableFileCollection

    /** Lexer definition manifests (`lexers.json`) to validate and register. */
    abstract val lexerDefinitions: ConfigurableFileCollection

    /** Package of the generated `GeneratedGrammarRegistry` source. */
    abstract val registryPackage: Property<String>
}

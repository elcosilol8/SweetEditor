package dev.rotalexdev.sweeteditor.grammars

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import java.io.File

/**
 * Fails the build on the first invalid TextMate grammar, naming the
 * file and rule. Runs before compilation so a broken grammar never
 * reaches a device.
 */
@CacheableTask
abstract class ValidateTextMateGrammarsTask : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val grammars: ConfigurableFileCollection

    @get:OutputDirectory
    abstract val reportDirectory: DirectoryProperty

    @TaskAction
    fun validate() {
        val infos = grammars.files.sortedBy { it.name }.map { file ->
            try {
                GrammarValidation.validateTextMate(
                    file.readText(),
                    file.name,
                    resourceName = "grammars/${file.name}",
                )
            } catch (e: GrammarJsonException) {
                throw GradleException("Invalid TextMate grammar: ${e.message}", e)
            }
        }
        val duplicateScopes = infos.groupBy { it.scopeName }.filterValues { it.size > 1 }.keys
        if (duplicateScopes.isNotEmpty()) {
            throw GradleException("Duplicate TextMate scopeName(s): $duplicateScopes")
        }
        val report = reportDirectory.get().asFile
        report.mkdirs()
        File(report, "textmate-grammars.txt").writeText(
            infos.joinToString("\n") { "${it.scopeName} ${it.resourceName} ${it.fileTypes}" } + "\n",
        )
        logger.lifecycle("Validated ${infos.size} TextMate grammar(s)")
    }
}

/** Fails the build on an invalid lexer definition manifest. */
@CacheableTask
abstract class ValidateLexerDefinitionsTask : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val definitions: ConfigurableFileCollection

    @get:OutputDirectory
    abstract val reportDirectory: DirectoryProperty

    @TaskAction
    fun validate() {
        val infos = definitions.files.sortedBy { it.name }.flatMap { file ->
            try {
                GrammarValidation.validateLexerManifest(file.readText(), file.name)
            } catch (e: GrammarJsonException) {
                throw GradleException("Invalid lexer definitions: ${e.message}", e)
            }
        }
        val duplicateIds = infos.groupBy { it.id }.filterValues { it.size > 1 }.keys
        if (duplicateIds.isNotEmpty()) {
            throw GradleException("Duplicate lexer id(s) across manifests: $duplicateIds")
        }
        val report = reportDirectory.get().asFile
        report.mkdirs()
        File(report, "lexer-definitions.txt").writeText(
            infos.joinToString("\n") { "${it.id} ${it.extensions} keywords=${it.keywords.size}" } + "\n",
        )
        logger.lifecycle("Validated ${infos.size} lexer definition(s)")
    }
}

/**
 * Generates `GeneratedGrammarRegistry.kt` (typed entries for every
 * validated grammar and lexer) and copies the grammar JSON files
 * into generated resources under `grammars/`, so the host loads them
 * by the registered resource name instead of a hand-kept list.
 */
@CacheableTask
abstract class GenerateGrammarRegistryTask : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val grammars: ConfigurableFileCollection

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val definitions: ConfigurableFileCollection

    @get:Input
    abstract val registryPackage: Property<String>

    @get:OutputDirectory
    abstract val sourceDirectory: DirectoryProperty

    @get:OutputDirectory
    abstract val resourceDirectory: DirectoryProperty

    @TaskAction
    fun generate() {
        val grammarInfos = grammars.files.sortedBy { it.name }.map { file ->
            try {
                GrammarValidation.validateTextMate(
                    file.readText(),
                    file.name,
                    resourceName = "grammars/${file.name}",
                )
            } catch (e: GrammarJsonException) {
                throw GradleException("Invalid TextMate grammar: ${e.message}", e)
            }
        }
        val lexerInfos = definitions.files.sortedBy { it.name }.flatMap { file ->
            try {
                GrammarValidation.validateLexerManifest(file.readText(), file.name)
            } catch (e: GrammarJsonException) {
                throw GradleException("Invalid lexer definitions: ${e.message}", e)
            }
        }

        val resources = resourceDirectory.get().asFile
        val grammarResources = File(resources, "grammars")
        grammarResources.mkdirs()
        grammars.files.forEach { file ->
            file.copyTo(File(grammarResources, file.name), overwrite = true)
        }

        val packageName = registryPackage.get()
        val sourceRoot = sourceDirectory.get().asFile
        val packageDir = File(sourceRoot, packageName.replace('.', '/'))
        packageDir.mkdirs()
        File(packageDir, "GeneratedGrammarRegistry.kt").writeText(
            renderRegistry(packageName, grammarInfos, lexerInfos),
        )
        logger.lifecycle(
            "Generated grammar registry: ${grammarInfos.size} TextMate, ${lexerInfos.size} lexer(s)",
        )
    }

    private fun renderRegistry(
        packageName: String,
        grammars: List<GrammarInfo>,
        lexers: List<LexerInfo>,
    ): String = buildString {
        appendLine("// Generated by dev.rotalexdev.sweeteditor.grammars. Do not edit.")
        appendLine("package $packageName")
        appendLine()
        appendLine("/** One validated TextMate grammar and where its JSON lives. */")
        appendLine("public data class GrammarEntry(")
        appendLine("    public val scopeName: String,")
        appendLine("    public val name: String?,")
        appendLine("    public val resourceName: String,")
        appendLine("    public val fileTypes: List<String>,")
        appendLine("    public val firstLineMatch: String?,")
        appendLine(")")
        appendLine()
        appendLine("/** One validated lexer definition from the host manifest. */")
        appendLine("public data class LexerEntry(")
        appendLine("    public val id: String,")
        appendLine("    public val extensions: List<String>,")
        appendLine("    public val keywords: List<String>,")
        appendLine(")")
        appendLine()
        appendLine("/** Build-validated grammar and lexer registry. */")
        appendLine("public object GeneratedGrammarRegistry {")
        appendLine("    public val textMate: List<GrammarEntry> = listOf(")
        grammars.forEach { grammar ->
            appendLine("        GrammarEntry(")
            appendLine("            scopeName = ${grammar.scopeName.quoted()},")
            appendLine("            name = ${grammar.name?.quoted() ?: "null"},")
            appendLine("            resourceName = ${grammar.resourceName.quoted()},")
            appendLine("            fileTypes = ${grammar.fileTypes.quotedList()},")
            appendLine("            firstLineMatch = ${grammar.firstLineMatch?.quoted() ?: "null"},")
            appendLine("        ),")
        }
        appendLine("    )")
        appendLine()
        appendLine("    public val lexers: List<LexerEntry> = listOf(")
        lexers.forEach { lexer ->
            appendLine("        LexerEntry(")
            appendLine("            id = ${lexer.id.quoted()},")
            appendLine("            extensions = ${lexer.extensions.quotedList()},")
            appendLine("            keywords = ${lexer.keywords.quotedList()},")
            appendLine("        ),")
        }
        appendLine("    )")
        appendLine("}")
    }

    private fun String.quoted(): String =
        "\"" + replace("\\", "\\\\").replace("\"", "\\\"").replace("$", "\\$") + "\""

    private fun List<String>.quotedList(): String =
        joinToString(prefix = "listOf(", postfix = ")") { it.quoted() }
}

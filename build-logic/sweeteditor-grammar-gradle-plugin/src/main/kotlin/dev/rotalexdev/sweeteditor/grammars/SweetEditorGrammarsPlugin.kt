package dev.rotalexdev.sweeteditor.grammars

import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.tasks.TaskProvider
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

/**
 * Concrete task plugin for grammar automation — not a convention
 * plugin: it sets no versions, targets or dependencies. It only
 * registers three tasks over host-provided files:
 *
 * - `validateTextMateGrammars` — structural + regex validation of
 *   TextMate grammar JSON, failing the build early.
 * - `validateLexerDefinitions` — lexer manifest validation
 *   (unique ids/extensions, keyword sanity).
 * - `generateGrammarRegistry` — typed Kotlin registry source plus
 *   grammar JSON copied to generated resources.
 *
 * Validation is wired into `check`; generation is wired into the
 * Kotlin JVM compilation when the multiplatform plugin is present,
 * so the generated registry compiles with the host code.
 */
class SweetEditorGrammarsPlugin : Plugin<Project> {
    override fun apply(project: Project) {
        val extension = project.extensions.create(
            "sweetEditorGrammars",
            SweetEditorGrammarsExtension::class.java,
        )
        extension.registryPackage.convention(
            project.provider { "${project.group}.generated" },
        )

        val validateTextMate = project.tasks.register(
            "validateTextMateGrammars",
            ValidateTextMateGrammarsTask::class.java,
        ) {
            group = "verification"
            description = "Validates TextMate grammar JSON files."
            grammars.from(extension.textMateGrammars)
            reportDirectory.set(
                project.layout.buildDirectory.dir("reports/sweeteditor-grammars/textmate"),
            )
        }
        val validateLexers = project.tasks.register(
            "validateLexerDefinitions",
            ValidateLexerDefinitionsTask::class.java,
        ) {
            group = "verification"
            description = "Validates lexer definition manifests."
            definitions.from(extension.lexerDefinitions)
            reportDirectory.set(
                project.layout.buildDirectory.dir("reports/sweeteditor-grammars/lexers"),
            )
        }
        val generateRegistry = project.tasks.register(
            "generateGrammarRegistry",
            GenerateGrammarRegistryTask::class.java,
        ) {
            group = "build"
            description = "Generates the grammar registry source and resources."
            grammars.from(extension.textMateGrammars)
            definitions.from(extension.lexerDefinitions)
            registryPackage.set(extension.registryPackage)
            sourceDirectory.set(
                project.layout.buildDirectory.dir("generated/sweeteditor-grammars/kotlin"),
            )
            resourceDirectory.set(
                project.layout.buildDirectory.dir("generated/sweeteditor-grammars/resources"),
            )
            dependsOn(validateTextMate, validateLexers)
        }

        project.tasks.matching { it.name == "check" }.configureEach { check ->
            check.dependsOn(validateTextMate, validateLexers)
        }
        wireGeneratedSources(project, generateRegistry)
    }

    /**
     * Adds the generated registry to the JVM source set and the
     * grammar resources to JVM resources, only when the Kotlin
     * multiplatform plugin is applied. Other targets keep using the
     * runtime registry; the generated source is plain Kotlin and can
     * be pointed at commonMain by the host if wanted.
     */
    private fun wireGeneratedSources(
        project: Project,
        generateRegistry: TaskProvider<GenerateGrammarRegistryTask>,
    ) {
        project.pluginManager.withPlugin("org.jetbrains.kotlin.multiplatform") {
            val kotlin = project.extensions.getByType(KotlinMultiplatformExtension::class.java)
            val jvmMain = kotlin.sourceSets.findByName("jvmMain") ?: return@withPlugin
            jvmMain.kotlin.srcDir(generateRegistry.flatMap { it.sourceDirectory })
            jvmMain.resources.srcDir(generateRegistry.flatMap { it.resourceDirectory })
        }
    }
}

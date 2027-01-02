package dev.rotalexdev.sweeteditor.grammars

import org.gradle.testfixtures.ProjectBuilder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class GrammarValidationTest {

    private val validGrammar = """
        {
          "name": "SweetScript",
          "scopeName": "source.sweetscript",
          "fileTypes": ["sweet"],
          "firstLineMatch": "^#!.*sweet",
          "patterns": [
            { "match": "//.*${'$'}", "name": "comment.line" },
            {
              "name": "string.quoted.double",
              "begin": "\"",
              "end": "\"",
              "patterns": [
                { "match": "\\\\.", "name": "constant.character.escape" }
              ]
            },
            { "include": "#keywords" }
          ],
          "repository": {
            "keywords": {
              "patterns": [
                { "match": "\\b(fun|val)\\b", "name": "keyword.control" }
              ]
            }
          }
        }
    """.trimIndent()

    @Test
    fun validGrammarPassesWithMetadata() {
        val info = GrammarValidation.validateTextMate(
            validGrammar,
            "sweetscript.tmLanguage.json",
            resourceName = "grammars/sweetscript.tmLanguage.json",
        )
        assertEquals("source.sweetscript", info.scopeName)
        assertEquals(listOf("sweet"), info.fileTypes)
        assertEquals("SweetScript", info.name)
    }

    @Test
    fun missingScopeNameFailsEarly() {
        val error = assertFailsWith<GrammarJsonException> {
            GrammarValidation.validateTextMate(
                """{ "patterns": [] }""",
                "bad.json",
                resourceName = "grammars/bad.json",
            )
        }
        assertTrue(error.message!!.contains("scopeName"), error.message)
    }

    @Test
    fun unsupportedOnigurumaFailsWithRulePath() {
        val error = assertFailsWith<GrammarJsonException> {
            GrammarValidation.validateTextMate(
                """
                {
                  "scopeName": "source.bad",
                  "patterns": [
                    { "match": "(?>atomic)", "name": "keyword" }
                  ]
                }
                """.trimIndent(),
                "bad.json",
                resourceName = "grammars/bad.json",
            )
        }
        assertTrue(error.message!!.contains("patterns[0].match"), error.message)
        assertTrue(error.message!!.contains("atomic"), error.message)
    }

    @Test
    fun beginWithoutEndFails() {
        assertFailsWith<GrammarJsonException> {
            GrammarValidation.validateTextMate(
                """
                {
                  "scopeName": "source.bad",
                  "patterns": [ { "begin": "\"", "name": "string" } ]
                }
                """.trimIndent(),
                "bad.json",
                resourceName = "grammars/bad.json",
            )
        }
    }

    @Test
    fun lexerManifestValidatesAndRejectsDuplicates() {
        val infos = GrammarValidation.validateLexerManifest(
            """
            {
              "lexers": [
                { "id": "kotlin", "extensions": ["kt", "kts"], "keywords": ["fun", "val"] },
                { "id": "python", "extensions": ["py"], "keywords": ["def"] }
              ]
            }
            """.trimIndent(),
            "lexers.json",
        )
        assertEquals(listOf("kotlin", "python"), infos.map { it.id })

        val duplicateExtension = assertFailsWith<GrammarJsonException> {
            GrammarValidation.validateLexerManifest(
                """
                {
                  "lexers": [
                    { "id": "a", "extensions": ["kt"], "keywords": [] },
                    { "id": "b", "extensions": ["kt"], "keywords": [] }
                  ]
                }
                """.trimIndent(),
                "lexers.json",
            )
        }
        assertTrue(duplicateExtension.message!!.contains("kt"), duplicateExtension.message)
    }

    @Test
    fun pluginRegistersConcreteTasks() {
        val project = ProjectBuilder.builder().build()
        project.pluginManager.apply(SweetEditorGrammarsPlugin::class.java)
        assertNotNull(project.tasks.findByName("validateTextMateGrammars"))
        assertNotNull(project.tasks.findByName("validateLexerDefinitions"))
        assertNotNull(project.tasks.findByName("generateGrammarRegistry"))
        assertNotNull(project.extensions.findByName("sweetEditorGrammars"))
    }
}

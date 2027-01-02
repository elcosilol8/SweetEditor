# SweetEditor Grammars Gradle plugin

Concrete task plugin (`dev.rotalexdev.sweeteditor.grammars`) for
grammar automation. Not a convention plugin: it sets no versions,
targets or dependencies.

## Tasks

- `validateTextMateGrammars` — structural and regex validation of
  host TextMate grammar JSON, mirroring the runtime contract of
  `:sweeteditor-textmate` (same rejected Oniguruma constructs:
  atomic groups, possessive quantifiers, conditionals, subroutines,
  `\K`/`\X`/`\R`, Unicode properties). Fails the build naming the
  file and rule path. Wired into `check`.
- `validateLexerDefinitions` — lexer manifest validation: unique
  ids, unique extensions across lexers, keyword sanity. Wired into
  `check`.
- `generateGrammarRegistry` — generates `GeneratedGrammarRegistry.kt`
  (typed `GrammarEntry`/`LexerEntry` lists) and copies grammar JSON
  into generated resources under `grammars/`. When the Kotlin
  multiplatform plugin is applied, the generated source and
  resources join `jvmMain`, so the registry compiles with host code
  and grammars load by their registered resource name.

## Usage

```kotlin
plugins {
    id("dev.rotalexdev.sweeteditor.grammars")
}

sweetEditorGrammars {
    textMateGrammars.from(fileTree("grammars") { include("**/*.json") })
    lexerDefinitions.from(files("lexers.json"))
    registryPackage.set("com.example.generated")
}
```

Lexer manifest shape:

```json
{
  "lexers": [
    { "id": "kotlin", "extensions": ["kt", "kts"], "keywords": ["fun", "val"] }
  ]
}
```

No grammars are bundled; the host supplies its own files and their
licenses stay the host's, same as the runtime modules.

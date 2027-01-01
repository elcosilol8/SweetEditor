# SweetEditor (Compose)

Own Apache-2.0 Compose Multiplatform wrapper over the MIT
[FinalScave/SweetEditor](https://github.com/FinalScave/SweetEditor) C++ core
(git submodule: `external/SweetEditor`).

Status: v1 in development in `elcosilol8/SweetEditor` (CI account).
Transfer to `rotalexdev` and Maven publication happen only when the owner decides.

## Scope v1
Read-only code surface for Android + desktop JVM: syntax highlighting,
folding, selection, copy, tabs-per-file state, autocomplete provider
architecture (off). Pure-Kotlin engine fallback; native JNI engine behind
the same `EditorEngine` interface.

## License
Wrapper code: Apache-2.0 (see LICENSE). Native core: MIT, attribution in NOTICE.
No code from any other Compose wrapper is used; behavior is implemented from
the MIT core's public C API headers/docs only.

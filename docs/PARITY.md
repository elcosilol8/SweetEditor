# Parity audit vs lumkit SweetEditorCompose

Surface comparison only: feature names from the public klibs.io
listing of `lumkit/SweetEditorCompose` (read 2027-01-02), checked
against this repo's code. No lumkit code was copied or consulted
beyond that public feature list; their wrapper is AGPL-3.0 and
unusable here, which is why this wrapper exists. The native core
both wrap is FinalScave/SweetEditor (MIT).

Denominator: the 14 public feature bullets. Status is ours.

| # | Their surface | Ours | Evidence / gap |
|---|---|---|---|
| 1 | Syntax highlighting via optional module or own StyleSpans | Yes, more | `:sweeteditor-syntax` 26 languages own lexers + `:sweeteditor-textmate` host grammars + registry; theirs is SweetLine (112 JSON syntaxes, MIT core, not used by decision) |
| 2 | Search & replace | Yes | `SearchSession`, M3 search bar, Ctrl/Cmd+F |
| 3 | Diff rendering | Yes | diff model + forwarding all targets |
| 4 | Fold regions | Yes | syntax folding, TextMate markers, gutter chevron hover/caret emphasis, click + Ctrl/Cmd+Shift+-/+ |
| 5 | IME composition (Android/iOS/Desktop/Web) | Yes | IME session sole-entry, native test exactly-once; device verification pending |
| 6 | Snippet insertion, linked editing | Yes | linked editing/snippet dispatch all targets |
| 7 | Completion popup, textEdit/insertText/snippet semantics | Yes | popup + insertText + snippets + LSP `textEdit` range replacement, `additionalTextEdits` in the same undo step, `filterText` matching |
| 8 | Copilot-style inline suggestions | Yes | ghost text decorations, Tab accepts at caret, Escape dismisses |
| 9 | Mobile selection menu | Yes | M3 selection toolbar copy/cut/paste/select-all |
| 10 | Desktop context menu | Yes | right-click M3 menu Cut/Copy/Paste/Select all greyed by state + host items slot; caret moves only when clicking outside the selection |
| 11 | Custom decorations, inlay hints, CodeLens, gutter click | Yes | all four, hover diagnostics, gutter glyph mapping |
| 12 | Theme, settings, key map as composable inputs | Yes | theme + EditorOptions + `keymap` (`editorKeymap {}` DSL over the core keymap, two-chord sequences, host command ids reported back) as inputs |
| 13 | Targets Android/iOS/JVM/JS/Wasm | Yes | all, CI-verified incl. web served in Chrome |
| 14 | Docs site | Yes, different | Dokka from KDoc in CI + docs/ guides; theirs is manual VitePress |

Score: 12 yes, 1 more-than, 1 partial (docs form) — of 14 public bullets.
That denominator is their marketing surface, not their full API:
function-level parity against the C core is tracked separately
(153/156 C functions linked; see PERFORMANCE.md and the fidelity
audit). Do not read 14/14 as "100% done": bullets hide depth
(IME on a real device, touch targets, semantic accuracy).

## Prioritized gaps

1. Device verification (Jessica's phone) for IME, folding chevron
   touch target, selection toolbar placement, context menu.
2. Semantic accuracy beyond lexical classification (outline,
   completion is host-provided by design). Scope-aware document
   highlights, parameter/variable/invalid token kinds and precise
   TextMate scope mapping landed; type resolution remains out of
   scope without a compiler/LSP.

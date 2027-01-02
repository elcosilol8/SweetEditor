# Documentation rules

- Dokka generates the API reference from KDoc; CI builds it on every
  push, verifies each module's HTML exists and uploads it as the
  `sweeteditor-dokka-html` artifact. Modules set name, source links
  and report-undocumented in their build files.
- KDoc is English only.
- Every public declaration documents **what** it is and **why** it exists
  (the design reason a reader cannot infer from the signature).
- No filler comments: comments that restate the code are deleted in review.
  Comments explain constraints, invariants, or non-obvious trade-offs only.

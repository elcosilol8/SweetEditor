# Documentation rules

- Dokka generates the API reference from KDoc; CI builds it on every push.
- KDoc is English only.
- Every public declaration documents **what** it is and **why** it exists
  (the design reason a reader cannot infer from the signature).
- No filler comments: comments that restate the code are deleted in review.
  Comments explain constraints, invariants, or non-obvious trade-offs only.

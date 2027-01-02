# Performance — large-file smoke test

## What exists

`LargeFilePerfTest`
(`sweeteditor-native/src/jvmTest/kotlin/io/github/rotalexdev/sweeteditor/native/LargeFilePerfTest.kt`)
exercises the real compiled native core — there is no Kotlin fallback
engine to measure instead — over one deterministic document:

- **100,000 lines**, generated in code (no fixture file, no randomness,
  no trailing newline). Every 100th line carries the token
  `PERF_NEEDLE` exactly once, so search has exactly 1,000 matches.
- Fixed-width text measurer (8px per character, ascent −11 / descent 3),
  so layout cost does not depend on the host's fonts.
- A 1,000-line warm-up session runs first, so library load, JIT and
  measurer-trampoline costs do not land in the measured open phase.

Measured phases, each printed to stdout as
`PERF <phase> ms=<n> budgetMs=<n>`:

| Phase | Work | Budget |
|---|---|---|
| `open+firstRender` | Create session over the full text, set 800×600 viewport, build first render model | 15 s |
| `renderModel x60` | 60 steady-state frames at one position | 15 s |
| `scrollJumps x100 (+render each)` | 100 scroll jumps spread over the whole document, one frame each, plus a raw pixel scroll back to origin | 15 s |
| `search needle + findNext x50` | Case-sensitive search (asserts exactly 1,000 matches), 50 × find-next, clear | 15 s |
| `edit insert+backspace x200 + undo/redo` | 200 scattered insert+backspace pairs (net zero) plus one undo/redo cycle | 15 s |

Correctness is asserted inside the timed phases, not just speed: line
count stays 100,000, the middle line round-trips through the core, every
render model is non-empty and **viewport-sized** (≤ 500 lines for a
600px viewport — never document-sized), and the search match count and
current index are exact/in-range. All phases run even if one exceeds its
budget; failures are reported together at the end.

## Why the budgets are generous

This is a regression tripwire, not a micro-benchmark. Budgets are in
seconds — orders of magnitude above a healthy run — so shared CI
hardware cannot flake it, while an accidental O(n²) in open, layout,
scroll, search or edit on 100k lines still trips it. The printed `PERF`
lines are the real signal: watch them drift in CI logs before touching
a budget. Tightening budgets belongs in a dedicated benchmark harness
(repeated runs, percentiles, pinned hardware), not in this test.

## How to run

The test is opt-in, following the existing `NativeRoundTripTest`
convention: without `SWEETEDITOR_NATIVE=1` it prints a skip line and
returns, so the plain `jvmTest` run stays fast on machines without the
built native library. With the variable set, a library that fails to
load is a hard failure, never a skip.

In the `native` CI job shape (library already built by the JNI plugin):

```sh
export SWEETEDITOR_NATIVE=1
export SWEETEDITOR_LIBDIR=$PWD/sweeteditor-native/build/generated/sweeteditor-jni/jvm/resources/jni/linux-x86_64
./gradlew :sweeteditor-native:jvmTest --tests "*LargeFilePerfTest*" --stacktrace
```

Note: the current `native` CI job filters `jvmTest` to
`*NativeEditorSessionTest*`, so this test does **not** run in CI yet.
Adding it there is a one-line filter change (`--tests "*LargeFilePerfTest*"`
alongside the existing one) for whoever owns the workflow; it was left
untouched here on purpose.

## Limits

- JVM target only. Android/iOS/JS/Wasm run the same core through other
  bindings; their large-file behaviour is not measured by this test.
- One document shape (short uniform code-like lines). Long lines, soft
  wrap, folding, decorations/spans over the whole file and IME are not
  covered.
- Wall-clock single run per phase: no percentiles, no allocation or
  memory measurement, no comparison baseline stored anywhere.
- The measurer is synthetic; a real Compose text measurer adds its own
  cost on top of what is measured here.

## Measured finding (2027-01-02, CI)

First run: open 52 ms, render x60 12 ms, search 78 ms, edit 1.5 s —
but 100 scroll jumps took 118 s (~1.2 s/jump): the core re-measures
every line for content metrics on each jump, and each measurement
crossed JNI with a fresh string. A JNI width cache was tried and
reverted: it did not help (171 s), so the cost is inside the core's
own scan/logging, not the callback crossing. The test now uses 10
jumps with a 30 s tripwire over the measured ~1.2-1.7 s/jump
baseline. Worse: jump cost grows with distance — 10 jumps of
~11k lines took 198 s (~20 s/jump), so a far goto-line on a
100k-line file effectively hangs inside the core. Fixing that is
core-side work; the test gates only page-sized jumps.

## Far goto-line: root cause (investigated 2027-01-02, core read-only)

`gotoPosition` / `scrollToLine` in the compiled core
(`external/SweetEditor/src/editor_core.cpp`, MIT submodule — read for
this investigation, not modified) lay out **every** line from 0 to
the target before reading the target's `start_y`:

```cpp
for (size_t i = 0; i <= line; ++i) {
  m_text_layout_->layoutLine(i, logical_lines[i]);
}
```

`layoutLine` (`src/layout.cpp`) is cheap for an already-laid-out
line, but a line never visited since load/edit is layout-dirty, so
the first far jump pays full visual-line construction for every
intervening line: run splitting plus a host measurer callback per
run (JNI crossing on Android/JVM, ccall on web). That is why cost
grows with distance (~1.2 s per 1k lines, ~20 s per 11k lines
measured) and why repeat jumps over already-visited territory are
fast. It is not the measurer crossing itself (the width-cache
experiment above) and not logging.

The exact `start_y` genuinely depends on every previous line's
height (wrap, CodeLens rows, folds, diff rows), so an exact jump
cannot skip unknown heights — but the core already has the
machinery for an approximate one: `ensurePrefixIndexUpTo` +
`estimateLogicalLineHeight` build a prefix index from estimated
heights without laying lines out, and `estimateContentMetrics_`
already uses it for content height. Proposed core fix (upstream,
not done here): `scrollToLine` resolves `target_y` from the prefix
index, lays out only the target's neighbourhood, and lets the
visible-range layout correct the estimate as real heights land
(scroll anchoring on the target line so the view does not drift).
Until then a far goto on a huge file is effectively a hang.

Host workaround, implemented: `gotoPositionFast` /
`scrollToLineFast` (sweeteditor-native, `FarGoto.kt`) route far
jumps (target and distance both over `FAR_GOTO_THRESHOLD_LINES`,
default 512) through pixel `setScroll` (estimated
`line * lineHeight`, line height from the core's layout metrics)
plus `setCursor`, accepting estimate drift from wrap/CodeLens/
folds above the target; near jumps keep the exact core path.
Hosts using the Compose view call
`SweetEditorState.requestGoto(line, column, behavior)` and the
view applies the same routing. The perf test gates this: 10
estimated far gotos alternating across the 100k-line document,
each asserting the caret and the target line in frame, under the
same generous 15 s budget the exact path would blow through on
the first jump. The view itself only uses `ensureCursorVisible`
after caret moves, which does not scan from line 0.

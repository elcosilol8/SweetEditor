# Lane C — Local Kotlin/Compose tooling in this VM (prototype check)

Checked 2026-12-31 (America/Argentina/Buenos_Aires) by direct execution, not
from memory. Nothing was published. Probes ran in `/tmp/lane-c-probe/`.

## Conclusion first

Offline proof that **is** feasible here, in descending strength:

1. **Pure-Kotlin (common/JVM) logic: full type-check + real test run** with
   `kotlinc 2.1.0` + JRE 21 + JUnit 5.11.3 jars already on disk. Verified with
   a probe in this check (compile rc=0, JUnit console: 1 test successful).
   This is the proven pattern of `lutter-300k` (6,136 tests) and
   `anything-preview-decisions/lane6-editor` (`verify.sh`).
2. **Compose UI: visual proof only, no type-check.** Fast Compose 0.3.0
   interprets `@Preview` composables and renders real Compose Desktop pixels,
   but it does not type-check. Compiling Compose code with local
   `kotlinc 2.1.0` against the Compose 1.12.2 jars bundled with Fast Compose
   **fails** (probe in this check: `unresolved reference 'runtime'` — the
   jars' Kotlin metadata is newer than 2.1.0 can read). So `@Composable`
   code staged here is render-checked at best; its compile proof is CI.
3. **Gradle/KMP/Android: not feasible offline.** Gradle 9.9.4 binary exists,
   but there is no usable dependency cache (see below), no Android SDK, and
   the target Kotlin is 2.5.0 while local kotlinc is 2.1.0. A KMP
   `androidTarget() + jvm("desktop")` library therefore cannot be
   Gradle-built, AAR-packaged, or Android-compiled in this VM. Gradle proof
   = CI on the exact SHA (the standing convention in both stagings).

Design consequence for a SweetEditor-Compose wrapper staging: keep everything
that must be *proven* here in pure Kotlin behind an interface (document
model, selection/undo, decoration shifting, adapter mapping/converters,
fake), keep the actual `@Composable` + native-binding surface thin and
declared as CI-verified, and render its previews with Fast Compose.

## Exact tooling on disk

Nothing Kotlin/Java is on `PATH` (`java`, `kotlinc`, `gradle`: command not
found). Everything is invoked by absolute path with `JAVA_HOME` exported.

| Tool | Exact version (executed) | Path |
|---|---|---|
| JRE (runtime only, no `javac`) | Temurin `21.0.13.1+2-LTS` | `~/workspace/tools/jre-21/current` → `jdk-21.0.13.1+2-jre/` |
| JDK (full, `javac 21.0.13.1`) | Temurin `21.0.13.1+2-LTS` | `~/workspace/preview-apis-tools/jdk` |
| kotlinc | `kotlinc-jvm 2.1.0 (JRE 21.0.13.1+2-LTS)` | `~/workspace/tools/kotlin/kotlinc/bin/kotlinc` (zip: `kc.zip`) |
| Gradle | `9.9.4` (Kotlin 2.4.21 embedded, Groovy 4.0.33) | `~/workspace/preview-apis-tools/gradle-9.9.4/bin/gradle` |
| Fast Compose CLI | `0.3.0` (Jetpack Compose `1.12.2`) | `~/workspace/tools/fast-compose/fast-compose-0.3.0-linux-x64/bin/fast-compose` |
| JUnit | Jupiter/Platform `5.11.3` / `1.11.3`, opentest4j `1.3.0`, apiguardian `1.1.2` | `~/workspace/video-studio-300k/tools/*.jar` |
| kotlin-test | from kotlinc 2.1.0 (`kotlin-test.jar`, `kotlin-test-junit5.jar`) | `~/workspace/tools/kotlin/kotlinc/lib/` |
| ktlint | `1.5.0` | `~/workspace/tools/ktlint-detekt/ktlint` |
| detekt CLI | `1.23.8` | `~/workspace/tools/ktlint-detekt/detekt-cli.jar` |
| Bloodmotion | `0.5.0` (video, not relevant to library proof) | `~/workspace/tools/bloodmotion/` |

Absent: Android SDK (`ANDROID_HOME` empty, no `~/Android`/`~/.android`),
system JDK, Maven, any Kotlin newer than 2.1.0, Compose compiler usable
against Compose 1.12 (the `compose-compiler-plugin.jar` in kotlinc 2.1.0's
`lib/` loads, but cannot read the 1.12.2 jars' metadata — probe above).

### Gradle caches: effectively empty

- `~/.gradle` does not exist.
- `~/workspace/preview-apis-tools/gradle-home` is 11 MB: daemon/native/
  notifications only, **no `caches/modules-2`** — zero cached dependencies.
- `~/workspace/video-studio-app-gradle-home` and
  `~/workspace/video-studio-tui-gradle-home` contain only wrapper dists
  (`gradle-9.6.1-bin` seen in the former).
- Therefore any Gradle build needing plugins/dependencies (Kotlin 2.5.0,
  AGP, Compose Multiplatform, `io.github.lumkit:sweeteditor-compose`,
  rootLibs catalog) must download them; offline it fails at resolution.
  This matches the recorded staging limits: "the wrapper cannot download
  in the packaging VM" (`lutter-300k/README.md`), "the artifact is not
  downloadable in this environment" (`lane6-editor/README.md`).

### Fast Compose bundled jars (usable as render classpath, not compile cp)

`~/workspace/tools/fast-compose/fast-compose-0.3.0-linux-x64/lib/` carries
Compose Desktop 1.12.2 (`runtime-desktop`, `ui-desktop`, `foundation-desktop`,
`animation-core-desktop`, …), `material3-desktop-1.12.0-alpha03`,
`material-icons-core/extended-desktop-1.7.3`, `kotlin-stdlib-2.4.21`,
`kotlinx-coroutines-core-jvm-1.11.0`, `skiko-awt-runtime-linux-x64-0.150.2`,
etc. Its `-cp` flag can run real library jars inside a preview, but the
preview source itself is interpreted, never type-checked (skill
`fast_compose_video` states this limit explicitly; multi-file projects and
`-cp` library jars are listed there as not verified).

## Target versions the staging must declare (not locally provable)

From `~/workspace/preview-apis-repo/gradle/libs.versions.toml` +
`gradle/wrapper/gradle-wrapper.properties` (anything-preview, the closest
KMP-ish Android+desktop staging):

| Component | Version |
|---|---|
| Kotlin | `2.5.0` (compose + serialization compiler plugins pinned to it) |
| AGP | `9.5.3` |
| Gradle wrapper | `9.9.4` (sha256 pinned in wrapper properties) |
| Compose BOM (Android) | `2026.12.00` (Compose 1.13.1; needs compileSdk 37.1) |
| Compose Multiplatform (desktop) | `1.12.1` |
| activity-compose | `1.13.1` |
| kotlinx-serialization / coroutines | `1.13.0` / `1.11.0` |
| JUnit | `6.1.3` |
| ktlint-gradle / detekt | `15.0.1` / `2.0.0-alpha.8` |
| compileSdk / minSdk / targetSdk | 37.1 / 26 / 36 (`build-logic` convention plugin) |
| Java source/target | 17, toolchain JDK 21, warnings as errors |

Declared caveat already in that repo's root `build.gradle.kts`: Kotlin 2.5.0
declares Gradle ≤9.8.1 / AGP ≤9.4.1 support; the pinned 9.9.4/9.5.3 pair is
outside that range and CI on the exact SHA is the gate.

**Version skew to state in any delivery:** local proof is kotlinc **2.1.0**
/ JUnit **5.11.3** / ktlint **1.5.0** / detekt **1.23.8**, while the target
is Kotlin **2.5.0** / JUnit **6.1.3** / detekt **2.0.0-alpha.8**. Local green
proves logic and 2.1-compatible syntax; it does not prove 2.5-only APIs,
Compose compilation, KMP `expect/actual` linking, or Android packaging.
Avoid Kotlin >2.1 language/library APIs in code meant to be proven here, or
declare the unproven part.

## rootLibs

- Coordinate, verified in clone `settings.gradle.kts` files
  (`video-studio-clone`, and the same line found for Lutter):
  `io.github.alexanderrotela20.catalog:version-catalog:1.2.7`, registered as
  version catalog `rootLibs`. It is Jessica's own catalog, used in all her
  projects; never flag it or propose vendoring it.
- It is **not** in any local cache, so a staging that references `rootLibs.*`
  aliases cannot resolve them offline; alias names must be copied from a
  clone that already consumes it, and resolution is a CI proof.
- Standing rule in `lutter-300k` deliveries: "`rootLibs` untouched", "no new
  dependencies" unless the number itself is the dependency decision (as
  SweetEditor-Compose was for lane 6).
- anything-preview does **not** use rootLibs: it has its own
  `gradle/libs.versions.toml` (table above) + `build-logic` convention
  plugins (`anything.kotlin-library`, `anything.android-app`). Which
  convention a new `sweeteditor-compose-rotalexdev` library follows is a
  decision for the parent/Jessica, not assumed here.

## Staging conventions found in `~/workspace`

### lutter-300k (`~/workspace/lutter-300k/`, build scratch in `lutter-300k-build/`)

- Zip of **only added files** at repo-relative paths + `README.md`
  (origin branch+SHA, destination, real counted totals, number→module→
  package map, close criterion) + `PROMPT.md` for the repo agent +
  `docs/numero-XX.md` per number. No existing repo file replaced; wiring
  insertions specified exactly in the prompt.
- Source layout mirrors the target repo modules:
  `<module>/src/commonMain/kotlin/dev/rotalex/lutter/...` and
  `src/commonTest/...`. Render-only Fast Compose preview code lives in a
  `preview/` subpackage, excluded from the joint compile and the app
  source set.
- Proof: joint chunked compile, module by module, main+tests together,
  `-Xfriend-paths`, preview excluded; then joint test run. Recorded result:
  every chunk exit 0, 6,136 passed / 0 failed / 0 skipped.
- Gradle explicitly not run locally ("Gradle is CI-only"); gate is
  `gradle check verifyModuleGraph checkKotlinAbi` in CI. Numbers close only
  after merge + green CI on exact merge SHA + verification.
- Compile script pattern (`lutter-300k-build/compile-joint.sh`): capped JVM
  (`-Xmx512m -XX:+UseSerialGC …` via `JAVA_OPTS` +
  `KOTLIN_COMPILER_JAVA_OPTS`), OOM (exit 137) retry loop, per-chunk logs
  with error/warning counts. Worth copying: this VM has ~8 GB RAM, 4 cores,
  `/tmp` only 512 MB — keep build output under `~/workspace`, chunk large
  compiles.

### anything-preview (`~/workspace/preview-apis-repo/` + `anything-preview-decisions/`)

- Full project staging (not zip-of-additions): `settings.gradle.kts` with
  `build-logic` included build, `FAIL_ON_PROJECT_REPOS`, `google()` +
  `mavenCentral()`; modules under `modules/`, `:core` aggregator,
  `:androidApp` + `:desktopApp` sharing the same Compose UI sources.
  Packages `dev.rotalexdev.anything.preview.*`, `api()` between modules.
- Lane stagings live outside the repo (`anything-preview-decisions/laneN-*/`)
  with `README.md` (decision, contents, declared limits), `docs/`
  (resolution evidence, license review, gradle wiring, device test plan),
  proposed module trees, and a `verify.sh` that compiles **only our own
  pure-Kotlin code** with kotlinc+JRE 21 and runs a plain `main` test
  runner. The third-party artifact is never compiled here; its
  `build.gradle.kts` is a staging sketch ("not applied"), plugin ids to be
  reconciled at integration.
- Lane 6 is the direct precedent for SweetEditor: interface module
  (`editor-surface`, zero third-party deps) + adapter module
  (`editor-sweeteditor`, the **only** module depending on
  `io.github.lumkit:sweeteditor-compose`), KMP shape
  `kotlin { androidTarget(); jvm("desktop") }` with
  `compose.runtime`/`compose.foundation` in `commonMain`, version pinned in
  the catalog (no floating versions), apps depend on the interface and pick
  the implementation at the composition root.

## Exact commands that work offline (verified patterns)

Environment preamble for every command:

```bash
export JAVA_HOME=$HOME/workspace/tools/jre-21/current   # or preview-apis-tools/jdk for javac
export PATH="$JAVA_HOME/bin:$PATH"
KOTLINC=$HOME/workspace/tools/kotlin/kotlinc/bin/kotlinc
LIB=$HOME/workspace/tools/kotlin/kotlinc/lib
JUNIT=$HOME/workspace/video-studio-300k/tools
```

Note: `~` does **not** expand inside a colon-separated `-cp` value — use
`$HOME` (this bit the probe in this check).

1. Pure-Kotlin compile + JUnit 5 run (probe-verified 2026-12-31):

```bash
$KOTLINC -jvm-target 21 \
  -cp "$LIB/kotlin-test.jar:$LIB/kotlin-test-junit5.jar:$JUNIT/junit-jupiter-api-5.11.3.jar" \
  -include-runtime -d build/probe.jar src/**/*.kt test/**/*.kt
java -jar $JUNIT/junit-platform-console-standalone-1.11.3.jar execute \
  --class-path "build/probe.jar:$LIB/kotlin-test.jar:$LIB/kotlin-test-junit5.jar" \
  --select-class <fqcn>   # or --scan-class-path
```

   Caveat: running tests via a hand-written `main` instead of the JUnit
   console needs the full JUnit jars (incl. `opentest4j-1.3.0.jar`) on the
   runtime classpath, or `kotlin.test` assertions throw
   `NoClassDefFoundError: org/opentest4j/AssertionFailedError` (observed).
   Lane 6 avoids this with plain asserts in its runner.

2. Joint main+test chunk compile (lutter-300k pattern, for large stagings):

```bash
export JAVA_OPTS="-Xmx512m -Xms32m -XX:+UseSerialGC -XX:MaxMetaspaceSize=160m -XX:ReservedCodeCacheSize=64m"
export KOTLIN_COMPILER_JAVA_OPTS="$JAVA_OPTS"
$KOTLINC -jvm-target 21 -cp "$LIB/kotlin-test.jar:$LIB/kotlin-test-junit5.jar:$JUNIT/junit-jupiter-api-5.11.3.jar:build/classes" \
  -Xfriend-paths=build/classes -d build/classes $(find <module>/src -name '*.kt' ! -path '*/preview/*' | sort)
```

3. Compose preview render/check (visual proof only, not type-check):

```bash
FC=$HOME/workspace/tools/fast-compose/fast-compose-0.3.0-linux-x64/bin/fast-compose
$FC check  path/to/Previews.kt
$FC list   path/to/Previews.kt
$FC render path/to/Previews.kt -o build/previews --density 2   # 4 for 1080x1920 from 270x480dp
```

   Read at least one rendered PNG: clean exit ≠ correct drawing (stand-ins
   for unbound APIs come with warnings; count them).

4. Style pre-checks (UNVERIFIED-CI until CI; versions skew vs target):

```bash
$HOME/workspace/tools/ktlint-detekt/ktlint --version        # 1.5.0
java -jar $HOME/workspace/tools/ktlint-detekt/detekt-cli.jar --version  # 1.23.8
```

5. Gradle binary sanity (no dependency resolution offline):

```bash
JAVA_HOME=$HOME/workspace/preview-apis-tools/jdk \
  $HOME/workspace/preview-apis-tools/gradle-9.9.4/bin/gradle --version --offline
```

## What cannot be proven here (declare, don't fake)

- Kotlin 2.5.0 compilation, Compose compiler output, KMP metadata/klib,
  `expect/actual` linking for `androidTarget`/`jvm("desktop")`.
- Android compile/package (no SDK, no AGP cache), AAR publication, Maven
  resolution of `io.github.lumkit:sweeteditor-compose` or rootLibs 1.2.7,
  native (C++/JNI) loading of the SweetEditor engine on Android/desktop.
- Runtime behavior of the real wrapper API; only our interface, reference
  implementation, fake, and pure converters can run here.
- Device behavior (Galaxy A05 SM-A055M) — lane 6 already has a device test
  plan doc as the gate before flipping any default.

## Recommendation for this staging

Follow lane 6's split, with lutter-300k's delivery discipline: pure-Kotlin
core/interface + tests proven by command 1/2, thin Compose/adapter surface
render-checked by command 3 and declared CI-verified, `verify.sh` +
README with real counts and declared limits, catalog pin (rootLibs vs own
`libs.versions.toml` to be decided), no number/claim closed on delivery.

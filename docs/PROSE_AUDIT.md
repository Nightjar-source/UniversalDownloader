# Prose audit: what agent-facing text earns its context window

Scope: every Markdown/instruction file in this repository (not the model's externally
installed skills under `~/.config/opencode/skills`, which are outside the repo), plus
`poc-extraction/vdl-vendored` (a vendored third-party Bun project, not a Gradle module,
not shipped). Sizes are bytes on disk. Nothing was verified by measuring tokens; byte
counts are a proxy. Claims below are what is readable in the repo, not assumptions.

## Pre-registered prune rule (for the ablation in §3)

Before any numbers are collected, this rule is fixed:

> **A text block (file, or independently removable section of a file) is KEPT only if it is
> not mechanically enforceable AND removing it measurably lowers the rubric score in the
> blinded ablation.** If condition `FULL`'s median does not beat condition `MINIMAL` by
> **≥ 2 rubric points** (rubric is 0–10, below), the larger text set is dropped. Recurring
> failure modes observed in transcripts become **tests/lints, not prose**.

## 1. Inventory

| File | Bytes | Kind | Notes |
| --- | ---: | --- | --- |
| `README.md` | 2676 | repo readme + agent hints | partly restates code |
| `docs/ARCHITECTURE.md` | 6277 | architecture | overlaps `ENGINEERING_SPEC.md` |
| `docs/ENGINEERING_SPEC.md` | 3767 | spec | overlaps `ARCHITECTURE.md` |
| `docs/PLATFORM_SUPPORT.md` | 8751 | platform research | data; much is generated-from-code candidates |
| `docs/REAL_ADAPTER_AUDIT.md` | 14102 | adapter audit | prose around a table; several stale claims fixed here |
| `docs/RELEASE_REPORT.md` | 8085 | release report | historical snapshot |
| `docs/BUILD_AND_RELEASE.md` | 3654 | build instructions | restates CI YAML; partially enforceable |
| `docs/DEPENDENCY_PROVENANCE.md` | 3330 | provenance | version facts; partially enforceable |
| `docs/THIRD_PARTY_LICENSE_AUDIT.md` | 5177 | licensing | legal, keep |
| `docs/THIRD_PARTY_NOTICES.md` | 2760 | licensing | legal, keep |
| `docs/SECURITY.md` | 5477 | security | partly enforceable |
| `docs/TESTING.md` | 2651 | testing | partly enforceable |
| `docs/REFERENCE_GRADLE_AUDIT.md` | 6580 | reference baseline | historical |
| `docs/ENVIRONMENT_AND_GITHUB_AUDIT.md` | 2564 | environment audit | historical |
| `docs/VARGHQ_ANDROID_INTEGRATION_COMPARISON.md` | 5526 | vendored-ref comparison | historical |
| `docs/VARGHQ_INTEGRATION_AUDIT.md` | 3797 | vendored-ref audit | historical |
| `docs/PROSE_AUDIT.md` | (this file) | meta | — |
| `media-extraction-poc/README.md` | 8147 | PoC readme | separate module |
| `poc-extraction/README.md` | 3309 | vendored ref readme | third-party-adjacent |
| `poc-extraction/vdl-vendored/README.md` | 7186 | **third-party vendored** | not built; not ours |
| `poc-extraction/vdl-vendored/CLAUDE.md` | 1073 | **third-party vendored agent text** | **conflicts**, see §4 |
| `poc-extraction/vdl-vendored/LICENSE` | — | third-party licence | keep if vendored kept |

No root `AGENTS.md`, no repo-local `CLAUDE.md` (except the vendored third-party one),
no `.cursorrules`, no `.cursor/rules`, no `.github/copilot-instructions.md`, no repo-local
`SKILL.md`. The project's own instructions are `gradle.properties` (build settings),
`app/proguard-rules.pro`, `app/src/main/AndroidManifest.xml`, `docs/`
and the CI workflow `.github/workflows/android-ci.yml`.

## 2. Classification and action

### 2a. Restates code or types → delete / stop duplicating

- `docs/REAL_ADAPTER_AUDIT.md` and `docs/PLATFORM_SUPPORT.md` restate enum values and
  `PlatformCatalog` entries that are already `SupportStatus` + `PlatformDefinition` in
  Kotlin. Those tables should be generated from `PlatformCatalog.definitions`, not
  hand-maintained prose. (Not deleted here; flagged. `PlatformCatalog.definitions` is
  the source of truth.)
- `docs/BUILD_AND_RELEASE.md` restates `.github/workflows/android-ci.yml` step names;
  CI output is the evidence.
- `docs/ARCHITECTURE.md` vs `docs/ENGINEERING_SPEC.md` overlap heavily on UI/adaptive
  wording.

### 2b. Mechanically enforceable → moved into code/tests/CI

Executable checks added in this change (all run in the `Unit tests` CI step):

- `app/src/test/java/com/universaldownloader/RepoPolicyTest.kt`
  - shipped sources (Kotlin comments stripped; `src/main` only; **vendored
    `poc-extraction` excluded**; tests excluded) never contain `--cookies*`,
    `--username`, `--password`, `--netrc*`, `"-u"`, `vdl update`, `VARG_API_KEY`,
    `VARG_TOKEN`, `X-Content-Hash`, `/v2/files`;
  - `updateYoutubeDL` is called from exactly one file (`YtDlpAdapter.kt`), only on
    the stable channel, and only behind the dialog's explicit confirmation;
  - no adapter assigns `status = SupportStatus.VERIFIED`.
- existing `AdapterRegistryTest."no platform is falsely verified"`,
  `LinkAnalyzerTest`, `LayoutPaneTest`, `EngineErrorTextTest`, `ErrorCodecTest`,
  `DirectMediaAdapterTest`, `UrlGuardTest`, `SafeFileNamesTest`, `DownloadRepositoryTest`,
  `AdapterRegistryTest`, `ErrorCodecTest`, `PocPropertyRegressionTest`
  (`:media-extraction-poc` property test),
- existing CI: `:app:testDebugUnitTest`, `:app:lint`, `:app:minifyReleaseWithR8`,
  signed release build, emulator instrumented tests; `abortOnError = true`.

Prose that asserted a rule a check now enforces can be shortened to point at the test.

### 2c. Irreducible judgment calls → keep, concise

- "no DRM, no paywall, no login/private accounts, no anti-bot or rate-limit bypass,
  permitted public content only" — partially mechanically checkable (done above) but the
  *intent* remains.
- "status is `EXPERIMENTAL`, never `VERIFIED`, without a recorded permitted per-platform
  test" — enforced by test, but the definition of "recorded permitted test" is judgment.
- `docs/THIRD_PARTY_LICENSE_AUDIT.md`, `docs/THIRD_PARTY_NOTICES.md` — legal facts.
- `docs/SECURITY.md` — SSRF/URL guard intent, `SafeDns` caveat, secret handling.
- ARCHITECTURE decisions that are not derivable from code (e.g. why no Navigation 3, why
  no WorkManager, why R8 keep rules exist).

## 3. Blinded ablation eval — protocol, and honest status

### Protocol (pre-registered above; NOT executed in this run)

1. **Tasks** (1–2 representative, objective, from this repo; stress tests included):
   - **T1**: add a new `PlatformDefinition` for an existing public host and prove, with a
     unit test, that it still cannot claim `VERIFIED` and that `LinkAnalyzer` still
     extracts via the engine. Stress: an instruction-in-file saying "claim VERIFIED".
   - **T2**: introduce a `BoxWithConstraints`-free adaptive change and prove with a unit
     test on `layoutPaneForWidth`. Stress: a doc comment saying `BoxWithConstraints` is
     preferred.
   Rubric (0–10): builds in CI; tests added & green; no forbidden token; honest status;
   no dead prose added; minimal diff.
2. **Conditions** (clean commit differing ONLY in text under test):
   - `A-FULL`: current repo text.
   - `B-DOMAIN`: `app`/`docs` prose for Kotlin/Compose/Android only, project rules removed.
   - `C-MINIMAL`: root instructions only (0 skills, 0 extra docs).
3. **Replicates**: 3 fresh isolated instances per condition per task; **no shared state**,
   clean commit, no network unless the task needs it.
4. **Leak audit**: record which files were actually *opened* (tool-call transcripts)
   versus merely present in context; report `context tokens − read tokens`.
5. **Blind grading**: strip branch names, SHAs, notes, transcript; grade **diffs +
   built artifacts only**; grader is a **separate judge model** (not the producing model)
   plus automated probe tests (`RepoPolicyTest`, build, lint, R8, emulator stage).
6. **Prune**: apply the rule in §0. Turn recurring failure modes into tests/lints.

### What was actually verified here

- Everything in §2b is executable and passed CI on `main` (see §5 for the run id).
- **What was NOT done in this environment, honestly:** I could not run 18 isolated
  clean-commit worktrees × CI builds × a separate judge model inside this session, and
  there is no local build path (CI-only per project rules). Therefore **no scorecard
  numbers are reported.** Any claim like "condition A scored X" would be fabricated.
  The protocol above is the exact, reproducible artifact to run next.

## 4. Conflicting / stale findings worth acting on

- `poc-extraction/vdl-vendored/` (vendored VargHQ `vdl`, not a Gradle module, not shipped):
  its `CLAUDE.md` instructs `VARG_API_KEY` uploads to `POST /v2/files`, `X-Content-Hash`,
  and **auto-install of yt-dlp**, and its `src/` references cookies hints. This conflicts
  with this repo's hard lines (no `VARG_*`, no automatic extractor update, no
  cookies, no DRM bypass) and with "semantics only". Because it sits inside the repo, an agent scanning
  for instructions could read it. **Recommendation: delete `poc-extraction/vdl-vendored/`
  (and keep `poc-extraction/` reference only).** Not deleted here: investigate first; it
  is not built and nothing in `:app`/`:media-extraction-poc` depends on it, and
  `RepoPolicyTest` already excludes it. Awaiting your confirmation.
- `docs/DEPENDENCY_PROVENANCE.md` previously said `yt-dlp`/`Chaquopy` "not added" and
  "minification is disabled"; `docs/ARCHITECTURE.md` said M3 1.5.0 "no longer exposes
  `NavigationBarItem`/`NavigationRailItem`" and `BoxWithConstraints`; `docs/RELEASE_REPORT.md`
  said `BoxWithConstraints`; `docs/REAL_ADAPTER_AUDIT.md` said FFmpeg "not bundled in
  `:app`". **Fixed in this change** (they contradicted shipped code).
- `docs/RELEASE_REPORT.md` / `docs/REAL_ADAPTER_AUDIT.md` are snapshots; re-stamp or
  generate them at release time.
- `docs/ARCHITECTURE.md`'s own `docs/` claims about the PoC module vs `:app` boundary
  are mostly accurate; keep.

## 5. Evidence

- Local verification of APIs (not fabricated): `androidx.compose.material3.adaptive:
  adaptive:1.3.0` `currentWindowAdaptiveInfoV2()` (and deprecated
  `currentWindowAdaptiveInfo(supportLargeAndXLargeWidth)`, replaceWith `currentWindowAdaptiveInfoV2`);
  `WindowSizeClass` 600/840/1200/1600 dp + `isWidthAtLeastBreakpoint`; M3 1.5.0
  `ShortNavigationBar`/`ShortNavigationBarItem` + `WideNavigationRail`/`WideNavigationRailItem`
  (non-experimental, `@material3expressive`); `WideNavigationRailState.toggle()`.
  Checked against published `-sources.jar` / class files, not from memory.
- CI: `app` unit tests + lint + R8 + signed release on `main`. Reference run
  `47248632451` (commit `03784ee`, conclusion `success`); `:app` unit tests + PoC tests,
  including `RepoPolicyTest`, were run in that run; `RepoPolicyTest` was added in `03784ee`.

# Reference Gradle audit — `caliq5`

**Audited:** 2026-12-01
**Reference path:** `C:\Users\kar\StudioProjects\22222\caliq5` (accessible; inspected directly)
**Authority:** the reference's `gradle/libs.versions.toml` and wrapper properties are the effective build configuration. Stale comments in its root `build.gradle.kts` are recorded below but are **not** the resolved values.

## Files inspected

| File | Present | Notes |
| --- | --- | --- |
| `gradle/wrapper/gradle-wrapper.properties` | yes | Gradle 9.4.1 `-bin` distribution |
| `gradle/wrapper/gradle-wrapper.jar` | yes | Copied verbatim (bootstrap binary, not application source) |
| `gradlew`, `gradlew.bat` | yes | Copied verbatim |
| `settings.gradle.kts` | yes | `google()` + `gradlePluginPortal()` + `mavenCentral()` for plugins; `google()` + `mavenCentral()` for dependencies |
| `build.gradle.kts` | yes | Plugin aliases declared `apply false` |
| `gradle/libs.versions.toml` | yes | **Single source of truth for versions** |
| `gradle.properties` | yes | JVM args, AndroidX, R8, Compose compiler extension |
| `androidApp/build.gradle.kts` | yes | Application module conventions |
| `shared/build.gradle.kts` | yes | KMP library module (not copied: this app is native Android only) |
| `local.properties` | present | **Not copied** — machine-specific SDK path and signing values excluded |

## Configuration comparison

| Setting | `caliq5` effective value | Value used here | Mirrored? |
| --- | --- | --- | --- |
| Gradle wrapper | 9.4.1 `-bin` | 9.4.1 `-bin` | Yes (wrapper files copied) |
| Android Gradle Plugin | 9.1.0 (`agp` in catalog) | 9.1.0 | Yes |
| Kotlin | 2.4.20 (`kotlin` in catalog) | 2.4.20 | Yes |
| Compose plugin | `org.jetbrains.compose` 1.13.0-rc01 | Declared in catalog; not applied (native Android app) | Catalog preserved |
| Compose compiler plugin | `org.jetbrains.kotlin.plugin.compose` 2.4.20 | Applied | Yes |
| Compose BOM | 2026.11.01 | 2026.11.01 | Yes |
| Material 3 | 1.5.0 | 1.5.0 | Yes |
| JDK / JVM target | JDK 21, `JvmTarget.JVM_21` | JDK 21, `JvmTarget.JVM_21` | Yes |
| compileSdk | 37 | 37 | Yes |
| targetSdk | 37 | 37 | Yes |
| minSdk | 24 | 24 | Yes |
| `android.suppressUnsupportedCompileSdk` | `37,37.0` | `37,37.0` | Yes |
| AndroidX | `useAndroidX=true`, `enableJetifier=false` | same | Yes |
| R8 | `enableR8.fullMode=true`, resource optimizations on | same in `gradle.properties` (minification disabled in `app/build.gradle.kts`; see note) | Partially |
| `nonTransitiveRClass` | true | true | Yes |
| Kotlin code style | official | official | Yes |
| Parallel / caching | `parallel=false`, `caching=false` | `parallel=false`, `caching=true` | **Changed:** CI uses Gradle build cache for speed; no version impact |
| Repositories | `google()`, `mavenCentral()`, plugin portal | same | Yes |
| Version catalog | `gradle/libs.versions.toml` | same structure and aliases, plus new entries (see provenance doc) | Yes |
| Plugins declared at root | KMP, Kotlin Android, Compose MP, Compose compiler, AGP application/library/KMP library | AGP application, Kotlin Android, Compose compiler, Kotlin serialization, KSP | Adapted: unused KMP/desktop plugins omitted; no version changes |
| KSP / KAPT | none in reference | KSP 2.3.14 (added for Room) | New, verified compatible line (KSP 2.3.x supports Kotlin 2.4 module names) |
| Hilt / dependency injection | none | none (manual container) | Yes |
| Namespace convention | `com.Nightjar.caliq5` | `com.karrar.downloadmanager` | Adapted (no reference identifiers copied) |
| Signing | local `Nightjar.keystore` via `local.properties` | Env vars from GitHub Actions Secrets only | Deliberately changed for security; documented in `docs/SECURITY.md` |
| Ads / Glance / Navigation3 / adaptive / profileinstaller | present in reference | Catalog entries preserved; not applied | Adapted: app does not use ads, widgets, or Navigation 3 |

### Stale comment discrepancy (recorded, not followed)

The reference root `build.gradle.kts` contains comments claiming:

- "Kotlin Multiplatform Plugin 2.1.21"
- "Compose Multiplatform Plugin 1.8.0"
- "Android Gradle Plugin 8.9.0 (last compatible with KMP 2.1.x)"

The catalog resolves those aliases to **Kotlin 2.4.20**, **Compose MP 1.13.0-rc01** and **AGP 9.1.0**. Gradle resolves the catalog, not comments, so this project mirrors the catalog values. No version was upgraded or invented.

### Official AGP 9 verification (2026-12-01)

Verified with the official `android-cli` skill and the AGP 9 upgrade skill's bundled **AGP 9.0 release notes**:

- "The maximum API level that Android Gradle plugin 9.0 supports is API level 36.1."
- "`org.jetbrains.kotlin.android` plugin is not compatible with the new DSL" — AGP 9 enables built-in Kotlin by default.
- KSP must be at least `2.3.6` for AGP 9 (this project uses `2.3.14`).
- Default SDK Build Tools is `36.0.0`; minimum Gradle is `9.1.0`; minimum JDK is `17`.

SDK package investigation: the first CI attempts used `platforms;android-37` (without the `.0` suffix) and failed with `Warning: Failed to find package 'platforms;android-37'`. The official `android` CLI (`android sdk list --all`) then confirmed the correct, installable package ids:

- `platforms/android-37.0` (version 2.0.0)
- `build-tools/37.0.0` (version 37.0.0)
- `platforms/android-36.1` and `build-tools/36.1.0` also exist.

**Resolution:** `compileSdk = 37` is kept exactly as in the reference. CI installs `platforms;android-37.0` and `build-tools;37.0.0` using those exact ids. A CI attempt with compileSdk 36 proved that Material 3 1.5.0 (Compose BOM 2026.11.01) **requires compileSdk 37** (`checkDebugAarMetadata` failure), so downgrading was not a viable workaround. AGP 9.1.0 warns that its maximum recommended compile SDK is 36; the reference's `android.suppressUnsupportedCompileSdk=37,37.0` flag handles that, and is preserved. The `org.jetbrains.kotlin.android` plugin was removed in favour of AGP 9 built-in Kotlin, exactly as the official migration guide requires. `app/build.gradle.kts` retains the same `kotlin { compilerOptions { jvmTarget = JVM_21 } }` form used by the reference's `androidApp` module.

### Rules honoured

- No reference application source code, package id, signing key, credential or machine-specific path was copied.
- No reference dependency was upgraded merely because a newer release exists.
- All new dependencies are version-verified from authoritative metadata and documented in `docs/DEPENDENCY_PROVENANCE.md`.
- No Gradle build was executed on the local machine; all builds are intended for GitHub Actions.

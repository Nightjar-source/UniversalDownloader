# Build and release

## Toolchain (must match the reference audit)

| Item | Value |
| --- | --- |
| Gradle wrapper | 9.4.1 (`-bin`), committed including `gradle-wrapper.jar` |
| JDK | 21 (Temurin on Actions) |
| AGP | 9.1.0 |
| Kotlin | 2.4.20 |
| Compose BOM / Material 3 | 2026.11.01 / 1.5.0 |
| SDK | compileSdk 37, targetSdk 37, minSdk 24 |
| Repositories | `google()`, `mavenCentral()`, `gradlePluginPortal()` for plugins |

**Do not build on the local machine.** All Gradle tasks run on GitHub-hosted Ubuntu runners.

## Repository setup (one-time, requires your action)

1. Create or choose a GitHub repository and connect the agent through a secure GitHub authorization flow (GitHub CLI `gh auth login`, or a built-in GitHub integration). **Do not paste a personal access token into chat, source files or workflow YAML.** The token previously pasted in chat is exposed — revoke it.
2. Push the repository contents. CI runs on pushes to `main`/`master`/`develop` and on pull requests.
3. In **Settings → Secrets and variables → Actions**, add:

   | Secret | Meaning |
   | --- | --- |
   | `ANDROID_KEYSTORE_BASE64` | Base64 of a release keystore you generate and keep outside the repo |
   | `ANDROID_KEYSTORE_PASSWORD` | Keystore store password |
   | `ANDROID_KEY_ALIAS` | Key alias inside the keystore |
   | `ANDROID_KEY_PASSWORD` | Key password |

4. Generate a keystore locally **once**, outside any repository, e.g.:
   `keytool -genkeypair -v -keystore release.jks -keyalg RSA -keysize 2048 -validity 10000 -alias <alias>`
   then base64-encode it into the secret. Never commit the `.jks` file. Back it up safely; losing it means you cannot sign future updates with the same identity.

## CI workflow — `.github/workflows/android-ci.yml`

Runs `testDebugUnitTest`, `lintDebug` and `assembleDebug`. Uploads the debug APK and the test/lint reports as artifacts. It fails on any test or lint error. It never signs or publishes anything.

## Release workflow — `.github/workflows/android-release.yml`

Triggered by pushing a `v*` tag (or manual dispatch with an existing tag). Steps:

1. Verifies all four signing secrets exist; **fails closed** if any is missing.
2. Decodes the keystore into `$RUNNER_TEMP` (outside the workspace) and passes values only as environment variables.
3. Installs the SDK platform, runs unit tests and lint, then `assembleRelease`.
4. Verifies the APK with `apksigner verify --print-certs`. An unsigned APK can never be published.
5. Uploads the signed APK as an artifact and creates a GitHub Release with generated notes using the built-in `GITHUB_TOKEN` (`contents: write` only).

Reliable APK discovery uses `find app/build/outputs/apk/release -maxdepth 1 -name '*.apk' -type f` rather than shell globstar recursion.

## Versioning

`versionCode`/`versionName` live in `app/build.gradle.kts`. For a release: bump them, commit, then tag, e.g. `git tag -a v1.0.0 -m "v1.0.0" && git push origin v1.0.0`.

## Status of builds in this delivery

The repository `Nightjar-source/UniversalDownloader` was created and pushed. **CI is green** (`Android CI` success: unit tests + lint + assembleDebug) and **the signed release succeeded** (`Android Signed Release` `v1.0.0`: unit tests + lint + signed `assembleRelease` + `apksigner verify` + GitHub Release). The four signing secrets are configured on the repo using the user's official keystore; nothing key-related is committed. See `docs/RELEASE_REPORT.md` for exact run/artifact/release URLs. The user-provided classic PAT was used only to create/push and configure the repo via API and was not stored; it must be revoked because it was pasted in chat.

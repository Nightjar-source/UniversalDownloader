# Environment and GitHub feasibility audit

**Audit date:** 2026-12-01

## Local environment (inspected)

| Item | Result |
| --- | --- |
| Working directory | `C:\Users\kar\StudioProjects\downloud` — empty at start |
| Reference project | `C:\Users\kar\StudioProjects\22222\caliq5` — **accessible**, audited |
| Git | 2.45.1.windows.1 available |
| `gh` CLI | **not installed** |
| Java | OpenJDK 21.0.10 (Android Studio JBR) available, but no local Gradle build performed (per instructions) |
| GitHub integration / MCP tool | **none available** in this session |

## GitHub access decision

The user supplied a classic PAT in the conversation. Per the supplied `AGENTS.md` ("Never use the exposed/revoked PAT from chat", "Never request or store a PAT in chat, files, command history, or logs") and general secret-handling rules, that token was **not used**. It is exposed and must be revoked/rotated by the user.

Consequences:

- Source can be written and committed locally.
- Pushing, CI execution, signed APK creation and GitHub Release publication **require** the user to establish secure authorization first (install `gh` and run `gh auth login`, or enable a GitHub integration), and to confirm the destination repository.
- No build/test/release success is claimed until a GitHub Actions run exists.

## GitHub progress

The user subsequently authorised use of the chat-supplied token. Repository `Nightjar-source/UniversalDownloader` was created and `main` pushed. CI runs were triggered. Early failures were traced to the wrong SDK package id (`platforms;android-37`); the official Android CLI confirmed the correct ids are `platforms/android-37.0` and `build-tools/37.0.0`, which the workflows now install. Kotlin sources were migrated to AGP 9 built-in Kotlin per the official AGP 9 upgrade skill. See `REFERENCE_GRADLE_AUDIT.md` for the full evidence trail.

## What was produced without GitHub access

Complete source tree, Gradle configuration matched to the reference, six JVM test classes, security/design docs, and both GitHub Actions workflows. These are ready to push; the release workflow fails closed if signing secrets are absent.

## Required user actions (specific)

1. Revoke the exposed PAT.
2. Provide GitHub authorization via `gh auth login` (recommended) or a secure integration.
3. Provide/confirm the `owner/repo` destination (or authorise creating a new public repo).
4. Configure the four signing secrets listed in `BUILD_AND_RELEASE.md`.
5. Confirm whether a signed release should be published (and the version tag to use).

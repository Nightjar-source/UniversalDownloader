# Security and privacy decisions

**Review date:** 2026-12-01. Scope: Kotlin/Compose source, Gradle configuration and GitHub Actions workflows in this repository.

## Threat model

Untrusted inputs are: pasted/shared URLs, HTTP responses and metadata (titles, content types, lengths), redirect targets, downloaded file bytes, and local file paths derived from metadata. The app must not become an SSRF proxy, must not write outside its own storage, must not leak credentials, and must not touch protected content.

## Decisions implemented

| Area | Decision |
| --- | --- |
| URL intake | `UrlGuard` accepts only `http`/`https`, rejects userinfo, empty/oversized input (>4096 chars), localhost and `.local`/`.internal`/`.localdomain`/`.home.arpa` suffixes, and private/loopback/link-local/multicast IP literals. Bare hosts are normalised to `https://`. |
| DNS/SSRF | A single OkHttp client uses `SafeDns`, which resolves every hostname (including every redirect hop) and fails if any resolved address is private, loopback, link-local, unique-local or multicast. Redirect targets are re-validated with `UrlGuard` before a transfer starts. |
| Credentials | No password, cookie, token or browser-session collection anywhere. No login UI. `UrlGuard` rejects `user:pass@host` URLs. |
| Secrets | No secrets in source, docs, Gradle files, workflows or logs. Release signing reads four environment variables injected from GitHub Actions Secrets. The keystore is materialised in `$RUNNER_TEMP`, outside the workspace, and never printed. |
| PAT handling | The classic token pasted in chat was **not used**, stored or referenced. It must be treated as compromised and revoked. Workflows use only the built-in `GITHUB_TOKEN` with minimum permissions (`contents: read` for CI, `contents: write` for release). |
| Logging | No request/response URL logging. `Redactor` strips token/signature/key/password-like query parameters before any URL is displayed. Error messages use fixed string resources; raw exception messages are not shown. |
| File paths | `SafeFileNames.sanitize` removes path separators, traversal sequences, control characters and Windows reserved names, and caps length at 100 characters. Downloads are written to app-specific external storage via a generated `.part` file in the app cache. |
| Atomicity | Completed transfers are moved with `ATOMIC_MOVE`, with a non-atomic fallback only when the filesystem does not support it. Interrupted `.part` files are deleted on cancel and reconciled on restart. |
| Size limits | Content-Length and running byte count are checked against a 4 GiB ceiling and available free space before and during the transfer. Incomplete transfers are rejected rather than finalised. |
| Media type | Only `video/*`, `audio/*` and `image/*` MIME types are accepted; other content types are rejected. Extension is only a hint; the server content type wins. |
| Permissions | `INTERNET`, `ACCESS_NETWORK_STATE`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_DATA_SYNC`, `POST_NOTIFICATIONS`, `WAKE_LOCK`. No broad storage permission; app-specific directories and FileProvider are used. Notifications are requested at runtime on API 33+. |
| Data at rest | Room database and DataStore are excluded from backup/cloud/device transfer via `backup_rules.xml` and `data_extraction_rules.xml`; `allowBackup=false`. |
| Exported components | The only exported activity handles `MAIN`, `SEND` (text) and `VIEW` (http/https). The download service and FileProvider are not exported. |
| Native code / shell | No native binaries, no JNI, no shell execution, no user input concatenated into a command. No FFmpeg/yt-dlp/Chaquopy bundled. |
| DRM / access controls | No DRM decryption, paywall bypass, login bypass, private-account access, anti-bot evasion or rate-limit evasion is implemented or planned. |
| Network behaviour | No hidden background downloads. Every transfer is user-initiated from an explicit Download button. No analytics, no crash-report uploads, no local media uploads. |

## Residual risks and follow-ups

- `SafeDns` blocks private resolved addresses but does not implement DNS pinning; a hostile DNS rebound between validation and connection is out of scope for this build. Certificate transparency/pinning is not implemented.
- Redirect chains are validated hop by hop, but a server could change content type after probing; the stream is re-checked byte-count-wise, not re-parsed.
- HTTPS is not enforced for user-supplied direct URLs (plain `http` is allowed by the contract). Consider restricting to HTTPS in a future policy update.
- Minification/R8 is disabled pending CI validation of keep rules; release size and obfuscation are not yet optimised.
- Release signing secrets and repository access are external prerequisites (see `BUILD_AND_RELEASE.md`).
- The exposed PAT in the conversation must be revoked, and any repository it granted access to should be audited.

## Security checklist (to repeat before each release)

- [ ] `grep` source and workflows for token-like strings and absolute machine paths.
- [ ] Confirm no keystore, `.jks`, `local.properties` or credential file is tracked.
- [ ] Run unit tests including malicious URL, redirect and filename cases.
- [ ] Review manifest permissions and exported components with `apkanalyzer`/`aapt dump badging`.
- [ ] Verify the release APK signature with `apksigner verify --print-certs` in CI.
- [ ] Confirm the release workflow fails closed when signing secrets are absent.

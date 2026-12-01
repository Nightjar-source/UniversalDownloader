# Testing

All commands below are executed by GitHub Actions, never on the local machine.

## JVM unit tests (`./gradlew testDebugUnitTest`)

| Test class | Covers |
| --- | --- |
| `UrlGuardTest` | Valid/invalid schemes, userinfo rejection, local/private host and IP-literal blocking, DNS hardening, bare-host normalisation |
| `AdapterRegistryTest` | URL recognition, short domains, direct-media recognition, catalog fallback, no false `VERIFIED` status, catalogue coverage |
| `DirectMediaAdapterTest` | HEAD/Range probing with canned HTTP responses, MIME allow-list, HTTP error mapping, redirect-to-private rejection |
| `SafeFileNamesTest` | Path traversal/separator removal, reserved names, length bound, MIME-based extension and allow-list |
| `ErrorCodecTest` | Stable persistence codes for all typed errors |
| `DownloadRepositoryTest` | Duplicate detection (URL + format), model/entity round trip, restart recovery of interrupted items, unknown-size progress |

Tests use hand-written fakes (`FakeDao`) and OkHttp application interceptors returning canned responses. **CI does not depend on any third-party social media service**, so results are repeatable.

## Not yet covered / follow-ups

- Compose UI tests for critical journeys (need a device/emulator or Robolectric; both are deferred to avoid unverified dependencies on the audited toolchain).
- Instrumented tests for foreground-service start/stop, notification permission and Media3 playback on a real device.
- Emulator matrix for phones, foldables/tablets, API 24/30/37, RTL and font scaling.
- Property-based tests for `UrlGuard` with a larger malicious URL corpus.

## Manual QA checklist (once an APK artifact is available)

1. Offline: downloaded item plays; library search/filter works; settings open; no network banner blocks local features.
2. Online: paste a public direct `.mp4` URL → inspect → choose Original → download → appears in library → plays.
3. Paste a YouTube/TikTok link → receives an explicit unsupported error, not a fake download button.
4. Pause/resume a large file; cancel; retry after a failure; restart the app mid-download and confirm the item is marked failed and retryable.
5. Change language to العربية → RTL layout and Arabic strings; change theme; toggle Wi-Fi-only.
6. Share a `https` link from another app → app opens with the link prefilled.

## Definition of done for a release

- `testDebugUnitTest` green in GitHub Actions.
- `lintDebug` green (no unresolved errors).
- `assembleRelease` produces a signed APK verified by `apksigner`.
- Release created with the signed APK attached and a recorded commit/tag/run URL.

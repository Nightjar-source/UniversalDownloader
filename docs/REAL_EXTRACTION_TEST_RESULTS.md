# Real extraction test results

Date: 2026-12-04.

## Automated checks

Build verification is recorded separately in final output. Unit tests cover
URL guards, direct media probing with canned HTTP, public HTML parsing, format
mapping, retry/state, policy, safe names, etc. Unit tests are not live
extraction.

## Live permitted tests

**No new permitted live URL test was run in this environment. No physical
Android device / emulator runtime test is claimed.** Therefore:

- No platform is marked `VERIFIED`.
- `YtDlpAdapter` status remains `EXPERIMENTAL`.
- `YtDlpMediaExtractionEngine` status remains `EXPERIMENTAL`.
- `KarrarYtDlpEngine.verified=false`.
- No claim that every target platform works.
- No claim that `media-extraction-poc` downloaded a real URL in this task.

## Required real test protocol (to run in CI/device)

1. Use a public URL whose terms permit saving.
2. `getInfo(url)` returns real title + non-fabricated formats.
3. Thumbnail is real or null.
4. `formats` includes real direct URLs; no invented quality.
5. Select a quality; `download` returns an existing local file.
6. Progress callback percent is real or null; no fake speed.
7. Media3 plays downloaded local file.
8. Cancel/pause/resume/retry tested where supported.
9. MP3/audio-only tested when source permits.
10. Subtitle tested only if source returns subtitles.
11. Record platform, app version, engine version, date, result, no credentials.

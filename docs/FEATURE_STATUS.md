# Feature Status

RZ Studio V2 is actively being developed. This page intentionally avoids presenting intended functionality as completed functionality.

## Status definitions

- **Verified:** implemented and supported by reproducible test or runtime evidence for the stated environment.
- **In progress:** implementation exists but acceptance evidence is incomplete.
- **Planned:** product requirement; implementation is not confirmed.
- **Unverified:** a claim or result has been reported but the underlying evidence has not been independently checked.

## Current status snapshot

| Area | Status | Notes |
|---|---|---|
| Android application project and build workflow | In progress | Inspect the exact workflow run and source SHA before relying on an APK. |
| Music playback and vocal recording | In progress | End-to-end device behavior must be validated. |
| Separate backing and vocal tracks | In progress | Do not assume complete mix/export workflow. |
| Oboe native audio engine | In progress | PR #16 is a draft integration; it is not proof that the active recording UI uses the engine. |
| PCM pre-buffer and full-duplex lifecycle tests | In progress | Require exact-head API 31/API 35 results and raw physical-device evidence. |
| Lyrics discovery and automatic synchronization | Planned / unverified | Automatic text discovery and timestamp synchronization are separate capabilities. |
| Manual LRC/TXT lyric import | Planned / unverified | Verify implementation and import-safety tests before marking complete. |
| Noise reduction and audio effects | Planned / unverified | Do not promise Telegram-equivalent noise cleanup without device tests. |
| Mixing and export | In progress | Verify separate source tracks and rendered output independently. |
| Optional external/API integrations | Optional direction | Not a prerequisite for core recording/playback; implementation and consent flow require separate verification. |

## Evidence rules

For each status change, record source commit SHA, exact test command or workflow run, Android API/device, PASS/FAIL/NOT RUN, APK SHA-256 when applicable, and supporting logs or artifacts.

A passing unit test does not prove real-time audio performance. Emulator instrumentation does not replace physical-device validation. User-reported results must be labeled user-reported until raw evidence is reviewed.

# Android Device Test Matrix

This document separates emulator verification from real-device acceptance. A passing unit test or APK build is not a device-test pass.

## CI emulator matrix

| Target | Required test | Acceptance |
|---|---|---|
| Android API 31 | `connectedDebugAndroidTest` | Instrumentation job passes on the exact PR head SHA |
| Android API 35 | `connectedDebugAndroidTest` | Instrumentation job passes on the exact PR head SHA |

The current instrumented smoke test verifies that the installed target package matches the app application ID. This is a platform/install smoke test only; it does not validate audio latency, recording quality, playback synchronization, lyrics timing, or long-duration stability.

## Physical-device acceptance

**Status: NOT RUN — real-device evidence is required.**

A physical-device result must identify:
- Device manufacturer/model and Android version/API level.
- Exact tested source commit SHA.
- Installed APK SHA-256.
- Install and first-launch result.
- Microphone permission allow/deny behavior.
- Recording start/stop and saved-take playback.
- Background playback while recording, if that feature is exposed.
- Audio route changes (speaker, wired headset, Bluetooth where available).
- Incoming-call/audio-focus interruption and recovery.
- A minimum 10-minute record/playback soak with no crash, unexplained stop, or lost take.
- Logcat/runtime evidence for failures and relevant audio route/callback events.

Do not mark a physical-device test PASS from emulator output, screenshots of the UI alone, or a successful APK build. If a feature is not implemented or cannot be exercised in the tested build, mark it NOT AVAILABLE / NOT TESTED rather than PASS.

## Evidence record

For each device/API target, attach:
1. Test run URL and job result.
2. Source SHA and APK SHA-256.
3. Device details.
4. Test-case results with timestamps.
5. Relevant logcat excerpt or exported runtime JSON.
6. Failure description and retest reference, if applicable.

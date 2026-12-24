# Contributing

Thank you for considering a contribution to RZ Studio V2.

## Before starting

1. Check open issues and pull requests to avoid duplicate work.
2. For substantial changes, open an issue describing the problem and proposed approach.
3. Keep changes focused. Do not combine unrelated refactors, dependency upgrades, and feature work.
4. Preserve the project's pinned toolchain unless a separately reviewed upgrade is required.

## Development requirements

- Android / Kotlin project.
- JDK 17.
- Android SDK Platform 36.1 and Build-Tools 36.0.0.
- Gradle Wrapper 9.3.1 when available in the checked-out branch.

Do not use a system Gradle version as a silent substitute for the pinned wrapper.

## Required verification

Run relevant checks and report actual results. For Android changes, include as many of these as apply:

- JVM unit tests.
- Debug APK build.
- API 31 emulator instrumentation.
- API 35 emulator instrumentation.
- Physical-device validation for audio routing, latency, recording, and playback.

A skipped test is not a pass. Clearly label unavailable or unrun checks as NOT RUN. Include the exact source commit SHA and APK SHA-256 when an APK is produced.

## Audio-engine changes

For audio lifecycle, playback, capture, or mixing changes, document device/API level and route, negotiated sample rate/channel/buffer configuration, playback start and capture frame observations, underruns/dropouts/xRun counters, test duration, raw logs, and known limitations.

Do not infer hardware timestamp synchronization from callback frame observations alone.

## Pull requests

- Use the pull request template.
- Explain root cause, fix, retest, and evidence.
- Keep implementation claims aligned with what is actually built and tested.
- Do not include secrets, private user data, or copyrighted media without permission.
- Do not merge while required checks are failing, missing, or tied to a different head SHA.

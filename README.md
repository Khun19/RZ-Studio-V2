# RZ Studio V2

RZ Studio V2 is an Android karaoke and vocal-recording application under active development. The project aims to let users play a backing track, record vocals, work with lyrics, and mix or export recordings.

**Project status:** development / pre-release. This repository does not currently provide a verified stable release APK. Features must be treated as available only when implementation and test evidence are present.

## Current product direction

- Android-first karaoke and vocal recording.
- Separate backing-track and vocal-track workflows.
- Practical, non-AI audio controls such as input gain and supported effects.
- Lyrics display and local lyric-file support.
- Optional external/API integrations may be added as opt-in capabilities. They are not required for core recording and playback, and no cloud AI feature should be assumed available merely because a provider SDK or configuration exists in source.

## Feature status

See [Feature status](docs/FEATURE_STATUS.md) for the distinction between verified, in-progress, planned, and unverified functionality. Emulator success does not replace physical-device testing.

## Android requirements

The project currently targets:

- Minimum Android: 12 (API 31)
- Target Android: API 36
- Java: 17
- Gradle Wrapper target: 9.3.1
- Android SDK Platform: 36.1
- Android Build-Tools: 36.0.0

Keep the versions declared by the project unchanged unless a dedicated, tested dependency-upgrade change is approved.

## Build

### GitHub Actions

Use the repository's **Actions** tab to inspect build runs. Confirm the exact source commit SHA, test job conclusions, APK artifact, and SHA-256 evidence before distributing an APK.

### Local build

The default branch currently needs a checked-in Gradle Wrapper script and wrapper JAR before the standard `./gradlew` commands can be relied on from a clean checkout. Do not substitute an arbitrary system Gradle version. Once the wrapper is present, use:

```bash
./gradlew testDebugUnitTest
./gradlew assembleDebug
```

Expected debug APK path:

```text
app/build/outputs/apk/debug/app-debug.apk
```

## Install an APK

Only install APKs from a release or build artifact whose repository, source commit, build result, and SHA-256 have been checked. See [Installation guide](docs/INSTALLATION.md). A debug APK is for testing and is not a production release.

## Security and privacy

- Never commit API keys, signing keys, passwords, service-account files, or personal access tokens.
- Do not put secrets in source code, BuildConfig, logs, screenshots, or issue reports.
- Optional network/API features must disclose what data is sent, require appropriate user action/consent, and explain provider charges where applicable.
- Keep local-only functionality distinct from network-dependent functionality.
- Report suspected vulnerabilities privately using [SECURITY.md](SECURITY.md), not a public issue.

## Contributing

Read [CONTRIBUTING.md](CONTRIBUTING.md) before opening a pull request. Include the exact tested commit SHA, commands, test results, and limitations. Do not claim a feature is complete without reproducible evidence.

## License

This project is intended to be released under the Apache License 2.0. See [LICENSE](LICENSE) for the license text. The license applies only to material that the project contributors are authorized to license; third-party libraries, fonts, artwork, music, trademarks, and other assets may have separate terms. Do not assume that the RZ Studio name or logo is licensed for reuse.

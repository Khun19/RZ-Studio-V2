# RZ Studio V2

RZ Studio V2 is an Android music, karaoke, and vocal-recording studio. Its intended operating model is **Hybrid Cloud AI + on-device processing**: cloud-backed AI features are optional, while core audio recording, playback, mixing, and supported local analysis remain available without a cloud connection.

## Operating modes

- **Auto** — use the saved Gemini API key when configured; otherwise use Firebase AI Logic. If the cloud operation fails, switch to the supported on-device fallback.
- **Cloud AI** — use the saved Gemini API key when present, otherwise Firebase AI Logic. Requires network access, valid provider configuration, and task-level user consent; cloud failures are shown rather than silently switching modes.
- **Local Only** — do not send AI-task content to a cloud provider; use available on-device processing and local features.

Cloud AI availability depends on provider configuration and implementation status. The current source includes Firebase AI Logic integration and on-device fallback methods. A user-managed Gemini API-key settings flow is a separate capability and must not be considered available until it is implemented and tested.

## Main product capabilities

The project is designed around:

- Music playback and vocal recording.
- Separate backing-track and vocal-track handling, with mixing/export workflows under development.
- On-device audio processing and vocal-analysis components.
- Lyrics display and local lyric handling.
- Optional cloud-assisted lyric verification, cover-arrangement suggestions, vocal diagnostics, and coaching where configured.
- Explicit consent before cloud AI operations.

Feature availability and completion must be verified against the implementation and test evidence. Do not treat planned or experimental features as complete.

## Technology

- Platform: Android
- Language: Kotlin
- UI: Jetpack Compose
- Minimum Android version: Android 12 (API 31)
- Target Android version: API 36
- Gradle Wrapper: 9.3.1
- Java toolchain: JDK 17

## Build locally

### Requirements

- JDK 17
- Android SDK Platform 36.1
- Android SDK Build-Tools 36.0.0
- Android SDK Platform-Tools

### Build a debug APK

From the repository root:

```bash
./gradlew assembleDebug
```

The debug APK is generated at:

```text
app/build/outputs/apk/debug/app-debug.apk
```

### Run unit tests

```bash
./gradlew testDebugUnitTest
```

### Run Android instrumentation tests

Connect an Android device or start an emulator:

```bash
./gradlew connectedDebugAndroidTest
```

## Build with GitHub Actions

The repository includes Android build and test workflows. Check the **Actions** tab for the exact commit SHA, job conclusions, APK artifact, and build evidence. A passing emulator run does not replace physical-device validation.

## Cloud AI configuration and security

- The current source includes Firebase AI Logic integration; Firebase project configuration and App Check requirements depend on the selected Firebase setup.
- Do not commit API keys, Firebase service-account credentials, signing keys, passwords, or debug tokens.
- The AI Settings screen supports adding, testing, replacing, and removing a user-managed Gemini API key. The key is encrypted with an Android Keystore AES-GCM key; AI cloud operations use this configured Gemini API when present, otherwise they use the existing Firebase AI Logic integration.
- Never assume an API key is protected merely because it is stored in app preferences or BuildConfig. A key used by a client app can still be extracted from a compromised runtime; a controlled backend is recommended for production-grade secret protection.
- Cloud requests remain behind explicit task-level consent, disclose network/data use and possible provider charges, and provide a Local Only mode that bypasses cloud AI operations.
- Local fallback behavior must be clearly distinguished from cloud-generated results.

## Development status

This project is under active development. Mark a feature complete only when the implementation, relevant automated tests, and runtime evidence support that claim. Keep verified, user-reported, planned, and experimental results clearly separated.

## Versioning and signing

Use the Gradle Wrapper included in this repository. Release signing credentials must be supplied through a secure build environment and must never be committed to source control.

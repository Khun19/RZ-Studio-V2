# RZ Studio V2

RZ Studio V2 is an Android music and vocal-recording application project. The repository contains the Android app source code and its build and test workflows.

## Project setup

- Platform: Android
- Language: Kotlin
- UI: Jetpack Compose
- Minimum Android version: Android 12 (API 31)
- Target Android version: API 36
- Gradle Wrapper: 9.3.1

## Build locally

### Requirements

- Android Studio with Android SDK support
- JDK 17
- Android SDK Platform 36.1
- Android SDK Build-Tools 36.0.0
- Android SDK Platform-Tools

### Build a debug APK

From the repository root, run:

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

Connect an Android device or start an emulator, then run:

```bash
./gradlew connectedDebugAndroidTest
```

## Build with GitHub Actions

The repository includes an Android build workflow that runs project checks, builds the debug APK, and publishes build evidence and artifacts. Check the **Actions** tab for the latest run and its results.

## Development status

Features and test coverage are under active development. Treat a feature as complete only when its implementation and relevant test evidence are available. Emulator results do not replace physical-device validation.

## Version and signing

Use the Gradle Wrapper included in this repository. Do not commit private signing keys, passwords, API tokens, or other secrets. Release signing credentials should be supplied through a secure build environment.

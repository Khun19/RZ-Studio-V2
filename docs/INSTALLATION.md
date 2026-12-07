# APK Installation Guide

## Release availability

This repository is under development. Do not assume a stable production APK is available. Use a GitHub Release only when the owner has published one and its notes identify the tested source commit.

## Verify before installing

1. Open the repository's **Actions** tab or **Releases** page.
2. Confirm the repository is `Khun19/RZ-Studio-V2`.
3. Check that the workflow completed successfully for the stated source commit SHA.
4. Download the APK and its SHA-256 evidence file when provided.
5. Calculate the APK hash on your device or trusted computer and compare it with the published value.
6. Do not install an artifact if its source SHA, build result, or hash cannot be verified.

## Android installation

1. Download the APK from the verified release or workflow artifact.
2. Open the downloaded APK using Android's file manager.
3. If Android asks, allow installation from that specific source in system settings.
4. Review the app name and requested permissions before installing.
5. If Android reports that the package cannot be installed, stop and report the exact error rather than downloading an APK from an unrelated site.

## Debug APK warning

GitHub Actions debug APK artifacts are intended for testing. They may expire and may be signed with temporary debug credentials. They are not equivalent to a production-signed release.

## Report an installation problem

Open a GitHub issue and include Android version/API level, device model, APK source commit SHA, APK SHA-256, and the exact error message. Do not attach private files or credentials.

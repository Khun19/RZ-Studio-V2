# YouTube Playback and Simultaneous Recording — Engineering Plan

Status: **Investigation / implementation gate**  
Related issue: [#6](https://github.com/Khun19/RZ-Studio-V2/issues/6)  
Depends on recording UX in PR #5. This branch is based on the exact PR #5 head and must remain stacked until PR #5 is accepted.

## User-approved outcome

The requested experience is **B: play a YouTube music video while recording the user's voice and, where Android and the playback source explicitly permit it, capture the backing audio too**.

The app must not mislabel a microphone recording as a separate instrumental track.

## Current repository facts (PR #5 head)

- `LowLatencyAudioEngine` uses Android `MediaPlayer` for backing playback and `AudioRecord` for microphone capture.
- These are independent paths. The current recorder writes microphone PCM to WAV; it does not capture the `MediaPlayer` output as a second track.
- `loadPermittedOnlineLink()` passes a URI to `MediaPlayer`; it is not a YouTube player integration and cannot be assumed to play YouTube watch URLs.
- The manifest already declares `INTERNET` and `RECORD_AUDIO`.
- A microphone foreground service exists, but its behavior during external-app handoff must be verified before relying on it.
- PR #5 is open and draft. Do not merge it as part of this work.

## YouTube integration boundary

1. Use supported YouTube surfaces only. Do not scrape YouTube pages, resolve undocumented media URLs, download YouTube audio, or bypass playback restrictions.
2. Playback discovery may initially hand the user to the official YouTube app or website using a normal search URL. Returning to RZ Studio must not imply that the YouTube stream is available inside the app.
3. Embedded playback can be considered separately using an official supported player surface and a valid video ID. Do not pass a YouTube watch URL to Android `MediaPlayer` and call that integration.
4. YouTube Data API search requires an authorized API key and quota. Never commit a private key or embed a shared secret in the APK. Until secure key provisioning is designed, use official external search handoff.

## Audio capture feasibility

- Android playback capture requires API 29+, user-approved MediaProjection consent, and playback from a source that allows capture.
- The source app can disallow capture. If YouTube playback is not capturable on the target device/source, do not attempt workarounds.
- Capture permission is separate from microphone permission. Both must be explicit and revocable.
- If capture is denied or unsupported, provide honest fallbacks:
  - **Vocal only:** record the microphone while the user listens through headphones.
  - **Acoustic mix:** record the microphone while backing plays through the phone speaker; the backing may bleed into the mic and is not a clean isolated backing track.
- Only label an output **Vocal + Backing (separate tracks)** after verifying both streams were actually captured and stored independently.

## Required architecture before implementation

1. Model recording provenance explicitly: `MIC_ONLY`, `ACOUSTIC_MIX`, `SYSTEM_PLAYBACK_CAPTURE`, or `SEPARATE_TRACKS`.
2. Keep microphone capture and optional playback capture as independent sources with independent start/stop/error states.
3. Request MediaProjection consent only when the user selects supported playback capture. Never prompt silently.
4. Handle consent denial, capture-policy rejection, network loss, playback interruption, route changes, and recording-service termination.
5. Store source metadata with every take: source type, capture mode, timestamps, sample rate, channel count, and whether backing capture was confirmed.
6. Keep local-file recording functional when offline.

## Acceptance gates

### Automated / CI
- Unit tests for provenance labels and fallback state transitions.
- Tests that capture denial never reports backing audio present.
- Tests that a mic-only WAV is never labeled as a separate backing track.
- Exact-head CI and artifact provenance for each implementation PR.
- The Android build workflow's `pull_request.branches` filter must include the target feature branch for stacked PRs, so this PR receives exact-head CI instead of being silently skipped.

### Physical device — Redmi M2007J22C, Android 12 / API 31
- Verify official YouTube handoff and return-to-app behavior.
- Verify whether microphone foreground recording survives playback handoff and screen-off.
- Test speaker, wired headset (if available), and Bluetooth routes.
- Test MediaProjection consent accepted/denied and source capture allowed/blocked.
- Inspect resulting audio files, not just UI state; confirm actual backing content before claiming capture.
- Compare clipping, latency, echo, and noise. No Telegram-quality parity claim without A/B evidence.

## Release decision

Do not declare YouTube simultaneous backing capture implemented until the physical API 31 test proves the source audio is present and its provenance is verified. If YouTube blocks capture, ship only the supported fallback and disclose the limitation in the UI.

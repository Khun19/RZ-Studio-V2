# Automatic Music Production Engine

Status: **Architecture approved; implementation not yet complete or verified.**

This document defines the production path for RZ Studio V2. It is deliberately separate from the existing recording and backing-mixdown work.

## 1. Current implementation audit

The current code already exposes an Auto Mix & Master action, but it is not yet a complete automatic music-production engine:

- `StudioViewModel.runAiAutoMixAndMaster()` assigns fixed vocal/instrumental gain values rather than deriving them from measured audio.
- `AiCoverAndMixEngine.processPcmWavFile()` reads and processes one WAV source. The current call path passes `latestRecordedWavFile`, which is the dry vocal source; it does not combine the selected backing track in that render.
- The existing DSP path contains a simple threshold gate, peak-based gain, a one-pole clarity adjustment, basic compression, delayed feedback, and a tanh soft limiter. These are useful prototype effects, not a complete EQ/compressor/reverb/mastering chain.
- The existing WAV reader assumes a 44-byte PCM header and reads the remainder as 16-bit samples. It is not yet a general WAV parser.
- The current preview can synthesize a demo chord when no vocal take exists. That demo must never be treated as a real user production result.

Therefore, current UI flags such as `autoMixApplied` and `autoMasterApplied` must not be interpreted as proof of a measured mix or mastered output.

## 2. Product outcome

A user imports a permitted song, records a vocal take, and selects **AUTO PRODUCE**. Studio analyzes the vocal and backing independently, creates a balanced preview, allows A/B listening and manual adjustment, and exports a new final file.

The workflow must preserve:
- Original backing source.
- Dry vocal source used for later AI processing.
- A separate produced preview.
- A separate final export after user approval.

No destructive processing of the dry vocal or imported backing is allowed.

## 3. Target pipeline

1. **Input validation** — verify source existence, readable URI permissions, supported codec, duration, sample rate, channel count, and PCM format.
2. **Decode** — decode backing audio to PCM with MediaExtractor/MediaCodec; read the app's recorded PCM WAV through a validated WAV reader.
3. **Audio analysis** — measure per-source peak, RMS, silence/noise floor, clipping ratio, DC offset, and duration. Preserve analysis metadata and fail safely when measurements are invalid.
4. **Alignment** — align vocal to the backing timeline using the recorded start offset and explicit pause/resume segment metadata. Do not infer alignment from a UI playback ticker alone.
5. **Mix planning** — derive conservative vocal and backing gains from measured levels; keep user overrides available. Do not use fixed gains as if they were AI analysis.
6. **Vocal processing** — apply bounded high-pass filtering, configurable EQ, downward compression, optional de-essing/noise reduction, and restrained ambience. Bypass any processor that cannot safely handle the input.
7. **Backing processing** — apply conservative tonal shaping and vocal-keyed ducking. Do not apply aggressive processing to the backing by default.
8. **Mix bus** — combine the aligned sources with headroom. Avoid hard clipping; report any limiting applied.
9. **Master bus** — measure output loudness and true/sample peak; apply a bounded loudness adjustment and peak protection. Until a standards-based loudness/true-peak meter exists, label the stage "Auto Level & Peak Protection", not professional mastering.
10. **Preview** — render a new file, expose A/B comparison, and allow the user to audition before saving.
11. **Export** — save a separate final WAV/AAC file with truthful sample-rate/bit-depth metadata and a production report.

## 4. Architecture boundaries

- `RecordingEngine`: capture dry microphone PCM only.
- `BackingTrackSource`: resolve imported file/URI and decode backing PCM.
- `AudioAnalysisEngine`: calculate measurable source and output statistics.
- `AutoMixPlanner`: convert measurements plus user preferences into a bounded, inspectable processing plan.
- `VocalProcessor`: process vocal only.
- `BackingProcessor`: process backing only.
- `MixRenderer`: align and combine sources into a new output.
- `MasteringProcessor`: output loudness/peak stage, with honest capability labels.
- `ProductionSession`: track source IDs, offsets, settings, processing status, output path, and analysis evidence.

The production engine must not depend on UI classes. UI/ViewModel orchestrates the workflow and displays progress/errors.

## 5. Device and memory requirements

- Android 12 / API 31 is the minimum supported runtime.
- Prefer offline/on-device processing; no cloud request is required for this pipeline.
- Process long audio in bounded PCM chunks. Do not load multiple full-length decoded tracks into memory on low-RAM phones.
- Decode and DSP on Dispatchers.IO or a dedicated worker; never run the pipeline on the UI thread.
- Support cancellation and clean resource release on every success, failure, and cancellation path.
- Keep a conservative quality profile for thermally constrained devices; do not claim 24-bit/48 kHz unless the source and processing path genuinely support it.

## 6. Presets

- **Natural** — restrained EQ, light compression, minimal ambience, conservative backing ducking.
- **Studio** — clearer vocal presence, controlled compression, moderate ambience, measured loudness target.
- **Live** — low-latency-oriented processing choices and restrained ambience; offline render remains distinct from live monitoring.
- **Custom** — user-adjustable controls with safe bounds.

Presets are starting points. The final processing plan must still be bounded by measured input levels and device capability.

## 7. Required tests and acceptance gates

### Unit tests
- WAV header/format validation, truncated input, invalid sample rate, empty data.
- RMS/peak/noise-floor calculations against synthetic PCM.
- Gain planner bounds and deterministic output.
- Compressor attack/release behavior and limiter ceiling.
- EQ frequency response using synthetic sine waves.
- Silence, clipping, DC offset, and near-silence inputs.
- Alignment offsets, unequal source durations, and missing backing source.
- Chunk-boundary continuity and cancellation cleanup.

### Android/runtime tests
- Decode imported MP3, AAC/M4A, and WAV through MediaExtractor/MediaCodec.
- Validate content-URI access and revoked permission failure.
- Verify codec/extractor release on exceptions and coroutine cancellation.
- Render a full-length test track without excessive memory growth.
- Verify output WAV duration, sample rate, channel count, peak, and non-empty audio.

### Device acceptance
- API 31 emulator and a newer API emulator.
- Redmi M2007J22C physical-device run for runtime, memory, thermal, and playback checks.
- Listen to dry vocal, backing, and produced output independently.
- Compare A/B and verify dry vocal and original backing remain unchanged.

A passing Gradle build is not proof of audio correctness. Unit tests, codec/runtime tests, and physical-device acceptance are separate gates.

## 8. AP-2 implementation notes

The first DSP foundation is implemented in `AutoDspProcessor` as a pure Kotlin offline processor for PCM16 mono/stereo buffers:

- RBJ-style second-order high-pass biquad.
- Parametric peaking EQ with bounded frequency, Q, and gain.
- Per-channel envelope compressor with bounded threshold, ratio, attack, and release.
- Final hard peak ceiling as a safety limiter.
- Input buffers are not mutated; output length and interleaved channel layout are preserved.

The limiter is deliberately a final safety ceiling, not a substitute for look-ahead limiting or true-peak control. The compressor is a basic feed-forward prototype; no side-chain, de-esser, or automatic parameter selection is claimed. The DSP chain is not yet wired into the app's AUTO PRODUCE UI.

AP-2 test coverage has been added for low-frequency attenuation, EQ response change, peak ceiling, stereo frame layout, input immutability, and invalid settings. The AP-1 baseline CI passed, but AP-2 still requires a fresh exact-head CI run before it can be accepted.

## 9. AP-3 implementation notes

The first two-source renderer is implemented in `AutoProductionMixRenderer`:

- Reads validated PCM16 mono/stereo WAV files and downmixes them to mono.
- Resamples the decoded backing source to the vocal sample rate.
- Measures vocal and backing RMS independently and derives bounded gain values (vocal target -20 dBFS; backing target -28 dBFS).
- Applies the existing bounded DSP chain independently to vocal and backing before summing.
- Applies a lightweight high-frequency de-esser to the vocal path, a short two-delay room reverb, and a final -1 dBFS sample-peak ceiling.
- Aligns backing using the recorded backing offset and writes a separate preview WAV.
- Leaves original vocal and backing files unchanged.

The existing ViewModel action `runAiAutoMixAndMaster()` now invokes the two-source renderer, reports a real preview only when both sources decode successfully, and updates the existing preview state so the current mandatory-preview/save flow can be reused. The first recording segment now captures the backing playback position at recording start. Existing manual gain sliders are treated as trims layered over the measured auto-gain plan. Changing a trim invalidates the old preview; playback and final export now require a fresh production preview instead of silently falling back to the old vocal-only preview renderer.

The backing decoder is exposed as a standalone WAV export path for the production renderer. Its MediaCodec cleanup path now attempts to stop/release the decoder and release the extractor on decode failures.

### AP-3 limitations

- This implementation currently reads decoded sources into memory and is not yet a streaming/chunked renderer. Long-form audio and low-RAM behavior require explicit stress tests and likely a streaming follow-up.
- The de-esser and room reverb are conservative first-pass DSP implementations; listening tests and parameter tuning are still required.
- The current renderer outputs mono PCM16. Stereo preservation/spatial processing is not implemented.
- The -1 dBFS stage is sample-peak protection, not true-peak limiting or standards-based loudness mastering. Therefore `autoMasterApplied` remains false.
- The existing UI action callback is connected to the new renderer and the visible action/section labels now say AUTO PRODUCE. UI layout and accessibility testing remain.
- Fresh CI for the latest AP-3 head, codec/runtime tests, API31/API35 tests, and Redmi physical-device listening/thermal checks remain required.

## 10. Delivery sequence

- **AP-0 — Baseline audit:** document the existing prototype and preserve PR #13's recording work.
- **AP-1 — Audio analysis + WAV validation:** implement pure, testable measurement and robust input validation.
- **AP-2 — DSP primitives:** implement and test EQ, compressor, noise gate/expander, ambience, and limiter as isolated processors.
- **AP-3 — Two-source mix renderer:** align dry vocal and backing, process them independently, and render a separate preview.
- **AP-4 — Auto mix planner:** derive bounded settings from measurements; add Natural/Studio/Live presets and manual overrides.
- **AP-5 — UI integration:** replace misleading fixed-value Auto Mix behavior with progress, preview, A/B, and explicit error states.
- **AP-6 — Mastering/export validation:** add loudness/peak measurement and truthful export evidence.
- **AP-7 — Emulator and physical-device acceptance.**

No phase is complete until its tests and evidence are recorded. Do not merge based on a build-only PASS.

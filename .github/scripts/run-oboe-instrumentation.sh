#!/usr/bin/env bash
set -uo pipefail

# Run tests and collect evidence in this process so the exit code cannot be lost
# between workflow shell steps. Evidence collection must never mask test status.
: "${API_LEVEL:?API_LEVEL must be set by GitHub Actions}"
: "${SOURCE_SHA:?SOURCE_SHA must be set by GitHub Actions}"

mkdir -p audio-evidence
TEST_EXIT=0
if ./gradlew connectedDebugAndroidTest --stacktrace; then
  TEST_EXIT=0
else
  TEST_EXIT=$?
fi

# Capture host-side emulator diagnostics. These commands are best-effort because
# a crashed/offline emulator must still leave a valid NOT_PASS summary artifact.
if command -v adb >/dev/null 2>&1; then
  adb logcat -d -v threadtime > "audio-evidence/api-${API_LEVEL}-logcat.txt" 2>&1 || true
  adb logcat -d -v threadtime -s AudioEngineNativeSmokeTest:I RZAudioEngine:V > "audio-evidence/api-${API_LEVEL}-audio-logcat.txt" 2>&1 || true
  adb shell dumpsys media.audio_flinger > "audio-evidence/api-${API_LEVEL}-audio-flinger.txt" 2>&1 || true
  adb shell getprop > "audio-evidence/api-${API_LEVEL}-device-properties.txt" 2>&1 || true
else
  printf 'adb unavailable; emulator diagnostics not collected.\n' > "audio-evidence/api-${API_LEVEL}-diagnostics-unavailable.txt"
fi

if [ "$TEST_EXIT" -eq 0 ]; then
  TEST_STATUS="PASS"
else
  TEST_STATUS="FAIL"
fi

printf '{"api_level":%s,"status":"%s","instrumentation_exit":%s,"source_sha":"%s"}\n' \
  "$API_LEVEL" "$TEST_STATUS" "$TEST_EXIT" "$SOURCE_SHA" \
  > "audio-evidence/api-${API_LEVEL}-summary.json"

exit "$TEST_EXIT"

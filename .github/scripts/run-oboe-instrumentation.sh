#!/usr/bin/env bash

# Keep test execution, exit-code capture, and evidence collection in one shell.
set +e
: "${API_LEVEL:?API_LEVEL must be set by the CI matrix}"
: "${GITHUB_SHA:?GITHUB_SHA must be set by GitHub Actions}"

mkdir -p audio-evidence
./gradlew connectedDebugAndroidTest --stacktrace
TEST_EXIT=$?

adb logcat -d -v threadtime > "audio-evidence/api-${API_LEVEL}-logcat.txt" 2>&1 || true
adb logcat -d -v threadtime -s AudioEngineNativeSmokeTest:I RZAudioEngine:V > "audio-evidence/api-${API_LEVEL}-audio-logcat.txt" 2>&1 || true
adb shell dumpsys media.audio_flinger > "audio-evidence/api-${API_LEVEL}-audio-flinger.txt" 2>&1 || true
adb shell getprop > "audio-evidence/api-${API_LEVEL}-device-properties.txt" 2>&1 || true

if [ "$TEST_EXIT" -eq 0 ]; then
  TEST_STATUS="PASS"
else
  TEST_STATUS="FAIL"
fi
printf '{"api_level":%s,"status":"%s","instrumentation_exit":%s,"source_sha":"%s"}\n' "$API_LEVEL" "$TEST_STATUS" "$TEST_EXIT" "$GITHUB_SHA" > "audio-evidence/api-${API_LEVEL}-summary.json"
exit "$TEST_EXIT"

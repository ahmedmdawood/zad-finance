#!/bin/bash
# Installs the app and its instrumented test APK on a booted emulator and runs the
# whole device suite.
#
# Gradle is deliberately not called here: the emulator action runs every line of
# the workflow script in a fresh shell, and plugin resolution inside it kept
# failing. The APKs are built by the build job and downloaded before this runs.
set -u
api="${1:-unknown}"
out="app/build/test-evidence/device-$api"
mkdir -p "$out"

app_apk=$(ls app/build/outputs/apk/debug/*.apk 2>/dev/null | head -1)
test_apk=$(ls app/build/outputs/apk/androidTest/debug/*.apk 2>/dev/null | head -1)
{
  echo "api: $api"
  echo "app apk: $app_apk"
  echo "test apk: $test_apk"
} | tee "$out/instrument.txt"
if [ -z "$app_apk" ] || [ -z "$test_apk" ]; then
  echo "missing APKs" | tee -a "$out/instrument.txt"
  exit 1
fi

adb install -r "$app_apk" || exit 1
adb install -r "$test_apk" || exit 1
adb shell am instrument -w -r dev.ahmeddawood.zadfinance.test/androidx.test.runner.AndroidJUnitRunner | tee -a "$out/instrument.txt"
adb pull /sdcard/Android/data/dev.ahmeddawood.zadfinance/files/test-evidence/. "$out/files/" >/dev/null 2>&1 || true

if grep -q "INSTRUMENTATION_FAILED" "$out/instrument.txt"; then
  echo "instrumentation failed to start"
  exit 1
fi
if grep -q "FAILURES!!!" "$out/instrument.txt"; then
  echo "device tests failed"
  exit 1
fi
if grep -q "OK (" "$out/instrument.txt"; then
  echo "device tests passed"
  exit 0
fi
echo "could not read a result from the instrumentation output"
exit 1

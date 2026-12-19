#!/bin/bash
# Installs the R8-minified release build and runs only the smoke suite, which
# touches the app through text, resource ids, manifest names and the SQLite file -
# never through Kotlin class or method names, so obfuscation cannot break it.
set -u
api="${1:-unknown}"
out="app/build/test-evidence/release-smoke-$api"
mkdir -p "$out"

app_apk=$(ls app/build/outputs/apk/release/*.apk 2>/dev/null | head -1)
test_apk=$(ls app/build/outputs/apk/androidTest/release/*.apk 2>/dev/null | head -1)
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
adb shell am instrument -w -r -e class com.ahmed.zad.ReleaseSmokeTest \
  dev.ahmeddawood.zadfinance.test/androidx.test.runner.AndroidJUnitRunner | tee -a "$out/instrument.txt"

if grep -q "INSTRUMENTATION_FAILED" "$out/instrument.txt"; then
  echo "instrumentation failed to start"
  exit 1
fi
if grep -q "FAILURES!!!" "$out/instrument.txt"; then
  echo "release smoke failed"
  exit 1
fi
if grep -q "OK (" "$out/instrument.txt"; then
  echo "release smoke passed"
  exit 0
fi
echo "could not read a result from the instrumentation output"
exit 1

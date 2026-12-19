#!/bin/bash
# Cold-start comparison for the ZAD release build, run on a booted emulator.
#
# The emulator action runs the workflow `script:` one line at a time, each in a
# fresh shell, so this lives in a file instead of inline.
#
# $1 = path to the pre-R8 APK, $2 = path to the minified APK, $3 = output file
set -u
before_apk="${1:-/tmp/zad-before/app/build/outputs/apk/release/app-release.apk}"
after_apk="${2:-app/build/outputs/apk/release/app-release.apk}"
out="${3:-app/build/test-evidence/startup.txt}"
pkg=dev.ahmeddawood.zadfinance
activity=$pkg/com.ahmed.zad.MainActivity

mkdir -p "$(dirname "$out")"
: > "$out"

measure() {
    local label="$1" apk="$2"
    adb uninstall "$pkg" >/dev/null 2>&1 || true
    adb install -r "$apk" || { echo "$label: install failed" >> "$out"; return 0; }
    for i in 1 2 3; do
        adb shell am force-stop "$pkg"
        sleep 2
        echo "== $label run $i" >> "$out"
        adb shell am start -W -n "$activity" >> "$out" 2>&1 || true
        sleep 2
    done
}

measure "before-R8 (v2.0.10)" "$before_apk"
measure "after-R8 (phase 1)" "$after_apk"
cat "$out"

#!/bin/bash
# Generate the baseline profiles of both apps on the emulators and write them to
# code/<app>/src/main/generated/baselineProfiles (the baseline profile plan,
# docs/developer/RUN_GUIDE.md → Releasing → Baseline profiles). Commit the result.
# Usage: scripts/generate-baseline-profiles.sh [tv|mobile]
#
# The TV app runs on the emulator with the Android TV (leanback) feature, the phone app on an
# emulator without it. Only "emulator-*" serials that report ro.kernel.qemu=1 are used: never a
# Shield, a TV or a phone.
#
# Each emulator must have the app installed (a debug or localRelease build) with a source and a
# profile: the journeys need them. The generation installs the nonMinifiedLocalRelease build over
# it (signed with the debug key, so the app's data stays) and leaves it installed, with the
# journeys' test APK (org.njarasoa.fijerena.<app>.baselineprofile). AGP's connected test run
# otherwise uninstalls the app at the end, which deletes its data: leaveApksInstalledAfterRun
# stops that. Emulators below API 34 are refused (see below).
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT_DIR"

if [ $# -gt 0 ]; then
    APPS=("$1")
else
    APPS=(tv mobile)
fi
for app in "${APPS[@]}"; do
    case "$app" in
        tv | mobile) ;;
        *)
            echo "Usage: $0 [tv|mobile]" >&2
            exit 2
            ;;
    esac
done

is_emulator() {
    [[ "$1" == emulator-* ]] && [ "$(adb -s "$1" shell getprop ro.kernel.qemu 2>/dev/null | tr -d '\r')" = "1" ]
}

is_tv() {
    adb -s "$1" shell pm has-feature android.software.leanback 2>/dev/null | grep -q true
}

# The emulator for an app: the first leanback emulator for tv, the first other emulator for mobile.
find_emulator() {
    local app="$1" candidate
    for candidate in $(adb devices | awk '$2=="device" && $1 ~ /^emulator-/ {print $1}'); do
        is_emulator "$candidate" || continue
        if [ "$app" = tv ] && is_tv "$candidate"; then
            echo "$candidate"
            return
        fi
        if [ "$app" = mobile ] && ! is_tv "$candidate"; then
            echo "$candidate"
            return
        fi
    done
}

for app in "${APPS[@]}"; do
    if [ "$app" = tv ]; then
        PKG=org.njarasoa.fijerena
    else
        PKG=org.njarasoa.fijerena.mobile
    fi

    SERIAL="$(find_emulator "$app")"
    if [ -z "$SERIAL" ]; then
        echo "No running $app emulator found. Start one first." >&2
        exit 1
    fi
    # A second check, so a change above can never let a real device through.
    if ! is_emulator "$SERIAL"; then
        echo "Refusing $SERIAL: it is not an emulator." >&2
        exit 1
    fi
    # Below API 34 Macrobenchmark resets the app's compiled code by an uninstall and an install,
    # which deletes the app's data.
    SDK="$(adb -s "$SERIAL" shell getprop ro.build.version.sdk | tr -d '\r')"
    if [ "$SDK" -lt 34 ]; then
        echo "Refusing $SERIAL: API $SDK. The generation needs API 34 or higher, or it deletes the app's data." >&2
        exit 1
    fi
    if ! adb -s "$SERIAL" shell pm path "$PKG" >/dev/null 2>&1; then
        echo "$PKG is not installed on $SERIAL. Install it and add a source first (scripts/deploy-*-emulator.sh)." >&2
        exit 1
    fi

    echo "== $app on $SERIAL"
    # ANDROID_SERIAL: AGP runs the tests on this device only. allowConnectedTest: the root build
    # refuses connected test tasks without it (code/build.gradle.kts).
    STAMP="$(mktemp)"
    ANDROID_SERIAL="$SERIAL" code/gradlew -p code ":$app:generateBaselineProfile" \
        -PallowConnectedTest=true \
        -Pandroid.injected.androidTest.leaveApksInstalledAfterRun=true \
        -Pandroid.testInstrumentationRunnerArguments.androidx.benchmark.enabledRules=BaselineProfile
    # The task can end "successful" with no profile (an install that failed, a journey that
    # found nothing): stop when this run did not write the profile.
    PROFILE="code/$app/src/main/generated/baselineProfiles/baseline-prof.txt"
    WRITTEN="$(find "$PROFILE" -newer "$STAMP" 2>/dev/null | wc -l)"
    rm -f "$STAMP"
    if [ ! -s "$PROFILE" ] || [ "$WRITTEN" -eq 0 ]; then
        echo "No new baseline profile for $app ($PROFILE). Read the Gradle output above." >&2
        exit 1
    fi
done

git status --short -- '*/src/main/generated/baselineProfiles'

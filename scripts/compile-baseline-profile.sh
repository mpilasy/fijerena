#!/bin/bash
# Compile a just-installed release or localRelease build with its baseline profile, so its first
# launch runs compiled code (docs/plans/20261129_baseline-profile-plan.md).
# Usage: scripts/compile-baseline-profile.sh <serial> <package> <variant>
#
# `adb install` only verifies the app: Android compiles it with the profile later, in idle
# maintenance (usually at night). This writes the profile now through the app's ProfileInstaller
# (the broadcast Macrobenchmark uses) and compiles with it (5 s on a Shield). A debug build is
# skipped: Android does not use a profile for a debuggable app. A failure is reported and does not
# fail the deploy: the app then gets compiled in idle maintenance, as before.
set -uo pipefail

SERIAL="$1"
PKG="$2"
VARIANT="$3"

if [ "$VARIANT" = debug ]; then
    exit 0
fi

RESULT="$(adb -s "$SERIAL" shell am broadcast -a androidx.profileinstaller.action.INSTALL_PROFILE \
    -n "$PKG/androidx.profileinstaller.ProfileInstallReceiver" </dev/null 2>&1 | tr -d '\r')"
# ProfileInstaller's result 1: the profile was written.
if [[ "$RESULT" != *"result=1"* ]]; then
    echo "Baseline profile not written on $SERIAL ($RESULT); the app is compiled later, in idle maintenance."
    exit 0
fi
if adb -s "$SERIAL" shell cmd package compile -f -m speed-profile "$PKG" </dev/null | grep -q Success; then
    echo "Compiled with the baseline profile on $SERIAL."
else
    echo "Compile with the baseline profile failed on $SERIAL; the app is compiled later, in idle maintenance."
fi

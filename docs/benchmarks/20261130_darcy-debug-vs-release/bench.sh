#!/bin/bash
# Usage: bench.sh <serial>. 3 debug walks, switch the TV to localRelease, 3 release walks, switch it back to debug.
S="$(cd "$(dirname "$0")" && pwd)"
D=${1:?serial}
cd "$S/../../.."
ver() { adb -s $D shell dumpsys package org.njarasoa.fijerena </dev/null | grep -m1 -E "pkgFlags" | grep -q DEBUGGABLE && echo debug || echo release; }
echo "start $(date +%T) build=$(ver)"
for i in 1 2 3; do rm -f $S/walk_debug_${i}_snaps.txt; timeout 900 $S/walk.sh $D debug_$i >/dev/null 2>&1 || echo "debug_$i failed: $(tail -1 $S/walk_debug_$i.txt)"; done
echo "deploy release $(date +%T)"
GRADLE_OPTS="-Dorg.gradle.workers.max=2" scripts/deploy-tv-ip.sh --release $D </dev/null 2>&1 | tail -3
echo "build=$(ver) $(adb -s $D shell dumpsys package dexopt </dev/null | grep -A3 '^  \[org.njarasoa.fijerena\]' | grep -m1 -o '\[status=[^]]*\]')"
for i in 1 2 3; do rm -f $S/walk_release_${i}_snaps.txt; timeout 900 $S/walk.sh $D release_$i >/dev/null 2>&1 || echo "release_$i failed: $(tail -1 $S/walk_release_$i.txt)"; done
echo "deploy debug back $(date +%T)"
GRADLE_OPTS="-Dorg.gradle.workers.max=2" scripts/deploy-tv-ip.sh $D </dev/null 2>&1 | tail -3
echo "end $(date +%T) build=$(ver)"

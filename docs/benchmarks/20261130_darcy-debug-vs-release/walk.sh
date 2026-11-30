#!/bin/bash
# Timed walk on a TV. Usage: walk.sh <serial> <label>   (prints one line per step, writes walk_<label>.txt here)
# Each step: reset frame stats, send the step's keys, wait, read gfxinfo.
# Columns: step frames janky% p90 p95 p99 worst_ms stall_ms (stall = sum of frame time above 50 ms buckets)
D=${1:?serial}
PKG=org.njarasoa.fijerena
L=${2:?label}
S="$(cd "$(dirname "$0")" && pwd)"
OUT=$S/walk_$L.txt
k() { for x in "$@"; do adb -s $D shell input keyevent KEYCODE_$x </dev/null; sleep 0.7; done; }
del20() { adb -s $D shell 'for i in 1 2 3 4 5 6 7 8 9 10 11 12 13 14 15 16 17 18 19 20; do input keyevent KEYCODE_DEL; done' </dev/null; }
reset() { adb -s $D shell dumpsys gfxinfo $PKG reset </dev/null >/dev/null; }
read_gfx() {
  adb -s $D shell dumpsys gfxinfo $PKG </dev/null | python3 -I -c '
import sys,re
s=sys.stdin.read()
g=lambda p:(re.search(p,s) or [None,"?"])[1]
h=[(int(a),int(b)) for a,b in re.findall(r"(\d+)ms=(\d+)", s.split("HISTOGRAM:")[1].split("\n")[0])]
worst=max([a for a,b in h if b>0] or [0])
stall=sum(a*b for a,b in h if a>=50)
print(g(r"Total frames rendered: (\d+)"), g(r"Janky frames: \d+ \(([\d.]+)%\)"), g(r"90th percentile: (\d+)ms"), g(r"95th percentile: (\d+)ms"), g(r"99th percentile: (\d+)ms"), worst, stall)'
}
step() {
  local name=$1 wait=$2; shift 2; reset; "$@"; sleep "$wait"; echo "$name $(read_gfx)" | tee -a $OUT
  # A walk never plays: stop at once if a step started playback.
  if adb -s $D shell "dumpsys media_session | grep -A 8 'package=$PKG'" </dev/null 2>/dev/null | grep -q "state=PlaybackState {state=PLAYING"; then
    k BACK BACK; echo "ABORT: $name started playback" | tee -a $OUT; exit 1
  fi
  # What the screen shows, read after the measurement so it does not count.
  { echo "== $name"; $S/ui-dump.sh $D | grep -vE "rail_|android:id/content|'Home'|Switch profile|Browse|'Settings'|'Live TV'\)|'Films'\)|'TV Shows'\)|'Sports'\)|'Search'\)" | grep -A1 -m3 -E "^F|'[A-Za-z].{3,}'" | head -4; } >> $S/walk_${L}_snaps.txt
}
focus_text() { $S/ui-dump.sh $D | awk '/^F/{getline; print; exit}'; }
# Presses $1 until the focused item's text matches $2 (up to $3 presses); exits the walk if it never does.
move_until() { for _ in $(seq 0 "$3"); do focus_text | grep -qE "$2" && return 0; k "$1"; sleep 0.5; done; echo "never focused /$2/ (now: $(focus_text))" | tee -a $OUT; exit 1; }
focused() { $S/ui-dump.sh $D | awk '/^F/{print $3; exit}'; }
# Moves focus onto the rail item $1 (HOME, SEARCH, MOVIES, SPORTS...), checking focus; exits the walk if it cannot.
to_rail() {
  local want=rail_$1 f
  for _ in 1 2 3 4 5 6; do f=$(focused); [[ $f == rail_* ]] && break; k DPAD_LEFT; f=$(focused); [[ $f == rail_* ]] && break; k BACK; sleep 1; done
  for _ in $(seq 1 10); do f=$(focused); [ "$f" = "$want" ] && return 0
    case "$f" in rail_PROFILE) k DPAD_DOWN ;; rail_*) local o="PROFILE HOME SEARCH LIVE_TV MOVIES TV_SHOWS SPORTS"; local a=$(echo $o | tr ' ' '\n' | grep -n "^${f#rail_}$" | cut -d: -f1) b=$(echo $o | tr ' ' '\n' | grep -n "^$1$" | cut -d: -f1); if [ "$a" -lt "$b" ]; then k DPAD_DOWN; else k DPAD_UP; fi ;; *) echo "lost focus: $f" >&2; exit 1 ;; esac
  done
  echo "could not reach $want" >&2; exit 1
}

: > $OUT
adb -s $D shell input keyevent KEYCODE_WAKEUP </dev/null
adb -s $D shell am force-stop $PKG </dev/null; sleep 2
T=$(adb -s $D shell am start -W -n $PKG/.MainActivity </dev/null | awk '/TotalTime/{print $2}' | tr -d '\r')
sleep 6
echo "cold_start_ms $T" | tee -a $OUT
echo "0_picker $(read_gfx)" | tee -a $OUT
step 1_home 15 k DPAD_CENTER
to_rail MOVIES
step 2_films_section 8 k DPAD_CENTER
step 3_film_details_1 8 k DPAD_CENTER
k BACK; sleep 2; k DPAD_DOWN DPAD_DOWN DPAD_DOWN
step 4_film_details_2 8 k DPAD_CENTER
k BACK; sleep 2
to_rail SEARCH
k DPAD_CENTER; sleep 3; move_until DPAD_UP "'(Catalogue|People|Teams|Guide)'" 3; move_until DPAD_LEFT "'Catalogue'" 4; k DPAD_CENTER; sleep 1; k DPAD_DOWN; sleep 1
step 5_search_show 8 bash -c "$(declare -f k del20); D=$D; k DPAD_CENTER; sleep 1; del20; adb -s $D shell input text simpsons </dev/null; k ENTER"
move_until DPAD_UP "'(Catalogue|People|Teams|Guide)'" 6; move_until DPAD_DOWN '\([0-9]+\)' 4; move_until DPAD_LEFT 'All content \(' 5; move_until DPAD_RIGHT 'TV Shows \(' 5; k DPAD_CENTER; sleep 2; move_until DPAD_DOWN "'The Simpsons'" 4
step 6_show_details 10 k DPAD_CENTER
move_until DPAD_DOWN "'Season 1'" 4
step 7_seasons_10 6 k DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT
to_rail SPORTS
step 8_sports_section 10 k DPAD_CENTER
move_until DPAD_DOWN " v " 4
step 9_game_channels 8 k DPAD_CENTER
k BACK; sleep 1; move_until DPAD_UP "Find teams" 5
step 10_team_search 6 bash -c "$(declare -f k del20); D=$D; k DPAD_CENTER; sleep 2; k DPAD_CENTER; sleep 1; del20; adb -s $D shell input text arsenal </dev/null; k ENTER"
move_until DPAD_DOWN "'Arsenal'" 3
step 11_team_page 10 k DPAD_CENTER
move_until DPAD_DOWN " v " 3
step 12_team_game_channels 8 k DPAD_CENTER
k BACK; sleep 1; k BACK; sleep 1; k BACK
echo done

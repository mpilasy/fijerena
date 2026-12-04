#!/bin/bash
# The release gate: waits until Android Build has passed on this release's code, so the Release
# workflow can build while CI is still running and publish only when CI is green.
#
#   scripts/wait-android-build.sh [sha]      (default HEAD; needs gh and GH_TOKEN, and a full clone)
#   scripts/wait-android-build.sh --self-test
#
# The release commit only changes the version and the notes, so the code is the same as in the
# commits before it. A commit counts as "the same code" when the files that differ from [sha] are
# only the ones Android Build ignores, plus code/gradle.properties (the version). Exit 0 when any of
# those commits has a passed Android Build; exit 1 when one failed and none passed, or after the
# time limit. A cancelled run is ignored: a newer push cancels the older run of the same branch.
set -euo pipefail

# Files whose change does not change the code Android Build builds (its paths-ignore, and the version).
IGNORED='^(code/gradle\.properties|docs/|code/server/|scripts/focus-walks/|\.github/workflows/(checks|server|instrumented-tests)\.yml$)|\.md$'

# $1 older commit, $2 newer commit: true when only ignored files differ.
same_code() { ! git diff --name-only "$1" "$2" | grep -vqE "$IGNORED"; }

# Prints [sha] and the commits before it that have the same code as [sha], newest first.
same_code_commits() {
    local sha=$1 c
    git rev-list --max-count=40 "$sha" | while read -r c; do
        same_code "$c" "$sha" || break
        echo "$c"
    done
}

self_test() {
    local d fail=0 bump code got want
    d=$(mktemp -d)
    (
        cd "$d" && git init -q && git config user.email t@t && git config user.name t
        mkdir -p code docs scripts/focus-walks
        echo a > code/App.kt; echo v1 > code/gradle.properties; echo x > docs/a.md
        git add -A && git commit -qm first
        echo b > code/App.kt && git add -A && git commit -qm code
        echo v2 > code/gradle.properties; echo y > docs/a.md; echo w > scripts/focus-walks/w.txt
        git add -A && git commit -qm bump
    ) > /dev/null
    cd "$d"
    bump=$(git rev-parse HEAD); code=$(git rev-parse HEAD~1)
    # The version, docs and walk files are ignored, so the bump and the code commit are the same code; the first commit is not.
    got=$(same_code_commits "$bump" | tr '\n' ' '); want="$bump $code "
    [[ $got == "$want" ]] || { echo "FAIL: same-code commits [$got], wanted [$want]"; fail=1; }
    # A code change in the newest commit stands alone.
    echo c > code/App.kt && git add -A && git commit -qm more
    got=$(same_code_commits "$(git rev-parse HEAD)" | wc -l | tr -d ' ')
    [[ $got == 1 ]] || { echo "FAIL: a code change must end the chain, got $got"; fail=1; }
    cd / && rm -rf "$d"
    return $fail
}

if [[ ${1:-} == --self-test ]]; then self_test && echo "wait-android-build: OK"; exit; fi

sha=$(git rev-parse "${1:-HEAD}")
deadline=$((SECONDS + 45 * 60))
idle_since=$SECONDS
mapfile -t shas < <(same_code_commits "$sha")
echo "Android Build gate: ${#shas[@]} commit(s) with the same code as ${sha:0:9}: ${shas[*]:0:6}"

while ((SECONDS < deadline)); do
    runs=$(gh run list --workflow "Android Build" --branch main --limit 60 --json headSha,status,conclusion)
    passed=0 failed=0 pending=0
    for c in "${shas[@]}"; do
        # The newest run for this commit that was not cancelled.
        line=$(jq -r --arg c "$c" '[.[] | select(.headSha == $c and .conclusion != "cancelled")][0] | if . == null then "none" elif .status != "completed" then "pending" else .conclusion end' <<<"$runs")
        case $line in
            success) passed=1 ;;
            pending) pending=1 ;;
            none) ;;
            *) failed=1 ;;
        esac
    done
    if ((passed)); then echo "Android Build passed on the same code."; exit 0; fi
    if ((failed && !pending)); then echo "::error::Android Build failed on this release's code."; exit 1; fi
    # No run to wait for (all cancelled, or none yet): give a run five minutes to appear.
    if ((pending)); then idle_since=$SECONDS; fi
    if ((SECONDS - idle_since > 300)); then echo "::error::No Android Build run to wait for on this release's code."; exit 1; fi
    sleep 20
done
echo "::error::Android Build did not finish in 45 minutes."
exit 1

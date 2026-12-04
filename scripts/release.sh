#!/bin/bash
# Makes a release: bump the version, tag, wait for the Release workflow; a stable one is also deployed to every device, a beta only to the devices in scripts/deploy-targets.beta.local (none when that file is missing).
#
#   scripts/release.sh            a stable release (YYYY.MM.DD.NN)
#   scripts/release.sh beta       a beta (YYYY.MM.DD.NN-betaMM), marked as a pre-release
#
# It does not wait for Android Build first: the Release workflow builds while Android Build runs and
# publishes only when Android Build has passed on the same code (scripts/wait-android-build.sh). If it
# failed, the workflow publishes nothing and deletes the tag. Run it when the code is committed and
# pushed and docs/user/RELEASE_NOTES.md has its `## Unreleased` section.
set -euo pipefail
cd "$(dirname "$0")/.."

kind=${1:-stable}
[[ $kind == stable || $kind == beta ]] || { echo "usage: $0 [stable|beta]" >&2; exit 2; }
if ! { git diff --quiet && git diff --cached --quiet; }; then echo "Uncommitted changes: commit them first." >&2; exit 1; fi
[[ $(git rev-parse HEAD) == "$(git rev-parse '@{u}')" ]] || { echo "HEAD is not pushed: push it first." >&2; exit 1; }
grep -q '^## Unreleased$' docs/user/RELEASE_NOTES.md || { echo "RELEASE_NOTES.md has no '## Unreleased' section." >&2; exit 1; }

# Waits until the newest run of workflow $1 on commit $2 is completed; succeeds when it passed.
wait_run() {
    local wf=$1 sha=$2 line=""
    for _ in $(seq 1 60); do
        line=$(gh run list --workflow "$wf" --limit 20 --json headSha,status,conclusion --jq ".[] | select(.headSha==\"$sha\") | \"\\(.status) \\(.conclusion)\"" | head -1)
        [[ -n $line ]] && break
        sleep 10
    done
    [[ -n $line ]] || { echo "$wf: no run for ${sha:0:9}"; return 1; }
    until [[ $line == completed* ]]; do
        sleep 15
        line=$(gh run list --workflow "$wf" --limit 20 --json headSha,status,conclusion --jq ".[] | select(.headSha==\"$sha\") | \"\\(.status) \\(.conclusion)\"" | head -1)
    done
    echo "$wf: ${line#completed }"
    [[ $line == "completed success" ]]
}

V=$(scripts/next-version.sh "$kind")
C=$(sed -n 's/^fijerena.versionCode=//p' code/gradle.properties)
sed -i "s/^fijerena.versionName=.*/fijerena.versionName=$V/; s/^fijerena.versionCode=.*/fijerena.versionCode=$((C + 1))/" code/gradle.properties
sed -i "0,/^## Unreleased$/s//## Version: $V/" docs/user/RELEASE_NOTES.md
git add code/gradle.properties docs/user/RELEASE_NOTES.md
git commit -q -m "chore(release): $V"
git push -q origin main
SHA=$(git rev-parse HEAD)
echo "release commit ${SHA:0:9} $V"

# The repository-wide checks run in under a minute; Android Build is the workflow's gate.
wait_run "Static checks" "$SHA"
git tag "v$V"
git push -q origin "v$V"
echo "tagged v$V"

wait_run "Release" "$SHA"
if [[ $kind == beta ]]; then
    gh release edit "v$V" --prerelease --latest=false > /dev/null
    echo "marked pre-release v$V"
fi
gh release view "v$V" --json assets --jq '.assets[].name'

deploy_filter='✔|✘|skipp|not reachable|not connected|playing|ERROR|failed'
if [[ $kind == stable ]]; then
    scripts/deploy-all.sh < /dev/null 2>&1 | grep -E "$deploy_filter" || true
elif [[ -f scripts/deploy-targets.beta.local ]]; then
    scripts/deploy-all.sh scripts/deploy-targets.beta.local < /dev/null 2>&1 | grep -E "$deploy_filter" || true
fi

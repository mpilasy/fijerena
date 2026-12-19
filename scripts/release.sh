#!/bin/bash
# Makes a release: bump the version, tag, wait for the Release workflow; a stable one is also deployed to every device (and deploys the sync server when code/server/src or wrangler.toml changed since the last stable tag and code/server/wrangler.local.toml exists). A beta deploys only to the devices in scripts/deploy-targets.beta.local (none when that file is missing) and skips the sync server unless --deploy-server is passed.
#
#   scripts/release.sh                       a stable release (YYYY.MM.DD.NN)
#   scripts/release.sh beta                  a beta (YYYY.MM.DD.NN-betaMM), marked as a pre-release
#   scripts/release.sh beta --deploy-server  a beta that also deploys the sync server
#
# It does not wait for Android Build first: the Release workflow builds while Android Build runs and
# publishes only when Android Build has passed on the same code (scripts/wait-android-build.sh). If it
# failed, the workflow publishes nothing and deletes the tag. Run it when the code is committed and
# pushed and RELEASE_NOTES.md has its `## Unreleased` section. The notes are one section for each day:
# the Unreleased notes merge into the section of the same day (scripts/merge-release-notes.py), so the
# notes of a release hold everything of that day up to it.
set -euo pipefail
cd "$(dirname "$0")/.."

kind=stable
deploy_server=""
for arg in "$@"; do
    case "$arg" in
        stable|beta) kind=$arg ;;
        --deploy-server) deploy_server=yes ;;
        *) echo "usage: $0 [stable|beta] [--deploy-server]" >&2; exit 2 ;;
    esac
done
if [[ $deploy_server == yes && ! -f code/server/wrangler.local.toml ]]; then
    echo "--deploy-server requires code/server/wrangler.local.toml." >&2
    exit 1
fi
if ! { git diff --quiet && git diff --cached --quiet; }; then echo "Uncommitted changes: commit them first." >&2; exit 1; fi
[[ $(git rev-parse HEAD) == "$(git rev-parse '@{u}')" ]] || { echo "HEAD is not pushed: push it first." >&2; exit 1; }
grep -q '^## Unreleased$' RELEASE_NOTES.md || { echo "RELEASE_NOTES.md has no '## Unreleased' section." >&2; exit 1; }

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

PREV_STABLE=$(git tag --list 'v*' --sort=-version:refname | grep -E '^v[0-9]+\.[0-9]+\.[0-9]+\.[0-9]+$' | head -1 || true)
V=$(scripts/next-version.sh "$kind")
C=$(sed -n 's/^fijerena.versionCode=//p' code/gradle.properties)
sed -i "s/^fijerena.versionName=.*/fijerena.versionName=$V/; s/^fijerena.versionCode=.*/fijerena.versionCode=$((C + 1))/" code/gradle.properties
python3 -I scripts/merge-release-notes.py "$V"
git add code/gradle.properties RELEASE_NOTES.md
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

# True when sync server worker files changed since the previous stable release tag.
server_changed() {
    [[ -z $PREV_STABLE ]] || ! git diff --quiet "$PREV_STABLE".."$SHA" -- code/server/src code/server/wrangler.toml
}

if [[ -f code/server/wrangler.local.toml ]] && {
    [[ $deploy_server == yes ]] || { [[ $kind == stable ]] && server_changed; }
}; then
    echo "deploying sync server..."
    (cd code/server && npx wrangler deploy -c wrangler.local.toml)
fi

deploy_filter='✔|✘|skipp|not reachable|not connected|playing|ERROR|failed'
if [[ $kind == stable ]]; then
    scripts/deploy-all.sh < /dev/null 2>&1 | grep -E "$deploy_filter" || true
elif [[ -f scripts/deploy-targets.beta.local ]]; then
    scripts/deploy-all.sh scripts/deploy-targets.beta.local < /dev/null 2>&1 | grep -E "$deploy_filter" || true
fi

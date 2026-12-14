#!/bin/bash
# Runs before a push (the pre-push hook calls it) the checks CI would run, for the modules the
# unpushed commits change and the modules that depend on them: ktlint and the unit tests, then the
# repository checks. A failure stops the push.
#
#   scripts/preflight.sh            the modules changed since the upstream branch
#   scripts/preflight.sh --all      every module
set -euo pipefail
cd "$(dirname "$0")/.."

# module -> the modules whose tests it can break (itself and its dependents)
declare -A AFFECTS=(
    [core/player]="core:player core:network core:ui tv mobile"
    [core/network]="core:network core:ui tv mobile"
    [core/navigation]="core:navigation core:ui tv mobile"
    [core/ui]="core:ui tv mobile"
    [tv]="tv"
    [mobile]="mobile"
)

modules=()
if [[ ${1:-} == --all ]]; then
    modules=(core:player core:network core:navigation core:ui tv mobile)
else
    base=$(git rev-parse --verify -q '@{u}' || echo origin/main)
    files=$(git diff --name-only "$base"..HEAD)
    if grep -qE '^code/(gradle/|build\.gradle|settings\.gradle)' <<<"$files"; then
        modules=(core:player core:network core:navigation core:ui tv mobile)
    else
        for dir in "${!AFFECTS[@]}"; do
            if grep -q "^code/$dir/" <<<"$files"; then modules+=(${AFFECTS[$dir]}); fi
        done
    fi
fi
if ((${#modules[@]})); then mapfile -t modules < <(printf '%s\n' "${modules[@]}" | sort -u); fi

if ((${#modules[@]})); then
    tasks=()
    for m in "${modules[@]}"; do tasks+=(":$m:ktlintCheck" ":$m:testDebugUnitTest"); done
    echo "preflight: ${modules[*]}"
    (cd code && ./gradlew "${tasks[@]}" -q) || { echo "preflight: a check failed. Fix it before you push." >&2; exit 1; }
else
    echo "preflight: no module changed"
fi

for s in scripts/check-cancellation.sh scripts/check-viewmodel-launch.sh scripts/check-focus-retry.sh scripts/check-design-system.sh scripts/check-fixture-privacy.sh; do
    bash "$s" > /dev/null || { echo "preflight: $s failed" >&2; exit 1; }
done
python3 scripts/check-init-order.py > /dev/null || { echo "preflight: check-init-order.py failed" >&2; exit 1; }
python3 scripts/check-plan-refs.py > /dev/null || { echo "preflight: check-plan-refs.py failed" >&2; exit 1; }
python3 scripts/check-release-notes.py > /dev/null || { python3 scripts/check-release-notes.py >&2; echo "preflight: check-release-notes.py failed" >&2; exit 1; }
echo "preflight: ok"

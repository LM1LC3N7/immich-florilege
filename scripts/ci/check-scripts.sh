#!/usr/bin/env bash
# Checks what Gradle does not see: scripts, workflows, and secrets in the whole history. Needs Docker, sends nothing.
#
#   scripts/ci/check-scripts.sh
set -euo pipefail
cd "$(dirname "$0")/../.."

# Half of the history would look clean.
if [ "$(git rev-parse --is-shallow-repository)" = true ]; then
    echo "The whole history is needed: git fetch --unshallow" >&2
    exit 1
fi

tools=scripts/ci/tools/compose.yml
docker compose --progress quiet -f "$tools" pull
failed=()
check() {
    echo "== $1"
    docker compose --progress quiet -f "$tools" run --rm -T "$@" || failed+=("$1")
}

mapfile -t scripts < <(git ls-files --cached --others --exclude-standard '*.sh')
check shellcheck -x -P SCRIPTDIR "${scripts[@]}"
check actionlint -color
check zizmor --offline --no-progress .github
check gitleaks git . --redact --no-banner

if [ ${#failed[@]} -gt 0 ]; then
    echo "Failed: ${failed[*]}" >&2
    exit 1
fi
echo "All good"

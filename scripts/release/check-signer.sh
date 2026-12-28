#!/usr/bin/env bash
# Fails when phones with the last release of the repository would refuse this APK because of its key.
#
#   scripts/release/check-signer.sh SIGNED.apk OWNER/REPO
set -euo pipefail
. "$(dirname "$0")/signing-lib.sh"

[ -n "${2:-}" ] || fail "usage: check-signer.sh SIGNED.apk OWNER/REPO"
chain=$(apk_chain "$1") || fail "$1 is not signed as expected"
published=$(published_keys "$2")
if [ "$published" = none ]; then
    echo "First release: any key will do"
    exit 0
fi
continues "$chain" "$published" || fail "Phones with the last release would refuse this key, see docs/release.md"
echo "Phones with the last release can take this one"

#!/usr/bin/env bash
# Once, on your own computer: makes the signing key of the releases and gives it to GitHub as secrets.
# Needs keytool (any JDK), openssl, apksigner (Android build-tools) and gh, signed in as an administrator of the repository.
#
#   scripts/release/setup-signing.sh ~/florilege-key [OWNER/REPO]
#
# The folder then holds the key and its password: keep two copies offline. To change a key that you still have, use
# rotate-signing.sh. Only when it is lost for good: add --lost, and everyone has to uninstall the app and install it again.
set -euo pipefail
. "$(dirname "$0")/signing-lib.sh"

lost=""
if [ "${1:-}" = --lost ]; then
    lost=--lost
    shift
fi
[ -n "${1:-}" ] || fail "usage: setup-signing.sh [--lost] FOLDER [OWNER/REPO] (a new folder, outside the repository)"
repo=${2:-LM1LC3N7/immich-florilege}
need keytool openssl gh
apksigner --version >/dev/null
gh auth status >/dev/null || fail "Run first: gh auth login"
# A second key would lock out every phone that has the first one.
secrets=$(secret_names "$repo") || fail "GitHub does not tell the secrets of $repo (is there an environment $ENVIRONMENT?)"
if [ -z "$lost" ] && grep -q '^SIGNING_KEYSTORE_BASE64' <<<"$secrets"; then
    fail "GitHub has a signing key already: nothing done. To change it: rotate-signing.sh"
fi

umask 077
folder=$(new_folder "$1")
make_key "$folder"
# shellcheck disable=SC2086 # empty on purpose when not lost
"$(dirname "$0")/send-signing.sh" $lost "$folder" "$repo"
echo "Copy this folder to two safe places, offline, then delete it from here: $folder"

#!/usr/bin/env bash
# Signs an APK with the key of the environment, for the Release workflow:
#   SIGNING_KEYSTORE_BASE64, SIGNING_STORE_PASSWORD, and SIGNING_LINEAGE_BASE64 once the key was changed.
#
#   scripts/release/sign-apk.sh UNSIGNED.apk SIGNED.apk
set -euo pipefail
. "$(dirname "$0")/signing-lib.sh"

[ -n "${2:-}" ] || fail "usage: sign-apk.sh UNSIGNED.apk SIGNED.apk"
[ -n "${SIGNING_KEYSTORE_BASE64:-}" ] && [ -n "${SIGNING_STORE_PASSWORD:-}" ] ||
    fail "No signing key in the secrets, see docs/release.md"
# The signature vouches for what is inside: not for another app, nor another version.
"$(dirname "$0")/check-unsigned.sh" "$1"
umask 077
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
printf '%s' "$SIGNING_KEYSTORE_BASE64" | openssl base64 -d -A -out "$work/key"
lineage=()
if [ -n "${SIGNING_LINEAGE_BASE64:-}" ]; then
    printf '%s' "$SIGNING_LINEAGE_BASE64" | openssl base64 -d -A -out "$work/lineage"
    lineage=(--lineage "$work/lineage" --rotation-min-sdk-version 28)
fi
# Scheme 3 only: known by every Android the app runs on, and the only one where the key can change.
apksigner sign --ks "$work/key" --ks-key-alias "$ALIAS" --ks-pass env:SIGNING_STORE_PASSWORD \
    ${lineage[@]+"${lineage[@]}"} --v1-signing-enabled false --v2-signing-enabled false --v4-signing-enabled false \
    --out "$2" "$1"
echo "Signed, keys from the oldest to the one in use:"
apk_chain "$2"

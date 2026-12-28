#!/usr/bin/env bash
# Changes the signing key, on your own computer: after a leak, or when in doubt. The old key signs a statement that names the
# new one, so phones take the next release as a usual update, and then refuse whatever the old key signs.
#
#   scripts/release/rotate-signing.sh ~/florilege-key ~/florilege-key-2 [OWNER/REPO]
#
# Needs the folder of the current key. Then run the Release workflow: phones are protected once they have that version.
set -euo pipefail
. "$(dirname "$0")/signing-lib.sh"

[ -n "${2:-}" ] || fail "usage: rotate-signing.sh CURRENT_FOLDER NEW_FOLDER [OWNER/REPO]"
repo=${3:-LM1LC3N7/immich-florilege}
need keytool openssl gh
gh auth status >/dev/null || fail "Run first: gh auth login"
old=$(cd "$1" && pwd -P)
chain=$(folder_chain "$old") || fail "No usable key in $old"

umask 077
# Before anything is made: is it really the key that phones know?
published=$(published_keys "$repo")
if [ "$published" != none ]; then
    continues "$chain" "$published" ||
        fail "The last release was signed with another key than the one of $old: nothing done"
fi

new=$(new_folder "$2")
make_key "$new"
previous=()
[ ! -e "$old/lineage.bin" ] || previous=(--in "$old/lineage.bin")
# The old key only keeps what an update needs, and no way back to it. The permission right too: without it Android refuses the
# update ("DUPLICATE_PERMISSION"), because AndroidX declares one of its own in the app. It protects nothing of value.
apksigner rotate ${previous[@]+"${previous[@]}"} --out "$new/lineage.bin" \
    --old-signer --ks "$old/$STORE" --ks-key-alias "$ALIAS" --ks-pass "file:$old/password.txt" \
    --set-installed-data true --set-shared-uid false --set-permission true --set-rollback false --set-auth false \
    --new-signer --ks "$new/$STORE" --ks-key-alias "$ALIAS" --ks-pass "file:$new/password.txt"
"$(dirname "$0")/send-signing.sh" "$new" "$repo"
echo "Now run the Release workflow. Copy $new to two safe places, offline, then delete it from here."

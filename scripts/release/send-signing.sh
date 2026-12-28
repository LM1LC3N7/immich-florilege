#!/usr/bin/env bash
# Gives a key folder to GitHub: used by the two other scripts, and by hand when the secrets of GitHub are lost.
#
#   scripts/release/send-signing.sh ~/florilege-key [OWNER/REPO]
#
# Refuses a key that the phones would not follow. With --lost it goes on: everyone then has to install the app again.
set -euo pipefail
. "$(dirname "$0")/signing-lib.sh"

lost=false
if [ "${1:-}" = --lost ]; then
    lost=true
    shift
fi
[ -n "${1:-}" ] || fail "usage: send-signing.sh [--lost] FOLDER [OWNER/REPO]"
folder=$1
repo=${2:-LM1LC3N7/immich-florilege}
need keytool openssl gh
chain=$(folder_chain "$folder") || fail "No usable key in $folder"

secrets=$(gh secret list --repo "$repo" --env "$ENVIRONMENT") ||
    fail "GitHub does not tell the secrets of $repo (is there an environment $ENVIRONMENT?)"
older=$(gh secret list --repo "$repo") || fail "GitHub does not tell the secrets of $repo"
if ! $lost; then
    published=$(published_keys "$repo")
    [ "$published" = none ] || continues "$chain" "$published" ||
        fail "Phones with the last release would refuse this key: nothing sent"
fi

# From standard input: never on a command line. If this stops half way, a release fails until it is run again.
openssl base64 -A -in "$folder/$STORE" | gh secret set SIGNING_KEYSTORE_BASE64 --repo "$repo" --env "$ENVIRONMENT"
tr -d '\n' <"$folder/password.txt" | gh secret set SIGNING_STORE_PASSWORD --repo "$repo" --env "$ENVIRONMENT"
if [ -e "$folder/lineage.bin" ]; then
    openssl base64 -A -in "$folder/lineage.bin" | gh secret set SIGNING_LINEAGE_BASE64 --repo "$repo" --env "$ENVIRONMENT"
elif grep -q '^SIGNING_LINEAGE_BASE64' <<<"$secrets"; then
    gh secret delete SIGNING_LINEAGE_BASE64 --repo "$repo" --env "$ENVIRONMENT"
fi
# Last, once the new ones are there: any workflow of any branch could read these.
for name in SIGNING_KEYSTORE_BASE64 SIGNING_STORE_PASSWORD SIGNING_LINEAGE_BASE64; do
    ! grep -q "^$name" <<<"$older" || gh secret delete "$name" --repo "$repo"
done
echo "GitHub has the key $(tail -1 <<<"$chain" | cut -c1-16)…"

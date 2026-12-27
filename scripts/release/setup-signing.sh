#!/usr/bin/env bash
# Once, on your own computer: makes the signing key of the releases and gives it to GitHub as secrets.
# Needs keytool (any JDK), openssl and gh, signed in with an account that administers the repository.
#
#   scripts/release/setup-signing.sh ~/tri-photos-key
#
# The folder then holds the key and its password: keep a copy offline. Without them no update is possible any more.
set -euo pipefail

folder=${1:?usage: setup-signing.sh FOLDER (outside the repository)}
repo=${2:-LM1LC3N7/immich-tri}
for tool in keytool openssl gh; do
    command -v "$tool" >/dev/null || { echo "Missing: $tool"; exit 1; }
done
root=$(cd "$(dirname "$0")/../.." && pwd)
mkdir -p "$folder"
folder=$(cd "$folder" && pwd)
case "$folder/" in "$root"/*) echo "Choose a folder outside the repository"; exit 1 ;; esac
store="$folder/tri-photos-release.jks"
# A second key would lock out every phone that has the first one.
[ ! -e "$store" ] || { echo "$store exists already: nothing done"; exit 1; }
gh auth status >/dev/null || { echo "Run first: gh auth login"; exit 1; }
if gh secret list --repo "$repo" | grep -q '^SIGNING_KEYSTORE_BASE64'; then
    echo "GitHub has a signing key already: nothing done"
    exit 1
fi

umask 077
password=$(openssl rand -hex 24)
printf '%s\n' "$password" > "$folder/password.txt"
# Through a file, not the command line, which other programs can read.
keytool -genkeypair -keystore "$store" -storetype PKCS12 -alias triphotos -keyalg RSA -keysize 4096 \
    -validity 36500 -dname "CN=Tri photos" -storepass:file "$folder/password.txt"

openssl base64 -A -in "$store" | gh secret set SIGNING_KEYSTORE_BASE64 --repo "$repo"
printf '%s' "$password" | gh secret set SIGNING_STORE_PASSWORD --repo "$repo"
printf '%s' "$password" | gh secret set SIGNING_KEY_PASSWORD --repo "$repo"
printf '%s' triphotos | gh secret set SIGNING_KEY_ALIAS --repo "$repo"

echo
echo "Done. Copy this folder somewhere safe and offline, then delete it from here: $folder"

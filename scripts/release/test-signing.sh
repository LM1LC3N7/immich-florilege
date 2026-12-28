#!/usr/bin/env bash
# Tries the signing scripts from the first key to the third, with throwaway keys and a GitHub made of files.
#
#   scripts/release/test-signing.sh UNSIGNED.apk
set -euo pipefail
. "$(dirname "$0")/signing-lib.sh"

unsigned=${1:?usage: test-signing.sh UNSIGNED.apk}
here=$(dirname "$0")
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
apksigner --version >/dev/null
export APKSIGNER FAKE="$work/github" PATH="$work/bin:$PATH"
mkdir -p "$work/bin" "$FAKE/secrets" "$FAKE/older"
cat >"$work/bin/gh" <<'GH'
#!/usr/bin/env bash
[ ! -e "$FAKE/down" ] || exit 1
secrets=$FAKE/older
[[ " $* " != *" --env release "* ]] || secrets=$FAKE/secrets
case "$1 $2" in
    "auth status") ;;
    "secret list") ls "$secrets" ;;
    "secret set") cat >"$secrets/$3" ;;
    "secret delete") rm "$secrets/$3" ;;
    "api "*) if [ -e "$FAKE/release.apk" ]; then echo 1; else echo 0; fi ;;
    "release download") while [ "$1" != --output ]; do shift; done; cp "$FAKE/release.apk" "$2" ;;
    *) echo "Unexpected: gh $*" >&2; exit 2 ;;
esac
GH
chmod +x "$work/bin/gh"

state() { (cd "$FAKE" && find secrets older -type f -exec openssl dgst -sha256 {} + | sort); }
run() { "$here/$1" "${@:2}" >"$work/log" 2>&1; }
yes() { run "$@" || { cat "$work/log"; fail "Should work: $*"; }; }
# Refused for the reason given first, not by accident, and without touching GitHub.
no() {
    local reason=$1 before
    before=$(state)
    ! run "${@:2}" || fail "Should be refused: ${*:2}"
    grep -q "$reason" "$work/log" || { cat "$work/log"; fail "Refused for another reason: ${*:2}"; }
    [ "$before" = "$(state)" ] || fail "GitHub was changed: ${*:2}"
}
# As the publish job does.
sign() {
    SIGNING_KEYSTORE_BASE64=$(cat "$FAKE/secrets/SIGNING_KEYSTORE_BASE64")
    SIGNING_STORE_PASSWORD=$(cat "$FAKE/secrets/SIGNING_STORE_PASSWORD")
    SIGNING_LINEAGE_BASE64=$(cat "$FAKE/secrets/SIGNING_LINEAGE_BASE64" 2>/dev/null || true)
    export SIGNING_KEYSTORE_BASE64 SIGNING_STORE_PASSWORD SIGNING_LINEAGE_BASE64
    yes sign-apk.sh "$unsigned" "$1"
}
keys() { apk_chain "$1" | wc -l | tr -d ' '; }

# What must never be signed. The real answer of aapt2, changed on the way.
AAPT2=$(build_tool aapt2)
export REAL_AAPT2=$AAPT2
cat >"$work/bin/changed-aapt2" <<'TOOL'
#!/usr/bin/env bash
"$REAL_AAPT2" "$@" | sed "$CHANGE"
TOOL
chmod +x "$work/bin/changed-aapt2"
yes check-unsigned.sh "$unsigned"
export AAPT2="$work/bin/changed-aapt2"
CHANGE="s/name='co.milcent.florilege'/name='co.milcent.florilege.dev'/" no "Not the app" check-unsigned.sh "$unsigned"
CHANGE="s/versionName='/&9/" no "Not the version" check-unsigned.sh "$unsigned"
CHANGE="s/versionCode='/&9/" no "Not the version" check-unsigned.sh "$unsigned"
CHANGE="\$a application-debuggable" no "debuggable" check-unsigned.sh "$unsigned"
export SIGNING_KEYSTORE_BASE64=none SIGNING_STORE_PASSWORD=none
CHANGE="\$a application-debuggable" no "debuggable" sign-apk.sh "$unsigned" "$work/never.apk"
unset SIGNING_KEYSTORE_BASE64 SIGNING_STORE_PASSWORD
export AAPT2=$REAL_AAPT2
echo "Wrong APK: ok"

touch "$FAKE/down"
no "gh auth login" setup-signing.sh "$work/k1" me/app
rm "$FAKE/down"
no "outside the repository" setup-signing.sh "$here/key" me/app
[ ! -e "$here/key" ] || fail "An empty folder is left in the repository"
# A key given to the whole repository, before the environment, counts as well.
echo old >"$FAKE/older/SIGNING_KEYSTORE_BASE64"
no "already" setup-signing.sh "$work/k0" me/app
rm "$FAKE/older/SIGNING_KEYSTORE_BASE64"
yes setup-signing.sh "$work/k1" me/app
no "already" setup-signing.sh "$work/other" me/app
sign "$work/v1.apk"
yes check-signer.sh "$work/v1.apk" me/app
cp "$work/v1.apk" "$FAKE/release.apk"
echo old >"$FAKE/older/SIGNING_KEYSTORE_BASE64"
echo old >"$FAKE/older/SIGNING_STORE_PASSWORD"
yes send-signing.sh "$work/k1" me/app
[ -z "$(ls -A "$FAKE/older")" ] || fail "The key is still given to every branch"
echo "First key: ok"

# A key of nobody, as if the folder were the wrong one.
mkdir "$work/stranger"
make_key "$work/stranger" 2>/dev/null
no "another key" rotate-signing.sh "$work/stranger" "$work/k2" me/app
no "would refuse" send-signing.sh "$work/stranger" me/app
yes rotate-signing.sh "$work/k1" "$work/k2" me/app
no "not empty" rotate-signing.sh "$work/k1" "$work/k2" me/app
sign "$work/v2.apk"
[ "$(keys "$work/v2.apk")" = 2 ] || fail "The first key is not named"
yes check-signer.sh "$work/v2.apk" me/app
cp "$work/v2.apk" "$FAKE/release.apk"
echo "Second key: ok"

no "would refuse" check-signer.sh "$work/v1.apk" me/app
no "would refuse" send-signing.sh "$work/k1" me/app
yes rotate-signing.sh "$work/k2" "$work/k3" me/app
sign "$work/v3.apk"
[ "$(keys "$work/v3.apk")" = 3 ] || fail "The older keys are not named"
yes check-signer.sh "$work/v3.apk" me/app
apksigner lineage --in "$work/v3.apk" --print-certs -v >"$work/log"
[ "$(grep -c 'rollback capability *: false' "$work/log")" = 3 ] || fail "An old key could take the app back"
[ "$(grep -c 'auth capability *: false' "$work/log")" = 2 ] || fail "An old key keeps rights"
# Seen on Android 15: without these two, phones refuse the update.
[ "$(grep -c 'installed data capability: true' "$work/log")" = 3 ] || fail "The data of the app would be lost"
[ "$(grep -c 'permission capability *: true' "$work/log")" = 3 ] || fail "Android would refuse the update"
echo "Third key: ok"

# GitHub not answering is not the same as no release.
touch "$FAKE/down"
no "does not tell" check-signer.sh "$work/v3.apk" me/app
no "does not tell" send-signing.sh "$work/k3" me/app
rm "$FAKE/down"
# Half of the secrets of a rotation must not make a release.
rm "$FAKE/secrets/SIGNING_LINEAGE_BASE64"
sign "$work/half.apk"
no "would refuse" check-signer.sh "$work/half.apk" me/app
yes setup-signing.sh --lost "$work/new" me/app
sign "$work/new.apk"
no "would refuse" check-signer.sh "$work/new.apk" me/app
echo "Refusals: ok"

# The keys are the one thing that nothing can bring back.
for folder in k1 k2 k3 stranger new; do
    folder_chain "$work/$folder" >/dev/null || fail "The scripts damaged the folder $folder"
done
echo "All the key folders are whole"

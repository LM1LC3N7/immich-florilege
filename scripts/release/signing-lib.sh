# Shared by the signing scripts (sourced, not run). A key folder holds:
#   florilege-release.jks   the signing key
#   password.txt             its password
#   lineage.bin              only after a change of key: the older keys, each naming the next one. Not a secret.
# shellcheck shell=bash

STORE=florilege-release.jks
ALIAS=florilege
# The secrets are in this environment of GitHub, which only the workflows of main may use.
# shellcheck disable=SC2034 # used by the scripts that source this one
ENVIRONMENT=release

fail() {
    echo "$*" >&2
    exit 1
}

# Names of the secrets, those of the environment first. The others, given to the whole repository, are from before it.
secret_names() {
    gh secret list --repo "$1" --env "$ENVIRONMENT" && gh secret list --repo "$1"
}

need() {
    local tool
    for tool in "$@"; do
        command -v "$tool" >/dev/null || fail "Missing: $tool"
    done
}

# Where a build tool of Android is: rarely in the PATH.
build_tool() {
    local sdk found=""
    for sdk in "${ANDROID_HOME:-}" "${ANDROID_SDK_ROOT:-}" "$(sed -n 's/^sdk.dir=//p' local.properties 2>/dev/null)" \
        "$HOME/Android/Sdk" "$HOME/Library/Android/sdk"; do
        [ -n "$sdk" ] && [ -d "$sdk/build-tools" ] || continue
        found=$(find "$sdk/build-tools" -name "$1" | sort -V | tail -1)
        [ -z "$found" ] || break
    done
    printf '%s\n' "${found:-$(type -P "$1" || true)}"
}

apksigner() {
    [ -n "${APKSIGNER:-}" ] || APKSIGNER=$(build_tool apksigner)
    [ -n "$APKSIGNER" ] || fail "Missing: apksigner (Android SDK build-tools), or set APKSIGNER=/path/to/apksigner"
    "$APKSIGNER" "$@"
}

aapt2() {
    [ -n "${AAPT2:-}" ] || AAPT2=$(build_tool aapt2)
    [ -n "$AAPT2" ] || fail "Missing: aapt2 (Android SDK build-tools), or set AAPT2=/path/to/aapt2"
    "$AAPT2" "$@"
}

digests() { sed -n 's/.*certificate SHA-256 digest: *\([0-9a-f]\{64\}\).*/\1/p'; }

# SHA-256 of the certificates an APK or a lineage goes through, the oldest first.
apk_chain() {
    local signer chain
    signer=$(apksigner verify --print-certs "$1" | digests | sort -u) || return 1
    [ "$(wc -w <<<"$signer")" -eq 1 ] || return 1
    # Fails when the key never changed.
    chain=$(apksigner lineage --in "$1" --print-certs 2>/dev/null | digests) || chain=""
    printf '%s\n' "${chain:-$signer}"
}

folder_chain() {
    local key chain
    key=$(keytool -exportcert -keystore "$1/$STORE" -alias "$ALIAS" -storepass:file "$1/password.txt" 2>/dev/null |
        openssl dgst -sha256 | sed 's/.*= *//')
    [ "${#key}" -eq 64 ] || return 1
    if [ -e "$1/lineage.bin" ]; then
        chain=$(apksigner lineage --in "$1/lineage.bin" --print-certs | digests) || return 1
        [ "$(tail -1 <<<"$chain")" = "$key" ] || return 1
        printf '%s\n' "$chain"
    else
        printf '%s\n' "$key"
    fi
}

# Every key of $2 is in $1: phones with any of the older versions can take the new one.
continues() {
    local cert
    [ -n "$1" ] && [ -n "$2" ] || return 1
    for cert in $2; do
        grep -qx "$cert" <<<"$1" || return 1
    done
}

# The keys of the last published APK, or "none" before the first release. Fails when GitHub does not answer: call it as
# keys=$(published_keys REPO), nothing else around, or the failure is lost.
published_keys() {
    local count download keys
    count=$(gh api "repos/$1/releases" --jq 'map(select(.draft or .prerelease | not)) | length') ||
        fail "GitHub does not tell the releases of $1"
    if [ "$count" -eq 0 ]; then
        echo none
        return
    fi
    # No trap here: it would run in the script that calls, where the folder of the key has a name too. Nothing secret in
    # this download, and only this file is removed.
    download=$(mktemp -d)
    gh release download --repo "$1" --pattern '*.apk' --output "$download/last.apk" ||
        fail "The last release of $1 could not be read"
    keys=$(apk_chain "$download/last.apk") || fail "The signature of the last release of $1 could not be read"
    rm -f "$download/last.apk"
    rmdir "$download"
    printf '%s\n' "$keys"
}

# Through a file, not the command line, which other programs can read.
make_key() {
    openssl rand -hex 24 >"$1/password.txt"
    keytool -genkeypair -keystore "$1/$STORE" -storetype PKCS12 -alias "$ALIAS" -keyalg RSA -keysize 4096 \
        -validity 36500 -dname "CN=Florilege" -storepass:file "$1/password.txt"
}

new_folder() {
    local folder root
    root=$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd -P)
    mkdir -p "$1"
    folder=$(cd "$1" && pwd -P)
    case "$folder/" in
        "$root"/*)
            rmdir "$folder" 2>/dev/null || true
            fail "Choose a folder outside the repository"
            ;;
    esac
    [ -z "$(ls -A "$folder")" ] || fail "$folder is not empty: nothing done"
    printf '%s\n' "$folder"
}

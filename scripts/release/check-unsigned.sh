#!/usr/bin/env bash
# Fails unless the APK is this app, in the version of version.properties, and closed to debuggers.
#
#   scripts/release/check-unsigned.sh UNSIGNED.apk
set -euo pipefail
. "$(dirname "$0")/signing-lib.sh"

[ -n "${1:-}" ] || fail "usage: check-unsigned.sh UNSIGNED.apk"
version=$(sed -n 's/^versionName=//p' "$(dirname "$0")/../../version.properties")
IFS=. read -r major minor patch <<<"$version"
# As in app/build.gradle.kts.
code=$((major * 10000 + minor * 100 + patch))
badging=$(aapt2 dump badging "$1") || fail "This APK cannot be read: $1"
package=$(grep '^package: ' <<<"$badging") || fail "This APK cannot be read: $1"
[[ "$package " == *" name='co.milcent.florilege' "* ]] || fail "Not the app: $package"
[[ "$package " == *" versionCode='$code' versionName='$version' "* ]] || fail "Not the version $version ($code): $package"
! grep -q '^application-debuggable' <<<"$badging" || fail "This APK is debuggable"
echo "The APK is Florilege $version ($code)"

#!/usr/bin/env bash
# Fails when the APK can do more than talk to the Immich server and update itself: an extra permission, or a library known
# to report usage. Dependencies do add this silently in updates (ONNX Runtime 1.29 did). Fails too when native code or
# weight comes back.
set -euo pipefail

apk=${1:?usage: check-privacy.sh APK}
sdk=${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}
[ -n "$sdk" ] || sdk=$(sed -n 's/^sdk.dir=//p' local.properties)
aapt2=$(find "$sdk/build-tools" -name aapt2 | sort -V | tail -1)
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
status=0

# Installing is for the updates of the app itself, the media ones to sort the photos of the phone, the local network to reach
# an Immich at home, the services for the first search (FirstSearch), the network state for the work of the night to wait for a
# Wi-Fi network (Preparation). The last one is AndroidX's own, internal to the app.
service='FOREGROUND_SERVICE|FOREGROUND_SERVICE_DATA_SYNC|WAKE_LOCK|POST_NOTIFICATIONS|ACCESS_NETWORK_STATE'
media='READ_EXTERNAL_STORAGE|READ_MEDIA_IMAGES|READ_MEDIA_VISUAL_USER_SELECTED|ACCESS_MEDIA_LOCATION|MANAGE_MEDIA'
# aapt2 also writes uses-permission-sdk-23: the phone grants that one as well.
extra=$("$aapt2" dump permissions "$apk" | sed -n "s/^uses-permission[^:]*: name='\([^']*\)'.*/\1/p" |
    grep -vxE "android\.permission\.(INTERNET|ACCESS_LOCAL_NETWORK|$media|$service|REQUEST_INSTALL_PACKAGES|UPDATE_PACKAGES_WITHOUT_USER_ACTION)|co\.milcent\.florilege(\.dev)?\.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION" || true)
if [ -n "$extra" ]; then
    echo "Unexpected permissions: $extra"
    status=1
fi

unzip -q "$apk" -d "$work"
pattern='onnxruntime[/_]telemetry|android/datatransport|com/google/android/gms|com/google/firebase|com/google/mediapipe'
pattern+='|events\.data\.microsoft\.com|crashlytics|io/sentry'
while IFS= read -r -d '' file; do
    if found=$(grep -aoE "$pattern" "$file" | sort -u) && [ -n "$found" ]; then
        echo "Tracking code in ${file#"$work"/}: $found"
        status=1
    fi
done < <(find "$work" \( -name '*.dex' -o -name '*.so' \) -print0)

native=$(find "$work" -name '*.so' ! -name libandroidx.graphics.path.so -printf '%f ' | sort -u)
if [ -n "$native" ]; then
    echo "Unexpected native code: $native"
    status=1
fi
size=$(($(stat -c %s "$apk") / 1000))
if [ "$size" -gt 8000 ]; then
    echo "The APK weighs $size kB, the limit is 8000"
    status=1
fi

[ $status -eq 0 ] && echo "Privacy check passed"
exit $status

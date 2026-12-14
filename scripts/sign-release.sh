#!/usr/bin/env bash
set -euo pipefail

cd "$(dirname "$0")/.."
sdk="${ANDROID_HOME:-$HOME/Library/Android/sdk}"
tools="$sdk/build-tools/${BUILD_TOOLS_VERSION:-36.1.0}"
keys="${UNIMEDIA_KEY_DIR:-$HOME/.android/unimedia-release}"
build=app/build/outputs/apk/release
apk="$build/app-release-unsigned.apk"

if [[ ! -f "$keys/unimedia.p12" || ! -f "$keys/password" ]]; then
    echo "Set UNIMEDIA_KEY_DIR to the release signing directory." >&2
    exit 1
fi

version=$("$tools/aapt2" dump badging "$apk" | sed -n "s/^package: .*versionName='\([^']*\)'.*/\1/p")
[[ "$version" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]]
out="$build/UniMedia-$version.apk"
"$tools/apksigner" sign --ks "$keys/unimedia.p12" --ks-key-alias unimedia \
    --ks-pass "file:$keys/password" --v4-signing-enabled false --out "$out" "$apk"
"$tools/apksigner" verify --print-certs "$out"
shasum -a 256 "$out"

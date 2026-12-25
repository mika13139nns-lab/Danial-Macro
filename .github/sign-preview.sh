#!/usr/bin/env bash
# One ephemeral certificate per CI build, shared by its three preview APKs.
set -euo pipefail
umask 077
keydir=$(mktemp -d)
trap 'rm -rf "$keydir"' EXIT
export PREVIEW_PASSWORD=$(openssl rand -hex 24)
keytool -genkeypair -alias preview -keystore "$keydir/preview.p12" \
    -storetype PKCS12 -storepass:env PREVIEW_PASSWORD -keypass:env PREVIEW_PASSWORD \
    -dname "CN=makro-god Preview" -keyalg RSA -keysize 3072 -validity 3650
tools="$ANDROID_HOME/build-tools/35.0.0"
for cpu in "$@"; do
    input="app/build/outputs/apk/$cpu/release/app-$cpu-release-unsigned.apk"
    output="makro-god-$cpu.apk"
    "$tools/zipalign" -c -P 16 4 "$input"
    "$tools/apksigner" sign --ks "$keydir/preview.p12" --ks-pass env:PREVIEW_PASSWORD \
        --v2-signing-enabled true --v3-signing-enabled true --v4-signing-enabled false \
        --out "$output" "$input"
    bash .github/verify-apk.sh "$output"
done

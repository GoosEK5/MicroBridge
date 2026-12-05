#!/usr/bin/env bash
# Signs the release APK with MicBridge's private key (GitHub secrets MICBRIDGE_KEYSTORE,
# base64 of the .p12, and MICBRIDGE_KEYSTORE_PASSWORD).
#
# Up to 3.0.1 the APK was signed with the shared key in android/app/micbridge-dev.jks, which is
# public. APK Signature Scheme v3 key rotation (Android 9+, MicBridge needs 10+) lets the
# installed app accept the new key: the APK carries a "lineage" in which the old key hands
# the app over to the new one. The old key gets no rollback right, so after this update an
# APK signed only with the public key no longer installs over MicBridge.
#
# Usage: tools/sign_release.sh <folder with app-release-unsigned.apk>
# Leaves <folder>/MicBridge.apk (signed) and <folder>/../unsigned/MicBridge-unsigned.apk.
set -euo pipefail
dir=$1

if [ -z "${MICBRIDGE_KEYSTORE:-}" ] || [ -z "${MICBRIDGE_KEYSTORE_PASSWORD:-}" ]; then
  echo "::error::Release builds need the MICBRIDGE_KEYSTORE and MICBRIDGE_KEYSTORE_PASSWORD secrets (README, «Підпис»)."
  exit 1
fi

bt="$ANDROID_HOME/build-tools/$(ls "$ANDROID_HOME/build-tools" | sort -V | tail -1)"
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
printf '%s' "$MICBRIDGE_KEYSTORE" | base64 -d > "$tmp/release.p12"

unsigned=$(ls "$dir"/*-unsigned.apk)
mkdir -p "$dir/../unsigned"
"$bt/zipalign" -p -f 4 "$unsigned" "$dir/../unsigned/MicBridge-unsigned.apk"

old=(--ks android/app/micbridge-dev.jks --ks-pass pass:micbridge --ks-key-alias micbridge --key-pass pass:micbridge)
new=(--ks "$tmp/release.p12" --ks-type PKCS12 --ks-pass env:MICBRIDGE_KEYSTORE_PASSWORD --ks-key-alias micbridge-release)

"$bt/apksigner" rotate --out "$tmp/lineage.bin" \
  --old-signer "${old[@]}" --set-rollback false \
  --new-signer "${new[@]}"
"$bt/apksigner" sign "${old[@]}" --next-signer "${new[@]}" \
  --lineage "$tmp/lineage.bin" --rotation-min-sdk-version 28 \
  --out "$dir/MicBridge.apk" "$dir/../unsigned/MicBridge-unsigned.apk"
rm -f "$unsigned" "$dir/MicBridge.apk.idsig"

"$bt/apksigner" verify -v --print-certs --min-sdk-version 29 "$dir/MicBridge.apk" \
  | grep -E "^Verified|^Number of signers|^Signer .*(DN|SHA-256)" || true
"$bt/apksigner" lineage --in "$dir/MicBridge.apk" --print-certs -v 2>/dev/null \
  | grep -E "Signer|DN|SHA-256|rollback" || true

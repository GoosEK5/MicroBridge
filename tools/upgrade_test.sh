#!/usr/bin/env bash
# Runs on an Android emulator before every release:
#   1. the previous release installs;
#   2. the new build installs over it (same app, data kept) — the update everyone gets;
#   3. an APK signed only with the old public key is refused over the new build.
#
# Usage: tools/upgrade_test.sh <previous MicBridge.apk> <new MicBridge.apk> <unsigned new APK>
set -euo pipefail
old=$1 new=$2 unsigned=$3
pkg=com.micbridge.app
bt="$ANDROID_HOME/build-tools/$(ls "$ANDROID_HOME/build-tools" | sort -V | tail -1)"

install() { # prints adb's answer; succeeds only on "Success"
  local out
  out=$(adb install -r "$1" 2>&1 || true)
  echo "$out" | tail -2
  [[ "$out" == *Success* ]]
}
version() { adb shell dumpsys package "$pkg" | grep -m1 versionName | tr -d ' \r'; }

adb uninstall "$pkg" > /dev/null 2>&1 || true

echo "1) previous release"
install "$old" || { echo "::error::the previous release does not install"; exit 1; }
echo "   $(version)"

echo "2) new build over it"
install "$new" || { echo "::error::the new build does not install over the previous release"; exit 1; }
echo "   $(version)"

echo "3) an APK signed only with the old public key, over the new build (must be refused)"
"$bt/apksigner" sign --ks android/app/micbridge-dev.jks --ks-pass pass:micbridge \
  --ks-key-alias micbridge --key-pass pass:micbridge --out /tmp/old-key.apk "$unsigned"
out=$(adb install -r /tmp/old-key.apk 2>&1 || true)
echo "$out" | tail -2
if [[ "$out" == *Success* ]]; then
  echo "::error::an APK signed with the old public key replaced the new build"
  exit 1
fi
[[ "$out" == *INSTALL_FAILED_UPDATE_INCOMPATIBLE* ]] || { echo "::error::refused, but not for its signature"; exit 1; }

echo "upgrade test: OK"

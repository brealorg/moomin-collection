#!/usr/bin/env bash
# Builds a signed release apk and publishes it as a GitHub release the in-app updater can find.
#
#   tools/release.sh <versionCode> <versionName> "<release notes>"
#   e.g. tools/release.sh 5 0.5-test "Price history chart, sharing fixes"
#
# Needs: ~/.mummi/signing.properties (release key), app/src/main/assets/update-token.txt (read-only
# token baked into the app so it can check for updates), and `gh` logged in.
set -euo pipefail
cd "$(dirname "$0")/.."
VC="${1:?versionCode}"; VN="${2:?versionName}"; NOTES="${3:-Release $VN}"

[ -f app/src/main/assets/update-token.txt ] || { echo "Missing app/src/main/assets/update-token.txt: without it the app cannot check for updates."; exit 1; }
if [ -f app/src/main/assets/api-key.txt ]; then
  grep -q '^sk-ant-' app/src/main/assets/api-key.txt || { echo "app/src/main/assets/api-key.txt does not look like an Anthropic key (sk-ant-...)."; exit 1; }
  grep -qi 'faketest' app/src/main/assets/api-key.txt && { echo "api-key.txt holds a test key; put the real key there before releasing."; exit 1; }
else
  echo "note: no app/src/main/assets/api-key.txt, so this build has no built-in API key (users must paste their own)."
fi
[ -f "$HOME/.mummi/signing.properties" ] || { echo "Missing ~/.mummi/signing.properties (release signing key)."; exit 1; }
git diff --quiet && git diff --cached --quiet || { echo "Commit your changes first (the release is tagged from main)."; exit 1; }
CURRENT=$(grep -oE 'appVersionCode"\) as String\?\)\?\.toInt\(\) \?: [0-9]+' app/build.gradle.kts | grep -oE '[0-9]+$' || echo 0)
[ "$VC" -gt "$CURRENT" ] || echo "note: versionCode $VC is not higher than the default in build.gradle.kts ($CURRENT); bump the default too."

./gradlew :app:assembleRelease -PappVersionCode="$VC" -PappVersionName="$VN"
APK=app/build/outputs/apk/release/app-release.apk
[ -f "$APK" ] || { echo "No signed apk produced (got: $(ls app/build/outputs/apk/release))"; exit 1; }

# the release must carry the release key, not the debug key
APKSIGNER=$(ls "$ANDROID_HOME"/build-tools/*/apksigner | sort -V | tail -1)
FP=$("$APKSIGNER" verify --print-certs "$APK" | grep -i "SHA-256 digest" | head -1 | awk '{print $NF}')
EXPECT=$(keytool -list -v -keystore "$HOME/.mummi/moomin-release.jks" -alias moomin -storepass "$(grep ^storePassword "$HOME/.mummi/signing.properties" | cut -d= -f2)" 2>/dev/null | grep "SHA256:" | head -1 | awk '{print $2}' | tr -d ':' | tr 'A-Z' 'a-z')
[ "$FP" = "$EXPECT" ] || { echo "Signature check FAILED (apk $FP, expected $EXPECT)"; exit 1; }
unzip -l "$APK" | grep -q "update-dev.json" && { echo "Refusing to release: test config update-dev.json is inside the apk"; exit 1; }

mkdir -p dist
OUT="dist/moomin-collection-$VN.apk"; cp "$APK" "$OUT"
SHA=$(sha256sum "$OUT" | cut -d' ' -f1)
printf '{"versionCode":%s,"versionName":"%s","apk":"moomin-collection-%s.apk","sha256":"%s"}\n' "$VC" "$VN" "$VN" "$SHA" > dist/update.json

git push -q origin main
gh release create "v$VN" "$OUT" dist/update.json --title "Moomin Collection $VN" --notes "$NOTES" --target main
echo "Released v$VN ($SHA)"

#!/usr/bin/env bash
# Builds the official Lumi and publishes it as the newest update. Phones that have Lumi find it by themselves.
#   bash tools/publish_update.sh "What's new, one or two short lines"
# This is for the official app only. Copies you build from the source don't update themselves.
# Raise versionCode and versionName in app/build.gradle.kts first. Needs keystore.properties, Node.js, Python 3 and the GitHub CLI.
set -euo pipefail
NOTES="${1:?Give the update notes in quotes}"
REPO="${REPO:-simpletoolsco/lumi}"          # updateFeed in keystore.properties points here
cd "$(dirname "$0")/.."
GH="$(command -v gh || echo "/c/Program Files/GitHub CLI/gh.exe")"
# Android refuses an update signed with a different key, so never publish one by accident.
[ -f keystore.properties ] || { echo "keystore.properties is missing, so this wouldn't be signed with the official key."; exit 1; }
# Without the address, phones that take this update would never find another one.
grep -q '^updateFeed=https://' keystore.properties || { echo "updateFeed is missing from keystore.properties."; exit 1; }
[ -z "$(git status --porcelain)" ] || { echo "Commit your changes first, so the public source matches the app."; exit 1; }
VC=$(grep -o '?: [0-9]*' app/build.gradle.kts | head -1 | tr -dc 0-9)
VN=$(grep -o 'versionName = "[^"]*"' app/build.gradle.kts | cut -d'"' -f2)
node tools/test_audience.mjs
node tools/test_vault.mjs
python -I tools/pack_engine.py engine app/src/main/assets/engine.zip
./gradlew --console=plain -q assembleRelease
mkdir -p releases; APK="releases/lumi-$VN.apk"
cp app/build/outputs/apk/release/app-release.apk "$APK"
SIZE=$(stat -c %s "$APK"); SHA=$(sha256sum "$APK" | cut -d' ' -f1)
node -e 'const [vc,vn,notes,apk,size,sha]=process.argv.slice(1);process.stdout.write(JSON.stringify({versionCode:+vc,versionName:vn,notes,apk,size:+size,sha256:sha},null,2))' \
  "$VC" "$VN" "$NOTES" "https://github.com/$REPO/releases/download/v$VN/lumi-$VN.apk" "$SIZE" "$SHA" > releases/version.json
[ "${DRY:-}" = 1 ] && { echo "Built Lumi $VN (code $VC, $SIZE bytes, $SHA). Nothing was published."; exit 0; }
"$GH" release create "v$VN" "$APK" releases/version.json --repo "$REPO" --title "Lumi $VN" --notes "$NOTES" --latest
echo "Published Lumi $VN (code $VC, $SIZE bytes)"

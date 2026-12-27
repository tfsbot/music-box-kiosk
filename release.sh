#!/usr/bin/env bash
# Makes dist/<version>/MusicBoxKiosk.zip, signed with release.jks (created on first use; back it up).
# Usage: ./release.sh
set -euo pipefail
cd "$(dirname "$0")"
V=$(grep -oE 'versionName="[^"]+' AndroidManifest.xml | cut -d'"' -f2); D="dist/$V"
[ ! -e "$D" ] || { echo "$D already exists. Raise the version in AndroidManifest.xml first."; exit 1; }
bash test.sh
mkdir -p "$D"
KEY=release APK="$D/MusicBoxKiosk.apk" bash build.sh
cp setup.sh setup.ps1 README.md LICENSE "$D/"
J=""; if [ -n "${JAVA_HOME:-}" ]; then J="$JAVA_HOME/bin/"; fi
(cd "$D" && "${J}jar" cfM MusicBoxKiosk.zip MusicBoxKiosk.apk setup.sh setup.ps1 README.md LICENSE)
echo "Made $D/MusicBoxKiosk.zip"

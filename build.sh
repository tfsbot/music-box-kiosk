#!/usr/bin/env bash
# Builds MusicBoxKiosk.apk without Gradle. Works in Git Bash, macOS and Linux.
# Needs JDK 17+ and the Android SDK with build-tools 34.0.0 and platform android-34.
# Usage: ./build.sh     (ANDROID_HOME and JAVA_HOME override the defaults)
#        KEY=name uses name.jks and name.pass instead of signing.*; APK=path changes the output file
set -euo pipefail
cd "$(dirname "$0")"
KEY=${KEY:-signing}; APK=${APK:-MusicBoxKiosk.apk}
X=""; case "$(uname -s)" in MINGW*|MSYS*) X=.exe ;; esac
if [ -z "${ANDROID_HOME:-}" ]; then
  for d in "${LOCALAPPDATA:-}/Android/Sdk" "$HOME/Library/Android/sdk" "$HOME/Android/Sdk"; do
    if [ -d "$d" ]; then ANDROID_HOME=$d; break; fi
  done
fi
BT="${ANDROID_HOME:?Set ANDROID_HOME to your Android SDK folder}/build-tools/34.0.0"
JAR="$ANDROID_HOME/platforms/android-34/android.jar"
[ -d "$BT" ] && [ -f "$JAR" ] || { echo "Missing SDK parts. Run: sdkmanager 'build-tools;34.0.0' 'platforms;android-34'"; exit 1; }
J=""; if [ -n "${JAVA_HOME:-}" ]; then J="$JAVA_HOME/bin/"; fi
command -v "${J}javac$X" >/dev/null || { echo "JDK 17 or newer not found. Set JAVA_HOME."; exit 1; }

mkdir -p build; OUT=$(mktemp -d build/XXXXXX); mkdir "$OUT/classes"   # fresh folder each time
"$BT/aapt2$X" compile --dir res -o "$OUT/res.zip"
"$BT/aapt2$X" link -o "$OUT/base.apk" -I "$JAR" --manifest AndroidManifest.xml "$OUT/res.zip"
"${J}javac$X" -nowarn -Xlint:-options -source 8 -target 8 -encoding UTF-8 -bootclasspath "$JAR" \
  -cp "$BT/core-lambda-stubs.jar" -d "$OUT/classes" src/com/musicbox/kiosk/*.java
"${J}jar$X" cf "$OUT/classes.jar" -C "$OUT/classes" .
"${J}java$X" -cp "$BT/lib/d8.jar" com.android.tools.r8.D8 --release --min-api 29 --lib "$JAR" --output "$OUT" "$OUT/classes.jar"
(cd "$OUT" && "$BT/aapt$X" add base.apk classes.dex >/dev/null)
"$BT/zipalign$X" -f 4 "$OUT/base.apk" "$OUT/aligned.apk"

# First build makes a signing key with a random password. Both files stay out of git. BACK THEM UP:
# phones only accept updates signed with the same key.
if [ ! -f $KEY.jks ]; then
  od -An -N16 -tx1 /dev/urandom | tr -d ' \n' > $KEY.pass
  "${J}keytool$X" -genkeypair -keystore $KEY.jks -storepass:file $KEY.pass -alias k \
    -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Music Box Kiosk" 2>/dev/null
  echo "Made a new signing key: back up $KEY.jks and $KEY.pass"
fi
"${J}java$X" -jar "$BT/lib/apksigner.jar" sign --ks $KEY.jks --ks-pass file:$KEY.pass \
  --v4-signing-enabled false --min-sdk-version 29 --out "$APK" "$OUT/aligned.apk"
"${J}java$X" -jar "$BT/lib/apksigner.jar" verify --min-sdk-version 29 "$APK"
echo "Built $APK"

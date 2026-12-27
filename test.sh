#!/usr/bin/env bash
# Tests the PIN rules on this computer, no phone needed. Usage: ./test.sh
set -euo pipefail
cd "$(dirname "$0")"
if [ -z "${ANDROID_HOME:-}" ]; then
  for d in "${LOCALAPPDATA:-}/Android/Sdk" "$HOME/Library/Android/sdk" "$HOME/Android/Sdk"; do
    if [ -d "$d" ]; then ANDROID_HOME=$d; break; fi
  done
fi
JAR="${ANDROID_HOME:?Set ANDROID_HOME to your Android SDK folder}/platforms/android-34/android.jar"
J=""; if [ -n "${JAVA_HOME:-}" ]; then J="$JAVA_HOME/bin/"; fi
S=:; case "$(uname -s)" in MINGW*|MSYS*) S=";"; JAR=$(cygpath -m "$JAR") ;; esac
mkdir -p build; OUT=$(mktemp -d build/XXXXXX)
"${J}javac" -encoding UTF-8 -cp "$JAR" -d "$OUT" src/com/musicbox/kiosk/Pin.java test/PinTest.java
MSYS2_ARG_CONV_EXCL="*" "${J}java" -cp "$OUT$S$JAR" com.musicbox.kiosk.PinTest

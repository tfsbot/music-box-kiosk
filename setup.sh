#!/usr/bin/env bash
# Installs Music Box Kiosk on the phone plugged in over USB and makes it the device owner.
# Usage: ./setup.sh [--no-cellular]      (ADB=/path/to/adb overrides the default)
set -euo pipefail
cd "$(dirname "$0")"
export MSYS_NO_PATHCONV=1   # stops Git Bash rewriting Android paths
NOCELL=0
case "${1:-}" in "") ;; --no-cellular) NOCELL=1 ;; *) echo "Usage: ./setup.sh [--no-cellular]"; exit 2 ;; esac
die(){ echo "STOP: $*" >&2; exit 1; }
if [ -z "${ADB:-}" ]; then
  for a in "$(command -v adb || true)" "${ANDROID_HOME:-}/platform-tools/adb" "${LOCALAPPDATA:-}/Android/Sdk/platform-tools/adb.exe" \
    "$HOME/Library/Android/sdk/platform-tools/adb" "$HOME/Android/Sdk/platform-tools/adb"; do
    if [ -n "$a" ] && [ -x "$a" ]; then ADB=$a; break; fi
  done
fi
[ -n "${ADB:-}" ] || die "adb not found. Install Android platform-tools."
sh_(){ "$ADB" shell "$@" </dev/null | tr -d '\r'; }
APK=MusicBoxKiosk.apk; PKG=com.musicbox.kiosk
[ -f $APK ] || die "$APK not found. Run ./build.sh first."
N=$("$ADB" devices | tr -d '\r' | grep -c "$(printf '\tdevice$')" || true)
[ "$N" = 1 ] || die "Need exactly one phone with USB debugging allowed, found $N."
[ "$(sh_ getprop ro.build.version.sdk)" -ge 29 ] || die "Android 10 or newer is needed."

OWNER=$(sh_ dpm list-owners || true)
case "$OWNER" in
  *"$PKG"*) echo "Already set up: updating the app." ;;
  *DeviceOwner*) die "Another app already manages this phone." ;;
  *) case "$(sh_ dumpsys account)" in *'Account {'*)
       die "The phone has accounts on it. Factory reset it and skip adding any account, then try again." ;;
     esac ;;
esac
"$ADB" install -r $APK || die "Install failed. If Play Protect asks, allow it on the phone and run this again."
case "$OWNER" in *"$PKG"*) ;; *) sh_ dpm set-device-owner $PKG/.Admin || true ;; esac
case "$(sh_ dpm list-owners || true)" in *"$PKG"*) ;; *) die "Android refused to make Music Box the device owner." ;; esac

# Holding the power button often opens an assistant, which the lockdown blocks. Show the power menu instead.
sh_ settings put global power_button_long_press 1
if [ $NOCELL = 1 ]; then
  # Airplane mode, then Wi-Fi and Bluetooth back on. The phone cannot reach emergency services like this.
  sh_ settings put global airplane_mode_radios cell
  sh_ svc data disable
  sh_ cmd connectivity airplane-mode enable
  sleep 5
  sh_ svc wifi enable
  sh_ svc bluetooth enable || true
  [ "$(sh_ settings get global airplane_mode_on)" = 1 ] || die "Cellular could not be switched off."
  echo "Cellular is off. Do not rely on this phone for emergency calls."
fi
sh_ am start -n $PKG/.Home >/dev/null
echo "Done. On the phone: connect Wi-Fi, sign in, pair the speaker, then tap the red bar to lock."

#!/usr/bin/env bash
# Makes "Nyota night sky" the screensaver on a TV over adb, and grants Nyota the permission to
# manage it itself. Run after sideloading the app.
#
#   scripts/enable-screensaver.sh                 # the only connected device
#   scripts/enable-screensaver.sh 192.168.1.50:5555   # a specific device (adb -s)
set -euo pipefail

PKG="com.nyota.tv"
COMPONENT="$PKG/.dream.NyotaDreamService"

ADB=(adb)
if [[ $# -ge 1 ]]; then ADB=(adb -s "$1"); fi

"${ADB[@]}" get-state >/dev/null

# Optional: lets Nyota re-apply its own screensaver later without asking.
if ! "${ADB[@]}" shell pm grant "$PKG" android.permission.WRITE_SECURE_SETTINGS 2>/dev/null; then
  echo "note: could not grant WRITE_SECURE_SETTINGS (is Nyota TV installed?); continuing"
fi

"${ADB[@]}" shell settings put secure screensaver_components "$COMPONENT"
"${ADB[@]}" shell settings put secure screensaver_enabled 1

echo "screensaver_components = $("${ADB[@]}" shell settings get secure screensaver_components | tr -d '\r')"
echo "screensaver_enabled    = $("${ADB[@]}" shell settings get secure screensaver_enabled | tr -d '\r')"
echo "Done. Nyota TV will not ask about the screensaver on this TV."

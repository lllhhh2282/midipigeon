# Copyright (C) 2026 GeekPigeon
#!/usr/bin/env bash
# scripts/smoke.sh — one-command device smoke test.
#
#   ./scripts/smoke.sh [path-to-app-debug.apk]
#
# Requires a device/emulator connected via adb. Installs the debug APK,
# runs DiagnoseActivity (which self-runs all checks), also fires the
# RUN_ALL broadcast, then dumps the MidiPigeonDiag logcat lines and exits
# non-zero if any check reported FAIL.
#
# Note: the debug build carries applicationIdSuffix ".debug".
set -u

PKG="io.geekpigeon.midiplayer.debug"
# Component: applicationId (with .debug suffix) / fully-qualified class
# (namespace io.geekpigeon.midiplayer + .debug.DiagnoseActivity).
DIAG="$PKG/io.geekpigeon.midiplayer.debug.DiagnoseActivity"
ACTION_RUN_ALL="io.geekpigeon.midiplayer.debug.RUN_ALL"
TAG="MidiPigeonDiag"

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
APK_DIR="$ROOT/app/build/outputs/apk/debug"
APK="${1:-}"
ADB="${ADB:-adb}"
WAIT_SECONDS="${SMOKE_WAIT:-60}"

fail() { echo "smoke: ERROR: $*" >&2; exit 2; }

command -v "$ADB" >/dev/null 2>&1 || fail "adb not found in PATH (set ADB=/path/to/adb)"
if [ -n "$APK" ] && [ ! -f "$APK" ]; then
  fail "APK not found: $APK (build it with: ./gradlew :app:assembleDebug)"
fi

"$ADB" wait-for-device

if [ -z "$APK" ]; then
  DEVICE_ABI="$("$ADB" shell getprop ro.product.cpu.abi 2>/dev/null | tr -d '\r')"
  for cand in "${DEVICE_ABI:+$APK_DIR/app-${DEVICE_ABI}-debug.apk}" "$APK_DIR/app-universal-debug.apk" "$APK_DIR/app-debug.apk"; do
    if [ -n "$cand" ] && [ -f "$cand" ]; then
      APK="$cand"
      break
    fi
  done
  [ -n "$APK" ] || fail "No debug APK found under $APK_DIR (device ABI: ${DEVICE_ABI:-unknown}; build with: ./gradlew :app:assembleDebug)"
fi

echo "smoke: installing $APK"
"$ADB" install -r "$APK" || fail "adb install failed"

echo "smoke: starting DiagnoseActivity + broadcasting RUN_ALL"
"$ADB" shell am start -n "$DIAG"
"$ADB" shell am broadcast -a "$ACTION_RUN_ALL"

echo "smoke: waiting ${WAIT_SECONDS}s for checks to finish"
sleep "$WAIT_SECONDS"

LOG="$("$ADB" logcat -d -s "$TAG")"
echo "$LOG" | tail -50

# Verdict: a summary line exists and no FAIL lines are present.
echo "$LOG" | grep -q '"summary"' || fail "no summary line in logcat — diagnose did not run"
if echo "$LOG" | grep -q '"result":"FAIL"'; then
  echo "smoke: FAIL — see logcat lines above" >&2
  "$ADB" uninstall "$PKG" >/dev/null 2>&1
  exit 1
fi
echo "smoke: $(echo "$LOG" | grep '"summary"' | tail -1)"
"$ADB" uninstall "$PKG" || fail "adb uninstall failed"
echo "smoke: OK"

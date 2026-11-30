# Copyright (C) 2026 GeekPigeon
#!/usr/bin/env bash
# scripts/emulator_test.sh — self-service instrumented smoke test on a headless
# emulator (plan §13.3, task T1.3 W-int).
#
#   ./scripts/emulator_test.sh
#
# Pipeline:
#   resolve Android SDK -> verify sdkmanager/emulator/adb exist
#   -> resolve a system image (env SYSTEM_IMAGE, else prefer an installed
#      16KB image, else the newest installed one)
#   -> create the AVD if missing (env AVD_NAME, DEVICE_ID)
#   -> boot headless (-no-window -no-snapshot -no-boot-anim; -no-audio via NO_AUDIO=1)
#   -> ./gradlew :app:connectedDebugAndroidTest
#   -> collect JUnit XML + logcat (MidiPigeonSmoke/MidiPigeonDiag) into
#      build/reports/emulator-test/
#   -> kill the emulator (always, via trap) and exit with the test result.
#
# Useful env knobs:
#   SYSTEM_IMAGE   e.g. system-images;android-35;google_apis;x86_64 (strict: must
#                  be installed; when unset the script auto-picks an installed one)
#   AVD_NAME       default midipigeon_smoke
#   DEVICE_ID      avdmanager device profile, default pixel_7
#   API_EMU_PORT   default 5554
#   BOOT_TIMEOUT   seconds, default 420
#   NO_AUDIO=1     pass -no-audio to the emulator
#   CHECK_ONLY=1   validate SDK/tools/image/AVD then exit 0 without booting
#   ALLOW_OTHER_DEVICES=1  don't fail when extra devices are connected
set -u

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
OUT_DIR="$ROOT/build/reports/emulator-test"
EMULATOR_SERIAL="emulator-${API_EMU_PORT:-5554}"
AVD_NAME="${AVD_NAME:-midipigeon_smoke}"
DEVICE_ID="${DEVICE_ID:-pixel_7}"
BOOT_TIMEOUT="${BOOT_TIMEOUT:-420}"
GRADLE_TASK="${GRADLE_TASK:-:app:connectedDebugAndroidTest}"

log()  { echo "emulator_test: $*"; }
fail() { echo "emulator_test: ERROR: $*" >&2; exit 2; }

# ---------------------------------------------------------------- SDK resolve
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
if [ -z "$SDK" ]; then
  for c in "$HOME/AppData/Local/Android/Sdk" "$HOME/Android/Sdk" /opt/android-sdk "$HOME/Library/Android/sdk"; do
    [ -d "$c" ] && { SDK="$c"; break; }
  done
fi
[ -n "$SDK" ] && [ -d "$SDK" ] || fail "Android SDK not found.
  Install Android Studio or cmdline-tools, then set ANDROID_HOME.
  cmdline-tools: https://developer.android.com/studio#command-tools"
log "SDK: $SDK"

# Locate a tool, tolerating Windows .bat/.cmd wrappers under Git Bash.
find_tool() {
  local name="$1" rel dir base
  for rel in "$2" "$3"; do
    [ -n "$rel" ] || continue
    dir="$SDK/$rel"
    [ -d "$dir" ] || continue
    for base in "$name" "$name.exe" "$name.bat" "$name.cmd"; do
      [ -f "$dir/$base" ] && { echo "$dir/$base"; return 0; }
    done
  done
  return 1
}

ADB="$(find_tool adb platform-tools "" || true)"
[ -n "$ADB" ] || fail "adb not found under $SDK/platform-tools.
  Install: $(basename "${SDK_MANAGER:-sdkmanager}") \"platform-tools\"
  (i.e. sdkmanager \"platform-tools\"), or install Android Studio."

SDK_MANAGER="$(find_tool sdkmanager cmdline-tools/latest/bin cmdline-tools/bin || true)"
[ -n "$SDK_MANAGER" ] || fail "sdkmanager not found under $SDK/cmdline-tools/latest/bin.
  Install cmdline-tools first: https://developer.android.com/studio#command-tools
  then: yes | sdkmanager --licenses && sdkmanager \"platform-tools\" \"emulator\""

EMULATOR_BIN="$(find_tool emulator emulator "" || true)"
[ -n "$EMULATOR_BIN" ] || fail "emulator binary not found under $SDK/emulator.
  Install: \"$SDK_MANAGER\" \"emulator\""

AVDMANAGER="$(find_tool avdmanager cmdline-tools/latest/bin cmdline-tools/bin || true)"
[ -n "$AVDMANAGER" ] || fail "avdmanager not found under $SDK/cmdline-tools/latest/bin."

installed_packages() {
  # Windows .bat output carries \r; strip it before pattern matching.
  "$SDK_MANAGER" --list_installed 2>/dev/null | tr -d '\r'
}

# ---------------------------------------------------------------- image resolve
if [ -n "${SYSTEM_IMAGE:-}" ]; then
  installed_packages | grep -qF "$SYSTEM_IMAGE" || fail "system image not installed: $SYSTEM_IMAGE
  Install it with:
    \"$SDK_MANAGER\" \"$SYSTEM_IMAGE\"
  Hint — list available images (incl. 16KB page-size ones for API 35+):
    \"$SDK_MANAGER\" --list | grep -i \"system-images\""
  IMAGE="$SYSTEM_IMAGE"
else
  IMAGE=""
  # Prefer an installed 16KB page-size image (plan §13.3), else newest installed.
  cand="$(ls -d "$SDK"/system-images/*/*/* 2>/dev/null | grep -i 16kb | sort | tail -1 || true)"
  [ -z "$cand" ] && cand="$(ls -d "$SDK"/system-images/*/*/* 2>/dev/null | sort | tail -1 || true)"
  [ -n "$cand" ] && IMAGE="$(echo "${cand#"$SDK"/}" | tr '/' ';')"
  [ -n "$IMAGE" ] || fail "no system image installed.
  Install one (16KB page-size image preferred for this project, plan §13.3), e.g.:
    \"$SDK_MANAGER\" \"system-images;android-35;google_apis;x86_64\"
  Hint — discover the exact 16KB image id:
    \"$SDK_MANAGER\" --list | grep -i \"16kb\""
  case "$IMAGE" in *16kb*|*16KB*) log "image: $IMAGE (16KB page-size)";; *) log "image: $IMAGE (no 16KB image installed; set SYSTEM_IMAGE for strict testing)";; esac
fi

# ---------------------------------------------------------------- AVD ensure
if ! "$AVDMANAGER" list avd 2>/dev/null | tr -d '\r' | grep -q "Name: $AVD_NAME\$"; then
  log "creating AVD '$AVD_NAME' (device $DEVICE_ID, image $IMAGE)"
  # 'echo no' answers the optional custom-hardware-profile prompt.
  echo no | "$AVDMANAGER" create avd -n "$AVD_NAME" -k "$IMAGE" -d "$DEVICE_ID" >/dev/null 2>&1 || fail "avdmanager create avd failed.
  Common cause: a Play Store image needs a Play-Store-capable device profile.
  Pick one with: \"$AVDMANAGER\" list device   (Play Store column = yes), then
    DEVICE_ID=<id> $0"
fi
log "AVD: $AVD_NAME"

[ "${CHECK_ONLY:-0}" = "1" ] && { log "CHECK_ONLY=1 — validation done, not booting."; exit 0; }

mkdir -p "$OUT_DIR"

# ------------------------------------------------------- other-device guard
EXTRA_DEVICES="$("$ADB" devices 2>/dev/null | awk -v keep="$EMULATOR_SERIAL" 'NR>1 && $1!="" && $1!=keep && $2=="device" {print $1}')"
if [ -n "$EXTRA_DEVICES" ] && [ "${ALLOW_OTHER_DEVICES:-0}" != "1" ]; then
  fail "other devices are connected; the test would run on them too:
$EXTRA_DEVICES
  Unplug them, or rerun with ALLOW_OTHER_DEVICES=1 to accept."
fi

# ---------------------------------------------------------------- boot
EMU_ARGS=(-avd "$AVD_NAME" -port "${API_EMU_PORT:-5554}" -no-window -no-snapshot
  -no-boot-anim -gpu swiftshader_indirect)
[ "${NO_AUDIO:-0}" = "1" ] && EMU_ARGS+=(-no-audio)
# shellcheck disable=SC2206
[ -n "${EXTRA_EMULATOR_ARGS:-}" ] && EMU_ARGS+=($EXTRA_EMULATOR_ARGS)

EMULATOR_PID=""
cleanup() {
  if [ -n "$EMULATOR_PID" ]; then
    log "stopping emulator ($EMULATOR_SERIAL)"
    "$ADB" -s "$EMULATOR_SERIAL" emu kill >/dev/null 2>&1 || kill "$EMULATOR_PID" >/dev/null 2>&1 || true
    EMULATOR_PID=""
  fi
}
trap cleanup EXIT

log "starting emulator: $EMULATOR_BIN ${EMU_ARGS[*]}"
"$EMULATOR_BIN" "${EMU_ARGS[@]}" >"$OUT_DIR/emulator.log" 2>&1 &
EMULATOR_PID=$!

log "waiting for $EMULATOR_SERIAL to come up (timeout ${BOOT_TIMEOUT}s)"
seen=0
for _ in $(seq 1 "$BOOT_TIMEOUT"); do
  if ! kill -0 "$EMULATOR_PID" 2>/dev/null; then
    echo "---- emulator.log tail ----" >&2; tail -30 "$OUT_DIR/emulator.log" >&2 || true
    fail "emulator process exited during boot (see $OUT_DIR/emulator.log)"
  fi
  state="$("$ADB" devices 2>/dev/null | grep "^$EMULATOR_SERIAL" | awk '{print $2}')"
  if [ "$state" = "device" ]; then
    boot="$("$ADB" -s "$EMULATOR_SERIAL" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')"
    if [ "$boot" = "1" ]; then seen=1; break; fi
  fi
  sleep 1
done
[ "$seen" = "1" ] || { tail -30 "$OUT_DIR/emulator.log" >&2 || true; fail "emulator did not finish booting in ${BOOT_TIMEOUT}s"; }
log "emulator booted"

# ---------------------------------------------------------------- run tests
log "running: ./gradlew $GRADLE_TASK"
set -o pipefail
( cd "$ROOT" && ./gradlew "$GRADLE_TASK" ) 2>&1 | tee "$OUT_DIR/gradle.log"
GRADLE_RC=${PIPESTATUS[0]}
set +o pipefail

"$ADB" -s "$EMULATOR_SERIAL" logcat -d -s MidiPigeonSmoke MidiPigeonDiag >"$OUT_DIR/logcat-smoke.txt" 2>&1 || true
"$ADB" -s "$EMULATOR_SERIAL" logcat -d -b crash >"$OUT_DIR/logcat-crash.txt" 2>&1 || true

XML_FOUND=0
while IFS= read -r xml; do
  cp "$xml" "$OUT_DIR/" && XML_FOUND=1
done < <(find "$ROOT/app/build/outputs/androidTest-results" -name 'TEST-*.xml' 2>/dev/null)

if [ "$GRADLE_RC" != "0" ]; then
  log "FAIL — gradle exited $GRADLE_RC (see $OUT_DIR/gradle.log)"
  exit 1
fi
[ "$XML_FOUND" = "1" ] || fail "gradle succeeded but no JUnit XML found under app/build/outputs/androidTest-results"
if grep -qE 'failures="[1-9]|errors="[1-9]' "$OUT_DIR"/TEST-*.xml; then
  grep -hE '<testcase|<failure|<error' "$OUT_DIR"/TEST-*.xml | head -20
  log "FAIL — test failures in JUnit XML (see $OUT_DIR)"
  exit 1
fi
log "PASS — results in $OUT_DIR (JUnit XML + logcat-smoke.txt + emulator.log)"
exit 0

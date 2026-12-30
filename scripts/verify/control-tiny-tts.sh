#!/usr/bin/env bash
set -euo pipefail

PKG="jp.poi.chibitts"
ACTIVITY="$PKG/.SettingsActivity"
ROOT_DIR="$(cd "$(dirname "$0")/../.." && pwd)"
ART_DIR="${TINY_TTS_ARTIFACTS:-$ROOT_DIR/artifacts/verify}"
STATE_DIR="$ART_DIR/_state"

adb_cmd() {
  if [ -n "${ANDROID_SERIAL:-}" ]; then
    adb -s "$ANDROID_SERIAL" "$@"
  else
    adb "$@"
  fi
}

need_device() {
  local count
  count="$(adb devices | awk 'NR>1 && $2=="device" {c++} END {print c+0}')"
  if [ "$count" -eq 0 ]; then
    echo "no authorized adb device online" >&2
    exit 2
  fi
  if [ "$count" -gt 1 ] && [ -z "${ANDROID_SERIAL:-}" ]; then
    echo "multiple devices online; set ANDROID_SERIAL" >&2
    exit 2
  fi
}

cmd_doctor() {
  need_device
  local serial api version engine default_synth
  serial="$(adb_cmd get-serialno)"
  api="$(adb_cmd shell getprop ro.build.version.sdk | tr -d '\r')"
  version="$(adb_cmd shell dumpsys package "$PKG" | grep -m1 versionName | tr -d '\r' || true)"
  engine="$(adb_cmd shell cmd package query-services -a android.intent.action.TTS_SERVICE 2>/dev/null | grep -c "$PKG" || true)"
  default_synth="$(adb_cmd shell settings get secure tts_default_synth | tr -d '\r')"
  echo "serial=$serial"
  echo "api=$api"
  echo "package_version=${version:-missing}"
  echo "tts_service_registered=$engine"
  echo "default_synth=${default_synth:-none}"
  if [ -z "$version" ]; then
    echo "not drivable: $PKG is not installed" >&2
    exit 1
  fi
  if [ "$engine" -lt 1 ]; then
    echo "not drivable: TTS_SERVICE not registered" >&2
    exit 1
  fi
  if [ "$api" != "31" ] && [ "$api" != "33" ]; then
    echo "warning: target device is API $api, expected 31 (phone) or 33 (waydroid)" >&2
  fi
  echo "drivable=yes"
}

cmd_install() {
  local apk="${1:?usage: install <apk>}"
  need_device
  adb_cmd install -r "$apk"
}

cmd_launch() {
  need_device
  adb_cmd shell am start -W -n "$ACTIVITY" >/dev/null
  echo "launched $ACTIVITY"
}

cmd_set_engine() {
  need_device
  mkdir -p "$STATE_DIR"
  if [ ! -f "$STATE_DIR/tts_default_synth.orig" ]; then
    adb_cmd shell settings get secure tts_default_synth | tr -d '\r' > "$STATE_DIR/tts_default_synth.orig"
  fi
  adb_cmd shell settings put secure tts_default_synth "$PKG"
  echo "default_synth=$(adb_cmd shell settings get secure tts_default_synth | tr -d '\r')"
}

cmd_dump_ui() {
  local out="${1:?usage: dump-ui <out.xml>}"
  need_device
  adb_cmd shell uiautomator dump /sdcard/tiny_tts_ui.xml >/dev/null
  adb_cmd exec-out cat /sdcard/tiny_tts_ui.xml > "$out"
  echo "$out"
}

cmd_tap() {
  local text="${1:?usage: tap <text>}"
  need_device
  local tmp coords
  tmp="$(mktemp)"
  adb_cmd shell uiautomator dump /sdcard/tiny_tts_ui.xml >/dev/null
  adb_cmd exec-out cat /sdcard/tiny_tts_ui.xml > "$tmp"
  coords="$(python3 - "$tmp" "$text" <<'PY'
import re, sys, xml.etree.ElementTree as ET
path, needle = sys.argv[1], sys.argv[2]
root = ET.parse(path).getroot()
for node in root.iter("node"):
    t = node.get("text", "") or node.get("content-desc", "")
    if needle in t:
        m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", node.get("bounds", ""))
        if m:
            x1, y1, x2, y2 = map(int, m.groups())
            print((x1 + x2) // 2, (y1 + y2) // 2)
            sys.exit(0)
sys.exit(1)
PY
)" || { rm -f "$tmp"; echo "text not found on screen: $text" >&2; exit 1; }
  rm -f "$tmp"
  adb_cmd shell input tap $coords
  echo "tapped '$text' at $coords"
}

cmd_screenshot() {
  local out="${1:?usage: screenshot <out.png>}"
  need_device
  mkdir -p "$(dirname "$out")"
  adb_cmd exec-out screencap -p > "$out"
  echo "$out"
}

cmd_logcat() {
  local out="${1:?usage: logcat <out.txt>}"
  need_device
  mkdir -p "$(dirname "$out")"
  adb_cmd logcat -d -v time -s ChibiTtsService:V AndroidRuntime:E > "$out"
  echo "$out"
}

cmd_meminfo() {
  local out="${1:?usage: meminfo <out.txt>}"
  need_device
  mkdir -p "$(dirname "$out")"
  adb_cmd shell dumpsys meminfo "$PKG" > "$out"
  echo "$out"
}

cmd_cleanup() {
  need_device
  adb_cmd shell am force-stop "$PKG" >/dev/null 2>&1 || true
  if [ -f "$STATE_DIR/tts_default_synth.orig" ]; then
    local orig
    orig="$(cat "$STATE_DIR/tts_default_synth.orig")"
    if [ -n "$orig" ] && [ "$orig" != "null" ]; then
      adb_cmd shell settings put secure tts_default_synth "$orig"
    fi
  fi
  rm -rf "$STATE_DIR"
  echo "cleanup done; evidence kept under $ART_DIR"
}

cmd_help() {
  cat <<'EOF'
usage: control-tiny-tts.sh <command> [args]
  doctor                  check device, package, engine registration
  install <apk>           install APK on the connected device
  launch                  open the settings screen
  set-engine              set jp.poi.chibitts as default TTS engine (saves original)
  dump-ui <out.xml>       dump current UI hierarchy
  tap <text>              tap the node whose text contains <text>
  screenshot <out.png>    capture screen
  logcat <out.txt>        dump ChibiTtsService logcat
  meminfo <out.txt>       dump package meminfo
  cleanup                 force-stop app, restore default engine, keep evidence
EOF
}

case "${1:-}" in
  doctor) shift; cmd_doctor "$@" ;;
  install) shift; cmd_install "$@" ;;
  launch) shift; cmd_launch "$@" ;;
  set-engine) shift; cmd_set_engine "$@" ;;
  dump-ui) shift; cmd_dump_ui "$@" ;;
  tap) shift; cmd_tap "$@" ;;
  screenshot) shift; cmd_screenshot "$@" ;;
  logcat) shift; cmd_logcat "$@" ;;
  meminfo) shift; cmd_meminfo "$@" ;;
  cleanup) shift; cmd_cleanup "$@" ;;
  *) cmd_help; exit 1 ;;
esac

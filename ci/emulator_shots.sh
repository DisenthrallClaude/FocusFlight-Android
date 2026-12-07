#!/usr/bin/env bash
# Full-flow capture on the CI emulator (SwiftShader GPU → Filament stays on its CPU fallback, MapLibre on GL):
# launches the demo autopilot, which walks P1 → P2 → P3 → P5 → P6/P7 → P8 → P9/P10 → P11 → landing by itself,
# records the screen and grabs a frame about every second.
set -x
mkdir -p shots/flow
PKG=com.focusflight.club
adb wait-for-device
adb shell settings put global hide_error_dialogs 1 || true
dismiss_anr() {
  # only pay for a uiautomator dump when a system dialog is actually up (dump waits for UI idle)
  adb shell dumpsys window | grep -qE "Application Not Responding|Application Error|isn't responding|keeps stopping" || return 0
  timeout 15 adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  adb pull /sdcard/ui.xml /tmp/ui.xml >/dev/null 2>&1
  XY=$(python3 - <<'PY'
import re
try: s = open("/tmp/ui.xml", encoding="utf-8").read()
except Exception: s = ""
if "responding" in s or "keeps stopping" in s:
    m = re.search(r'text="(Wait|Close app)"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', s)
    if m:
        a, b, c, d = map(int, m.groups()[1:])
        print((a + c) // 2, (b + d) // 2)
PY
)
  [ -n "$XY" ] && { echo "dismissing system dialog at $XY"; adb shell input tap $XY; }
}
sleep 20
dismiss_anr
adb shell wm size; adb shell wm density
adb install -r apk/app-debug.apk || exit 1
for p in ACCESS_FINE_LOCATION ACCESS_COARSE_LOCATION POST_NOTIFICATIONS; do adb shell pm grant $PKG android.permission.$p || true; done
adb shell cmd location set-location-enabled true || true
adb emu geo fix 114.9336 25.8292 || true
sleep 2
adb emu geo fix 114.9336 25.8292 || true
# warm-up launch so location + first-run sample data are in place, then stop
adb shell am start -W -n $PKG/.MainActivity
sleep 8
adb exec-out screencap -p > shots/warmup_p1.png
source ci/log_shots.sh
exit 0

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
adb shell am force-stop $PKG
sleep 1
adb logcat -c
# stream logcat to the runner so a frozen / dying emulator still leaves the full trace
adb logcat -v threadtime > shots/logcat_stream.txt 2>&1 &
LOGCAT=$!
adb shell screenrecord --time-limit 175 --bit-rate 6000000 --size 720x1600 /sdcard/flow.mp4 &
REC=$!
sleep 1
adb shell am start -W -n $PKG/.MainActivity --ez demo true
START=$(date +%s)
i=0
while [ $(( $(date +%s) - START )) -lt 165 ]; do
  T=$(( $(date +%s) - START ))
  timeout 10 adb exec-out screencap -p > shots/flow/f_$(printf %03d $i)_t${T}s.png
  i=$((i+1))
  [ $((i % 12)) -eq 0 ] && dismiss_anr
  sleep 0.4
done
wait $REC
timeout 60 adb pull /sdcard/flow.mp4 shots/flow.mp4 || true

# P4: lower half of Archive (demo ends on the Archive tab)
adb shell input swipe 540 1900 540 500 600
sleep 1.5; adb exec-out screencap -p > shots/p4_archive_lower.png
adb shell input swipe 540 1900 540 500 600
sleep 1.5; adb exec-out screencap -p > shots/p4_archive_lower2.png
timeout 30 adb shell dumpsys notification --noredact > shots/notifications.txt || true

# deterministic single-screen captures (see DebugShots.kt)
shot() {
  adb shell am force-stop $PKG; sleep 1
  adb shell am start -W -n $PKG/.MainActivity --es shot "$1" >/dev/null
  sleep ${3:-7}
  dismiss_anr
  adb exec-out screencap -p > "shots/$2.png"
}
mkdir -p shots/extra
for c in harbor isles delta bay; do shot "city:$c:7.6" "extra/city_$c" 9; done
shot "city:harbor:4.6" "extra/city_harbor_climb" 9
shot "city:delta:10.6" "extra/city_delta_handover" 9
shot "tear:0.35" "extra/tear_35" 5
shot "tear:0.75" "extra/tear_75" 5
shot "fall:0.25" "extra/fall_25" 5
shot "fall:0.6" "extra/fall_60" 5
shot "p6" "extra/p6_pass" 5
shot "window:Clouds" "extra/window_clouds" 9
shot "window:Rainbow" "extra/window_rainbow" 9
shot "window:City:delta" "extra/window_city" 9
adb shell am force-stop $PKG
timeout 60 adb logcat -d > shots/logcat.txt
timeout 30 adb shell dumpsys gfxinfo $PKG > shots/gfxinfo.txt || true
exit 0

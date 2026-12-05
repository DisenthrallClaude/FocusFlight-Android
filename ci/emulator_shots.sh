#!/usr/bin/env bash
# Real-device-like capture on the CI emulator: Filament globe, intro motion, drag, tab switching.
set -x
mkdir -p shots
PKG=com.focusflight.club
adb wait-for-device
adb shell wm size; adb shell wm density
adb install -r apk/app-debug.apk || exit 1
adb shell pm grant $PKG android.permission.ACCESS_FINE_LOCATION
adb shell pm grant $PKG android.permission.ACCESS_COARSE_LOCATION
adb shell cmd location set-location-enabled true || true
adb emu geo fix 114.9336 25.8292 || true
sleep 2
adb emu geo fix 114.9336 25.8292 || true
adb logcat -c
adb shell screenrecord --time-limit 40 --bit-rate 8000000 /sdcard/intro.mp4 &
REC=$!
sleep 1
adb shell am start -W -n $PKG/.MainActivity
sleep 3;  adb exec-out screencap -p > shots/emu_01_t3s.png
sleep 4;  adb exec-out screencap -p > shots/emu_02_t7s.png
sleep 6;  adb exec-out screencap -p > shots/emu_03_p1_settled.png
wait $REC
adb pull /sdcard/intro.mp4 shots/intro.mp4 || true
sleep 12; adb exec-out screencap -p > shots/emu_03b_p1_t27s.png
sleep 10; adb exec-out screencap -p > shots/emu_03c_p1_t37s.png

# drag the globe
adb shell input swipe 300 1300 900 1150 350
sleep 0.4; adb exec-out screencap -p > shots/emu_04_drag.png
sleep 7;   adb exec-out screencap -p > shots/emu_05_returned.png

tap_label() {
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  adb pull /sdcard/ui.xml shots/ui.xml >/dev/null 2>&1
  python3 - "$1" <<'PY'
import re, sys
s = open("shots/ui.xml", encoding="utf-8").read()
m = re.search(r'text="%s"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"' % re.escape(sys.argv[1]), s)
if m:
    a, b, c, d = map(int, m.groups())
    print((a + c) // 2, (b + d) // 2 - 30)
PY
}
XY=$(tap_label Stats); echo "stats at $XY"
[ -n "$XY" ] && adb shell input tap $XY
sleep 0.35; adb exec-out screencap -p > shots/emu_06_to_stats_midway.png
sleep 2;    adb exec-out screencap -p > shots/emu_07_stats.png
XY=$(tap_label Archive); echo "archive at $XY"
[ -n "$XY" ] && adb shell input tap $XY
sleep 2;    adb exec-out screencap -p > shots/emu_08_archive.png
XY=$(tap_label Focus); echo "focus at $XY"
[ -n "$XY" ] && adb shell input tap $XY
sleep 3;    adb exec-out screencap -p > shots/emu_09_back_focus.png
adb logcat -d > shots/logcat.txt
adb shell dumpsys gfxinfo $PKG > shots/gfxinfo.txt || true
exit 0

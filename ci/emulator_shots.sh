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
# ---------------------------------------------------------------- real (non-demo) tap-through: P1 → P11
# Round 3 regression for "Board does nothing": every step is a real `adb input tap` / swipe. Targets are found
# from the debug build's FFTAP log (Modifier.tapProbe: on-screen centre of each key control), because
# uiautomator never gets an idle state while the moon / globe / cabin animate; uiautomator is the fallback.
mkdir -p shots/real
ui_xy() {
  local l; l=$(adb logcat -d -s FFTAP:I 2>/dev/null | grep -F " $1|" | tail -1 | sed 's/.*FFTAP: //')
  if [ -n "$l" ] && ! echo "$l" | grep -q '|gone'; then echo "$l" | awk -F'|' '{print $2, $3}'; return; fi
  timeout 12 adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  adb pull /sdcard/ui.xml /tmp/ui.xml >/dev/null 2>&1
  python3 - "$1" <<'PY'
import re, sys
want = sys.argv[1]
try: s = open("/tmp/ui.xml", encoding="utf-8", errors="ignore").read()
except Exception: s = ""
for m in re.finditer(r'<node [^>]*>', s):
    n = m.group(0)
    t = re.search(r' text="([^"]*)"', n); d = re.search(r'content-desc="([^"]*)"', n)
    if (t and t.group(1) == want) or (d and d.group(1) == want):
        b = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', n)
        if b:
            x0, y0, x1, y1 = map(int, b.groups()); print((x0 + x1) // 2, (y0 + y1) // 2); break
PY
}
wait_for() { local xy; for i in $(seq 1 ${2:-10}); do xy=$(ui_xy "$1"); [ -n "$xy" ] && { echo "$xy"; return 0; }; sleep 1.5; done; return 1; }
tap_text() { local xy; xy=$(wait_for "$1" ${2:-10})
  if [ -z "$xy" ]; then echo "REAL-FLOW: '$1' not found" | tee -a shots/real/log.txt; return 1; fi
  echo "REAL-FLOW: tap '$1' at $xy" | tee -a shots/real/log.txt; adb shell input tap $xy; }
snap() { adb exec-out screencap -p > "shots/real/$1.png"; echo "REAL-FLOW: shot $1" >> shots/real/log.txt; }
adb shell am force-stop $PKG; adb shell pm clear $PKG >/dev/null
for p in ACCESS_FINE_LOCATION ACCESS_COARSE_LOCATION POST_NOTIFICATIONS; do adb shell pm grant $PKG android.permission.$p || true; done
adb logcat -c
adb shell screenrecord --time-limit 170 --bit-rate 6000000 --size 720x1600 /sdcard/real.mp4 &
RREC=$!
adb shell am start -W -n $PKG/.MainActivity >/dev/null
wait_for "moon-gate" 12 >/dev/null; sleep 3; dismiss_anr; snap r00_gate
# a human-speed lift (0.9 s) — the frame loop is ~1 fps on SwiftShader, the gesture must survive coalesced events
adb shell input swipe 540 2120 540 1150 900 &
sleep 0.7; snap r01_gate_mid; wait
for k in 1 2; do
  if wait_for "Enter FocusFlight" 6 >/dev/null; then break; fi
  echo "REAL-FLOW: gate still closed, swiping again" >> shots/real/log.txt; adb shell input swipe 540 2120 540 1050 1200
done
sleep 2; snap r02_gate_open
tap_text "Enter FocusFlight"; sleep 5; snap r03_p1
tap_text "Start focus flight" 14; sleep 6; snap r04_p5
tap_text "Start Focus Flight" 14; sleep 4; snap r05_p6
tap_text "Check in" 12; sleep 3; snap r06_p7
sleep 2; TXY=$(wait_for "tear-line" 10); TY=$(echo $TXY | cut -d' ' -f2)
if [ -n "$TY" ]; then adb shell input swipe 70 $TY 1050 $TY 1600; echo "REAL-FLOW: tear swipe along perforation y=$TY" >> shots/real/log.txt; else echo "REAL-FLOW: tear line not found" >> shots/real/log.txt; fi
sleep 1.2; snap r07_p7_torn
wait_for "Continue" 14 >/dev/null; sleep 1; snap r08_p8
tap_text "Continue" 14; sleep 2; snap r09_p8_scenario
tap_text "Board" 10; sleep 2; snap r10_after_board
if tap_text "Not this time" 5; then echo "REAL-FLOW: airplane-mode sheet answered" >> shots/real/log.txt; fi
sleep 2; snap r11_p9
sleep 4; snap r12_p10
sleep 9; snap r13_p11
if wait_for "p11-time-remaining" 12 >/dev/null || [ -n "$(ui_xy 'Time Remaining')" ]; then echo "REAL-FLOW: RESULT PASS reached P11" | tee -a shots/real/log.txt; else echo "REAL-FLOW: RESULT FAIL no P11" | tee -a shots/real/log.txt; fi
sleep 2; snap r14_p11b
# round 4: P11 controls are one tap each — north-up, map-style strip, pick a style, back to follow, window
adb logcat -d -s FFPerf:I FFAudio:I > shots/real/perf_audio.txt 2>&1
if tap_text "p11-north" 8; then sleep 11; snap r14d_p11_north; fi
if tap_text "p11-map-style" 8; then sleep 4; snap r14e_p11_styles; fi
if tap_text "p11-look-Satellite" 8; then sleep 14; snap r14f_p11_satellite; fi
if tap_text "p11-follow" 8; then sleep 12; snap r14g_p11_follow; fi
if tap_text "p11-window" 8; then sleep 8; snap r14h_p11_window_switch; fi
if tap_text "p11-aircraft" 8; then sleep 2; fi
# round 4: daily limit is OFF for this release (FeatureFlags.DAILY_LIMIT=false) — step 1: two flights in a row are
# never blocked; step 2 (below, debug launch extra dailyLimit=true): the quota sheet still renders correctly
tap_text "Pause" 8; sleep 2; snap r14a_paused
if tap_text "End Flight" 8; then sleep 1.5; tap_text "Tap again to end the flight" 6; sleep 6; fi
if tap_text "Done" 10; then sleep 3; fi
snap r14b_ended
tap_text "Start focus flight" 10; sleep 6; tap_text "Start Focus Flight" 10; sleep 4; tap_text "Check in" 10; sleep 3
sleep 2; TXY=$(wait_for "tear-line" 8); TY=$(echo $TXY | cut -d' ' -f2); [ -n "$TY" ] && adb shell input swipe 70 $TY 1050 $TY 1600
wait_for "Continue" 14 >/dev/null; sleep 1; tap_text "Continue" 6; sleep 2; tap_text "Board" 8; sleep 2
tap_text "Not this time" 4 || true
sleep 3; snap r15_second_flight
if wait_for "quota-sheet" 4 >/dev/null; then echo "REAL-FLOW: LIMIT-OFF FAIL quota sheet shown with the flag off" | tee -a shots/real/log.txt
elif wait_for "p11-time-remaining" 30 >/dev/null || wait_for "Pause" 6 >/dev/null; then echo "REAL-FLOW: LIMIT-OFF PASS second flight boarded" | tee -a shots/real/log.txt
else echo "REAL-FLOW: LIMIT-OFF UNKNOWN (no quota sheet, P11 not confirmed)" | tee -a shots/real/log.txt; fi
snap r16_second_flight_p11
adb logcat -d -s FFTAP:I > shots/real/fftap.txt 2>&1
kill -INT $RREC 2>/dev/null; sleep 3; timeout 60 adb pull /sdcard/real.mp4 shots/real/real.mp4 || true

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
shot "moon:0" "extra/moon_gate" 6
shot "moon:0.5" "extra/moon_mid" 6
shot "moon:1" "extra/moon_open" 8
shot "moon:vortex" "extra/moon_vortex" 6
# round 4: tiers (forced) — low tier gate is the static moon, medium is half-res AGSL
shot_t() { adb shell am force-stop $PKG; sleep 1; adb shell am start -W -n $PKG/.MainActivity --es shot "$1" --es tier "$3" >/dev/null; sleep ${4:-7}; dismiss_anr; adb exec-out screencap -p > "shots/$2.png"; }
shot_t "moon:0" "extra/moon_low" Low 6
shot_t "moon:1" "extra/moon_open_low" Low 8
shot_t "moon:0" "extra/moon_medium" Medium 6
shot_t "window:Clouds" "extra/window_clouds_high" High 10
shot "letter:0" "extra/letter_0" 4
shot "letter:1" "extra/letter_1" 4
shot "letter:2" "extra/letter_2" 4
shot "letter:3" "extra/letter_3" 4
shot "route:KWE:CAN" "extra/route_short" 12
shot "route:PEK:LHR" "extra/route_intercontinental" 12
shot "route:SFO:HND" "extra/route_pacific" 12
shot "settings" "extra/settings" 6
adb shell input swipe 540 1900 540 700 600; sleep 1.5; adb exec-out screencap -p > shots/extra/settings_2.png
adb shell input swipe 540 1900 540 700 600; sleep 1.5; adb exec-out screencap -p > shots/extra/settings_3.png
shot "glass" "extra/glass" 5
shot "seat:Economy:19D" "extra/seat_economy" 5
shot "seat:Premium:15D" "extra/seat_premium" 5
shot "seat:Business:8D" "extra/seat_business" 5
shot "seat:First:1E" "extra/seat_first" 5
shot "archive" "extra/archive_letter" 6
shot "member" "extra/member_card" 6
shot "quota" "extra/quota" 4
# daily-limit flag forced on (debug only): board twice → the quota sheet
adb shell am force-stop $PKG; sleep 1; adb shell am start -W -n $PKG/.MainActivity --ez dailyLimit true --es shot quota >/dev/null; sleep 4; adb exec-out screencap -p > shots/extra/quota_flag_on.png
for g in 0 1 2 3 4; do shot "globe:$g" "extra/globe_$g" 9; done
shot "globe:0:0.75" "extra/globe_zoom_min" 9
shot "globe:0:2.6" "extra/globe_zoom_max" 9
shot "map:Satellite" "extra/map_satellite" 14
shot "map:Streets" "extra/map_streets" 14
shot "map:Graphite" "extra/map_graphite" 14
# round 4: Chinese UI (Lishu / 刀隶体 as the default font) — home, gate, settings (quality, font, white noise)
shot_l() { adb shell am force-stop $PKG; sleep 1; adb shell am start -W -n $PKG/.MainActivity --es shot "$1" --es lang zh >/dev/null; sleep ${3:-7}; dismiss_anr; adb exec-out screencap -p > "shots/$2.png"; }
mkdir -p shots/zh
shot_l "home" "zh/home" 12
shot_l "moon:0" "zh/moon_gate" 7
shot_l "moon:1" "zh/moon_open" 9
shot_l "settings" "zh/settings" 7
for k in 2 3 4 5; do adb shell input swipe 540 1900 540 800 700; sleep 1.5; adb exec-out screencap -p > shots/zh/settings_$k.png; done
shot_l "letter:0" "zh/letter_0" 4
shot_l "letter:1" "zh/letter_1" 4
shot_l "letter:2" "zh/letter_2" 4
shot_l "letter:3" "zh/letter_3" 4
shot_l "seat:Economy:19D" "zh/seat_economy" 5
shot_l "route:PEK:LHR" "zh/route_intercontinental" 12
shot_l "globe:0:0.75" "zh/globe_zoom_min" 9
shot_l "map:Graphite" "zh/map_graphite" 14
adb shell am force-stop $PKG; sleep 1; adb shell am start -W -n $PKG/.MainActivity --es shot settings --es lang en >/dev/null; sleep 3
source ci/log_shots.sh
adb shell am force-stop $PKG
timeout 60 adb logcat -d > shots/logcat.txt
timeout 30 adb shell dumpsys gfxinfo $PKG > shots/gfxinfo.txt || true
exit 0

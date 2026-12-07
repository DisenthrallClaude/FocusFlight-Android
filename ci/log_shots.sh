# round 4 FLIGHT LOG layout + detail map checks (zh / en, font scale 1.0 / 1.3) — sourced by emulator_shots.sh
mkdir -p shots/log
logshot() { adb shell am force-stop $PKG; sleep 1; adb shell am start -W -n $PKG/.MainActivity --es shot "$1" >/dev/null; sleep ${3:-6}; adb exec-out screencap -p > "shots/log/$2.png"; }
for fs in 1.0 1.3; do
  adb shell settings put system font_scale $fs
  for lang in zh en; do
    logshot "log:card:$lang" "card_${lang}_fs$fs" 6
    logshot "log:folder:$lang" "folder_${lang}_fs$fs" 7
    logshot "log:fan:$lang" "fan_${lang}_fs$fs" 7
    logshot "log:detail:$lang" "detail_${lang}_fs$fs" 12
  done
done
adb shell settings put system font_scale 1.0

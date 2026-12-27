#!/bin/bash
# Installs the app on the build's virtual phone, uses it like a player and saves pictures and errors.
O=/tmp/result
P=al.overboost.x
BT=$(ls -d $ANDROID_HOME/build-tools/* | tail -1)
keytool -genkeypair -keystore /tmp/t.jks -storepass testtest -alias t -keyalg RSA -validity 9 -dname CN=test
$BT/apksigner sign --ks /tmp/t.jks --ks-pass pass:testtest --out /tmp/t.apk $O/OverBoostX-unsigned.apk
adb install -r /tmp/t.apk > $O/test.log 2>&1
adb logcat -c
adb shell settings put global hide_error_dialogs 1
adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS >/dev/null 2>&1; sleep 20
shot() { adb exec-out screencap -p > $O/$1.png; }
page() { adb shell am start -S -n $P/.MainActivity --ei tab $1 >/dev/null; sleep 5; }
tap() { # taps the n-th thing with this text
  adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb pull /sdcard/u.xml /tmp/u.xml >/dev/null 2>&1
  XY=$(python3 - "$1" "${2:-0}" <<'PY'
import re,sys
s=open('/tmp/u.xml').read()
m=[x for x in re.findall(r'text="([^"]*)"[^>]*?bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',s) if x[0]==sys.argv[1]]
n=int(sys.argv[2])
print((int(m[n][1])+int(m[n][3]))//2,(int(m[n][2])+int(m[n][4]))//2) if len(m)>n else print('')
PY
)
  if [ -n "$XY" ]; then echo "tap $1: $XY" >> $O/test.log; adb shell input tap $XY; else echo "NOT FOUND: $1" >> $O/test.log; fi
  sleep 2
}
state() { echo "$1: zen=$(adb shell settings get global zen_mode) $(adb shell dumpsys content | grep -m1 -i 'auto sync')" >> $O/test.log; }

page 0; sleep 3; shot 01-home-empty
( bash test/game.sh com.dts.freefireth "Free Fire" "#FF8A1F" game
  bash test/game.sh org.example.racer "Night Racer" "#19C37D" game
  bash test/game.sh com.example.pubgregional "PUBG Mobile Lite Test" "#E0B020" game
  bash test/game.sh org.example.notes "Plain Notes" "#D83A6A" "" ) >> $O/test.log 2>&1
adb shell appops set $P SYSTEM_ALERT_WINDOW allow
adb shell cmd notification allow_dnd $P
adb shell pm grant $P android.permission.POST_NOTIFICATIONS
page 0; sleep 3; shot 02-home
page 6; shot 03-library
adb shell input swipe 540 1900 540 600 300; sleep 2; shot 04-library-b
page 6; tap "Add a game"; sleep 3; shot 05-add
adb shell input tap 540 420; sleep 1; adb shell input text notes; sleep 2; shot 06-search
adb shell input keyevent BACK; sleep 1
tap "Add"; sleep 2; shot 07-added
tap "Remove" 1; shot 08-remove; tap "Remove from library"; sleep 2; shot 09-removed
page 4; shot 10-profiles
tap "Battery saver"; shot 11-battery
for k in 1 2 3; do adb shell input swipe 540 1700 540 500 300; sleep 1; done
tap "Save"; sleep 1; shot 12-setups
page 2; shot 13-gpu; adb shell input swipe 540 1700 540 700 300; sleep 2; shot 14-gpu-b
page 5; shot 15-settings
page 3; shot 16-performance
page 1; shot 17-touch
page 6; state before; tap "PLAY" 0; sleep 3; shot 18-playing
sleep 4
for k in 1 2 3; do adb shell input tap 2392 540; done; adb shell input tap 1500 700; sleep 1; shot 19-taps
state during
adb shell am start -n $P/.MainActivity >/dev/null; sleep 5; shot 20-session
adb shell input tap 540 2010; sleep 3; shot 21-ended
state after
page 6; tap "PLAY" 1; sleep 3; shot 23-second-game; sleep 3; state second-game
adb shell am start -n $P/.MainActivity >/dev/null; sleep 3
adb shell input keyevent BACK; sleep 3; shot 24-home-session
adb shell input tap 540 2000; sleep 3; shot 25-home-ended; state home-ended
adb shell input tap 540 2000; sleep 5; shot 26-home-start; state home-start
adb shell am start -n $P/.MainActivity >/dev/null; sleep 4; adb shell input tap 540 2000; sleep 3; state home-ended-again
adb shell pm uninstall org.example.racer >> $O/test.log 2>&1
adb shell am start -n $P/.MainActivity --ei tab 0 >/dev/null; sleep 3
page 6; shot 22-after-uninstall
adb logcat -d -s AndroidRuntime:E ActivityManager:W | grep -A40 -E "FATAL|$P" | tail -80 >> $O/test.log
exit 0

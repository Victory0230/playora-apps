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
print((int(m[n][1])+int(m[n][3]))//2,(int(m[n][2])+int(m[n][4]))//2) if m and len(m)>n else print('')
PY
)
  if [ -n "$XY" ]; then echo "tap $1: $XY" >> $O/test.log; adb shell input tap $XY; else echo "NOT FOUND: $1" >> $O/test.log; fi
  sleep 2
}
state() { echo "$1: zen=$(adb shell settings get global zen_mode) $(adb shell dumpsys content | grep -m1 -i 'auto sync')" >> $O/test.log; }

state() { echo "$1: zen=$(adb shell settings get global zen_mode) $(adb shell dumpsys content | grep -m1 -i 'auto sync')" >> $O/test.log; }
frame() { # left top right bottom of the panel's window
  adb shell dumpsys window windows > /tmp/w.txt
  F=$(python3 - "$1" <<'PY'
import re,sys
t=open('/tmp/w.txt').read(); i=t.find(sys.argv[1]+'}')
m=re.search(r'\bframe=\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]',t[i:i+6000]) if i>=0 else None
print(*(m.groups() if m else []))
PY
)
  echo "$2: ${F:-no window}" >> $O/test.log; set -- $F; L=${1:-0}; T=${2:-0}; R=${3:-0}; B=${4:-0}
}
adb shell appops set $P SYSTEM_ALERT_WINDOW allow
adb shell settings put secure immersive_mode_confirmations confirmed
start() { adb shell input tap 1200 690; sleep 1.2; }
drags() { # 8 targets, short and long in turn: $1 and $2 pixels, $3 names the picture
  start
  for k in 1 2 3 4 5 6 7 8; do
    sleep 1.9; [ $k = 4 ] && shot $3-target
    D=$1; [ $((k%2)) = 0 ] && D=$2
    adb shell input swipe 1700 850 $((1700+(k%3-1)*8)) $((850-D)) 170; [ $k = 4 ] && shot $3-hit
  done; sleep 12 # targets that got no drag run out by themselves
}
down() { adb shell input swipe 540 1800 540 700 400; sleep 1; }
page 0; shot 01-home
page 1; tap "Headshot Analyzer"
for k in 1 2 3; do adb shell input swipe 540 1800 540 500 300; sleep 1; done
tap "Red Dot" -1; tap "4X Scope" -1; tap "Sniper Scope" -1; shot 05-chosen
tap "START TEST"; sleep 4; shot 06-ready; drags 150 300 07; shot 08-second; drags 260 520 09; sleep 3; shot 10-after
for k in 1 2 3 4; do down; shot 12-results-$k; done
page 7; tap "Use them in the next test"; shot 13-used
down; down; for k in 1 2 3 4 5; do adb shell uiautomator dump /sdcard/u.xml >/dev/null; adb shell cat /sdcard/u.xml | grep -q 'REPEAT TEST' && break; down; done
tap "Red Dot" -1; tap "2X Scope" -1; tap "4X Scope" -1; tap "Sniper Scope" -1; shot 14-repeat
tap "REPEAT TEST"; sleep 4; drags 150 300 15; sleep 3; shot 16-second-run
page 7; for k in 0 1 2 3 4 5 6 7 8 9; do shot 17-more-$k; down; done
page 7; for k in 1 2 3 4 5 6 7 8; do adb shell uiautomator dump /sdcard/u.xml >/dev/null; adb shell cat /sdcard/u.xml | grep -q 'Try the speed' && break; down; done
tap "Try the speed"; sleep 3; start; sleep 1; adb shell input swipe 1700 700 1300 600 900 & sleep 1; shot 18-free; wait
i=0; for t in home touch display performance profiles settings games analyzer check; do page $i; shot 2$i-$t; i=$((i+1)); done
adb logcat -d -s AndroidRuntime:E | grep -A30 FATAL | tail -80 >> $O/test.log
exit 0

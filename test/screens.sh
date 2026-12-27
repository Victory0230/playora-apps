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
( bash test/game.sh com.dts.freefireth "Free Fire" "#FF8A1F" game
  bash test/game.sh org.example.racer "Night Racer" "#19C37D" game ) >> $O/test.log 2>&1
adb shell appops set $P SYSTEM_ALERT_WINDOW allow
adb shell cmd notification allow_dnd $P
adb shell pm grant $P android.permission.POST_NOTIFICATIONS
page 0; sleep 2; shot 01-home
page 6; state before; tap "PLAY" 0; sleep 7; frame OverBoostPanel pill; shot 02-pill
adb shell input tap $((L+60)) $(((T+B)/2)); sleep 4; frame OverBoostPanel open; shot 03-open
adb shell input tap $((L+(R-L)*26/100)) $((B-(B-T)*18/100)); sleep 6; shot 30-opened-app
echo "front: $(adb shell dumpsys activity activities | grep -m1 -E 'topResumedActivity|mResumedActivity')" >> $O/test.log; frame OverBoostPanel in-app
adb shell am start -n com.dts.freefireth/t.G >/dev/null; sleep 5; frame OverBoostPanel back-in-game
adb shell input tap $((L+60)) $(((T+B)/2)); sleep 4; frame OverBoostPanel open2
adb shell input swipe $((L+300)) $((T+50)) $((L+700)) $((T+110)) 600; sleep 3; frame OverBoostPanel moved; shot 04-moved
adb shell input swipe $((R-14)) $((B-14)) $((R+330)) $((B+120)) 600; sleep 3; frame OverBoostPanel bigger; shot 05-bigger
adb shell input swipe $((R-14)) $((B-14)) $((R-900)) $((B-300)) 600; sleep 3; frame OverBoostPanel smaller; shot 06-smaller
adb shell input swipe $((L+200)) $((T+30)) 2380 1060 600; sleep 3; frame OverBoostPanel corner
adb shell input tap $((L+60)) $((T+50)); sleep 4; frame OverBoostPanel pill-again
adb shell input tap $((L+60)) $(((T+B)/2)); sleep 4; frame OverBoostPanel open-again; shot 07-open-corner
adb shell input tap $((L+(R-L)*74/100)) $((B-(B-T)*18/100)); sleep 4; frame OverBoostPanel after-close; frame OverBoostRequest request; shot 08-closed; state still-playing
adb shell cmd statusbar expand-notifications; sleep 3; shot 09-notification; tap "Show panel"; sleep 2
adb shell cmd statusbar collapse; sleep 4; frame OverBoostPanel shown-again; frame OverBoostRequest request-gone; shot 10-shown
adb shell input tap $((L+60)) $(((T+B)/2)); sleep 4; frame OverBoostPanel open-last
adb shell input tap $((L+(R-L)*26/100)) $((B-(B-T)*18/100)); sleep 5; shot 11-app
adb shell am start -n $P/.MainActivity >/dev/null; sleep 4; adb shell input keyevent BACK; sleep 5; adb shell input tap 540 2000; sleep 3; shot 12-ended; state ended
page 5; tap "Show panel now"; sleep 4; frame OverBoostPanel alone; adb shell input tap $((L+60)) $(((T+B)/2)); sleep 4; frame OverBoostPanel alone-open; shot 13-portrait
adb shell input tap $((L+(R-L)*74/100)) $((B-(B-T)*18/100)); sleep 4; frame OverBoostPanel alone-closed
echo "services: $(adb shell dumpsys activity services $P | grep -c 'ServiceRecord')" >> $O/test.log
i=1; for t in touch gpu performance profiles; do page $i; shot 2$i-$t; i=$((i+1)); done
adb logcat -d -s AndroidRuntime:E | grep -A30 FATAL | tail -80 >> $O/test.log
exit 0

#!/bin/bash
# Installs the app on the build's virtual phone, opens every page and saves pictures and errors.
O=/tmp/result
P=al.overboost.x
BT=$(ls -d $ANDROID_HOME/build-tools/* | tail -1)
keytool -genkeypair -keystore /tmp/t.jks -storepass testtest -alias t -keyalg RSA -validity 9 -dname CN=test
$BT/apksigner sign --ks /tmp/t.jks --ks-pass pass:testtest --out /tmp/t.apk $O/OverBoostX-unsigned.apk
adb install -r /tmp/t.apk > $O/test.log 2>&1
adb logcat -c
shot() { adb exec-out screencap -p > $O/$1.png; }
adb shell am start -n $P/.MainActivity; sleep 9; shot 1-home
adb shell appops set $P SYSTEM_ALERT_WINDOW allow
adb shell cmd notification allow_dnd $P
adb shell pm grant $P android.permission.POST_NOTIFICATIONS
i=1
for t in touch gpu performance profiles settings; do
  adb shell am start -S -n $P/.MainActivity --ei tab $i; sleep 5; shot $((i+1))-$t
  adb shell input swipe 540 1900 540 500 300; sleep 2; shot $((i+1))-$t-b
  i=$((i+1))
done
adb shell am start -S -n $P/.MainActivity --ei tab 5; sleep 4
adb shell uiautomator dump /sdcard/u.xml; adb pull /sdcard/u.xml $O/settings.xml
XY=$(python3 - <<'PY'
import re
s=open('/tmp/result/settings.xml').read()
m=re.search(r'text="Show panel now"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',s)
print((int(m[1])+int(m[3]))//2,(int(m[2])+int(m[4]))//2) if m else print('540 1700')
PY
)
adb shell input tap $XY; sleep 4; shot 7-panel
adb shell input keyevent HOME; sleep 2
adb shell input tap 160 170; sleep 2; shot 8-panel-open
adb shell am force-stop $P
state() { echo "$1: zen=$(adb shell settings get global zen_mode) sync=$(adb shell content query --uri content://none 2>/dev/null; adb shell dumpsys content | grep -m1 -i 'auto sync')" >> $O/test.log; }
bash test/game.sh >> $O/test.log 2>&1 && adb install -r /tmp/g/ga.apk >> $O/test.log 2>&1
state before
adb shell am start -S -n $P/.MainActivity; sleep 6; shot 9-ready
adb shell input tap 540 1830; sleep 1.5; shot 10-a; sleep 1; shot 10-b; sleep 1; shot 10-c
sleep 4
for k in 1 2 3; do adb shell input tap 2392 540; done; sleep 1; shot 11-edge-taps
adb shell input tap 1500 700; sleep 1; shot 11-middle-tap
adb shell dumpsys window windows | grep -A3 -E "Window #.*$P" | head -40 >> $O/test.log
adb shell input tap 200 150; sleep 2; shot 12-session-panel
state during
adb shell am start -n $P/.MainActivity; sleep 5; shot 13-running
adb shell input swipe 540 1900 540 500 300; sleep 2; shot 14-running-b
adb shell dumpsys activity services $P | grep -c SessionService >> $O/test.log
adb shell input tap 540 1990; sleep 3; shot 15-ended
state after
adb shell dumpsys activity services $P | head -30 >> $O/test.log
adb logcat -d -s AndroidRuntime:E ActivityManager:W | grep -A40 -E "FATAL|$P" | tail -80 >> $O/test.log
exit 0

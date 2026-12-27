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
adb shell settings put system accelerometer_rotation 0
adb shell settings put system user_rotation 1; sleep 3; shot 9-sideways
adb shell dumpsys activity services $P | head -30 >> $O/test.log
adb logcat -d -s AndroidRuntime:E ActivityManager:W | grep -A40 -E "FATAL|$P" | tail -80 >> $O/test.log
exit 0

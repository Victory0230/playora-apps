#!/bin/bash
# Presses every control of the app on a virtual phone and checks each effect in the system. $1 is the API level.
O=/tmp/result; P=al.overboost.x; A=$1
[ -f /tmp/t.jks ] || keytool -genkeypair -keystore /tmp/t.jks -storepass testtest -alias t -keyalg RSA -validity 9 -dname CN=test
adb shell settings put global hide_error_dialogs 1
adb shell settings put secure immersive_mode_confirmations confirmed
adb shell settings put system screen_off_timeout 1800000
adb shell settings put secure show_ime_with_hard_keyboard 0
adb shell cmd overlay enable com.android.internal.systemui.navbar.threebutton
sleep 20
bash test/game.sh com.dts.freefireth "Free Fire" "#ff7a18" game >/dev/null 2>&1
bash test/game.sh test.racer "Racer Test" "#1877ff" game >/dev/null 2>&1
bash test/game.sh test.notes "Plain Notes" "#44aa66" "" > $O/games-$A.log 2>&1
adb logcat -c
adb install -r -g app/build/outputs/apk/debug/app-debug.apk
adb install -r -g app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
timeout 1700 adb shell am instrument -w -r $(cat test/only.txt 2>/dev/null) $P.test/androidx.test.runner.AndroidJUnitRunner > $O/raw-$A.txt 2>&1
python3 - $A > $O/controls-$A.txt <<'PY'
import re,sys
t=open(f'/tmp/result/raw-{sys.argv[1]}.txt').read()
names={}
for b in t.split('INSTRUMENTATION_STATUS_CODE: '):
    pass
for m in re.finditer(r'((?:INSTRUMENTATION_STATUS: .*\n(?:(?!INSTRUMENTATION_).*\n)*)+)INSTRUMENTATION_STATUS_CODE: (-?\d+)',t):
    n=re.search(r'test=(\w+)',m[1]); e=re.search(r'stack=(.*(?:\n.*){0,2})',m[1])
    if m[2]!='1' and n: print({'0':'PASS'}.get(m[2],'FAIL'),n[1],e[1][:900] if e else '')
print(t[-400:])
PY
adb logcat -d -s CONTROLS:I > $O/steps-$A.txt
adb logcat -d -s AndroidRuntime:E | grep -A30 FATAL | tail -80 > $O/crash-$A.txt
adb pull /sdcard/Android/data/$P/files $O/shots-$A >/dev/null 2>&1
exit 0

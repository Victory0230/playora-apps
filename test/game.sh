#!/bin/bash
# Builds empty stand-in apps for the virtual phone. They are never handed out.
# usage: game.sh package label color category
set -e
BT=$(ls -d $ANDROID_HOME/build-tools/* | tail -1); AJ=$ANDROID_HOME/platforms/android-35/android.jar
D=/tmp/g/$1; rm -rf $D; mkdir -p $D/s $D/c $D/res/drawable; cd $D
[ -n "$4" ] && CAT="android:appCategory=\"$4\""
cat > AndroidManifest.xml <<X
<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="$1">
<uses-sdk android:minSdkVersion="29" android:targetSdkVersion="34"/>
<application android:label="$2" android:icon="@drawable/i" $CAT android:hasCode="true" android:theme="@android:style/Theme.Material.NoActionBar.Fullscreen">
<activity android:name="t.G" android:exported="true" android:screenOrientation="landscape"><intent-filter>
<action android:name="android.intent.action.MAIN"/><category android:name="android.intent.category.LAUNCHER"/></intent-filter></activity></application></manifest>
X
echo "<shape xmlns:android=\"http://schemas.android.com/apk/res/android\"><size android:width=\"96dp\" android:height=\"96dp\"/><gradient android:startColor=\"$3\" android:endColor=\"#101010\" android:angle=\"315\"/></shape>" > res/drawable/i.xml
echo 'package t; public class G extends android.app.Activity { public void onCreate(android.os.Bundle b) { super.onCreate(b); final android.widget.TextView v=new android.widget.TextView(this); final String p=getPackageName(); v.setText(p+", taps: 0"); v.setTextSize(26); v.setGravity(17); v.setBackgroundColor(0xff44506a); v.setOnTouchListener(new android.view.View.OnTouchListener(){ int n; public boolean onTouch(android.view.View x, android.view.MotionEvent e){ if(e.getAction()==0) v.setText(p+", taps: "+(++n)); return true; }}); setContentView(v); } }' > s/G.java
javac -nowarn -source 11 -target 11 -cp $AJ -d c s/G.java
$BT/d8 --lib $AJ --min-api 29 --output . $(find c -name '*.class')
$BT/aapt2 compile --dir res -o r.zip
$BT/aapt2 link -I $AJ --manifest AndroidManifest.xml -o g.apk r.zip; zip -q g.apk classes.dex
$BT/zipalign -f 4 g.apk ga.apk; $BT/apksigner sign --ks /tmp/t.jks --ks-pass pass:testtest ga.apk
adb install -r ga.apk

#!/bin/bash
# Builds an empty sideways app that stands in for the game on the virtual phone. It is never handed out.
set -e
BT=$(ls -d $ANDROID_HOME/build-tools/* | tail -1); AJ=$ANDROID_HOME/platforms/android-35/android.jar
rm -rf /tmp/g; mkdir -p /tmp/g/s /tmp/g/c; cd /tmp/g
cat > AndroidManifest.xml <<'X'
<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="com.dts.freefireth">
<uses-sdk android:minSdkVersion="29" android:targetSdkVersion="34"/>
<application android:label="Test game" android:hasCode="true" android:theme="@android:style/Theme.Material.NoActionBar.Fullscreen">
<activity android:name="t.G" android:exported="true" android:screenOrientation="landscape"><intent-filter>
<action android:name="android.intent.action.MAIN"/><category android:name="android.intent.category.LAUNCHER"/></intent-filter></activity></application></manifest>
X
echo 'package t; public class G extends android.app.Activity { public void onCreate(android.os.Bundle b) { super.onCreate(b); final android.widget.TextView v=new android.widget.TextView(this); v.setText("test game, taps: 0"); v.setTextSize(30); v.setGravity(17); v.setBackgroundColor(0xff44506a); v.setOnTouchListener(new android.view.View.OnTouchListener(){ int n; public boolean onTouch(android.view.View x, android.view.MotionEvent e){ if(e.getAction()==0) v.setText("test game, taps: "+(++n)); return true; }}); setContentView(v); } }' > s/G.java
javac -nowarn -source 11 -target 11 -cp $AJ -d c s/G.java
$BT/d8 --lib $AJ --min-api 29 --output . $(find c -name '*.class')
$BT/aapt2 link -I $AJ --manifest AndroidManifest.xml -o g.apk; zip -q g.apk classes.dex
$BT/zipalign -f 4 g.apk ga.apk; $BT/apksigner sign --ks /tmp/t.jks --ks-pass pass:testtest ga.apk

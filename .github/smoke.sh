#!/bin/bash
# Installs the release APK, opens amend, lets it run, shakes it with random taps, and saves
# every crash the system recorded.
set -x
P=app.amend.messenger
adb install -r -g smoke.apk || adb install -r smoke.apk
adb logcat -c; adb logcat -b crash -c || true
adb shell am start -W -n $P/.MainActivity
sleep 45
echo "after start: pid=$(adb shell pidof $P)" >> summary.txt
adb shell monkey -p $P --throttle 400 --pct-syskeys 0 --pct-appswitch 2 --ignore-crashes --ignore-timeouts --ignore-native-crashes -v 900 > monkey.txt 2>&1 || true
sleep 20
adb shell am start -W -n $P/.MainActivity
sleep 60
echo "after monkey: pid=$(adb shell pidof $P)" >> summary.txt
grep -E "CRASH|NOT RESPONDING|Monkey aborted" monkey.txt | head -20 >> summary.txt
adb logcat -d -b crash > crash.txt || true
adb logcat -d | grep -E "AndroidRuntime|FATAL|DEBUG +:|libc +:|lowmemorykiller|ActivityManager: (Process|Kill|Low|Start proc).*amend|am_crash|Abort message|ANR in" | head -300 >> crash.txt
adb shell dumpsys meminfo $P | head -40 >> summary.txt || true
adb shell getprop ro.product.cpu.abilist >> summary.txt
exit 0

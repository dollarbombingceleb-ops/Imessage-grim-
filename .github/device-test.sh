#!/bin/bash
# Drives the real release APK on an emulator. Screenshots and a crash log land in shots/.
set -x
pkg=com.grimsystems.imessage
mkdir -p shots
adb install -r apk/release/app-release.apk || exit 1
for p in READ_SMS SEND_SMS RECEIVE_SMS READ_CONTACTS POST_NOTIFICATIONS; do adb shell pm grant $pkg android.permission.$p; done
adb shell cmd role add-role-holder android.app.role.SMS $pkg
adb logcat -c
shot() { sleep ${2:-3}; adb exec-out screencap -p > shots/$1.png; }
# tap the centre of the first on-screen element whose text contains $1
tap() {
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null; adb pull /sdcard/ui.xml /tmp/ui.xml >/dev/null
  xy=$(python3 -c "
import sys,re,xml.etree.ElementTree as E
for n in E.parse('/tmp/ui.xml').iter('node'):
    if sys.argv[1] in n.get('text',''):
        a,b,c,d=map(int,re.findall(r'\d+',n.get('bounds'))); print((a+c)//2,(b+d)//2); break
" "$1")
  [ -n "$xy" ] && adb shell input tap $xy || echo "MISSING: $1" >> shots/missing.txt
}
adb emu sms send 5551234 "Hey, are we still on for tonight?"
adb emu sms send 5559876 "Your data bundle is active"
sleep 5
adb shell am start -n $pkg/.MainActivity; shot 1-inbox 10
tap "tonight"; shot 2-chat
tap "Text Message"; shot 3-keyboard
for w in H e y; do tap "$w"; done; shot 4-typed 2
adb shell input keyevent 4; sleep 1
xy_msg="tonight"
adb shell uiautomator dump /sdcard/ui.xml >/dev/null; adb pull /sdcard/ui.xml /tmp/ui.xml >/dev/null
xy=$(python3 -c "
import re,xml.etree.ElementTree as E
for n in E.parse('/tmp/ui.xml').iter('node'):
    if 'tonight' in n.get('text',''):
        a,b,c,d=map(int,re.findall(r'\d+',n.get('bounds'))); print((a+c)//2,(b+d)//2); break
")
adb shell input swipe $xy $xy 900; shot 5-longpress
adb shell input keyevent 4; sleep 1
tap "555"; shot 6-info
adb shell input keyevent 4; adb shell input keyevent 4; sleep 1
tap "Edit"; shot 7-edit
tap "Done"; tap "Settings"; shot 8-settings
adb shell cmd uimode night yes; adb shell input keyevent 4; shot 9-inbox-dark 4
adb shell ime enable $pkg/.KeyboardService; adb shell ime set $pkg/.KeyboardService
adb shell am start -a android.intent.action.INSERT -t vnd.android.cursor.dir/contact; sleep 5
adb shell input tap 540 700; shot 10-system-keyboard 4
adb logcat -d -b crash > shots/crash.txt
adb logcat -d | grep -E "FATAL EXCEPTION|AndroidRuntime" >> shots/crash.txt
true

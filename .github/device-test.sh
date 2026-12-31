#!/bin/bash
# Drives the real release APK on an emulator. Screenshots and a crash log land in shots/.
set -x
pkg=com.grimsystems.imessage
mkdir -p shots
adb install -r apk/Messages.apk || exit 1
for p in READ_SMS SEND_SMS RECEIVE_SMS READ_CONTACTS POST_NOTIFICATIONS; do adb shell pm grant $pkg android.permission.$p; done
adb shell cmd role add-role-holder android.app.role.SMS $pkg
# same screen size as an itel City 100
adb shell wm size 720x1612
adb shell wm density 320
adb logcat -c
shot() { sleep ${2:-3}; adb exec-out screencap -p > shots/$1.png; }
# tap the centre of the first on-screen element whose text contains $1
tap() {
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null; adb pull /sdcard/ui.xml /tmp/ui.xml >/dev/null
  xy=$(python3 -c "
import sys,re,xml.etree.ElementTree as E
for n in E.parse('/tmp/ui.xml').iter('node'):
    t=n.get('text',''); k=sys.argv[1]
    if (t==k if len(k)==1 else k in t) or n.get('content-desc','')==k:
        a,b,c,d=map(int,re.findall(r'\d+',n.get('bounds'))); hit=((a+c)//2,(b+d)//2)
        if len(k)>1: break
if 'hit' in dir(): print(*hit)   # single characters take the last match: the key, not the typed text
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
tap "Send"; shot 4b-sent 6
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
adb shell input tap 360 500; shot 10-system-keyboard 4
adb shell am start -n $pkg/.MainActivity; sleep 5
adb shell dumpsys meminfo $pkg | grep -E "TOTAL" > shots/memory.txt
# Phone app: dial, hang up, history, incoming call on the unlocked and locked screen
ph=com.grimsystems.phone
adb shell cmd uimode night no
adb install -r apk/Phone.apk || exit 1
for p in CALL_PHONE READ_PHONE_STATE READ_CONTACTS READ_CALL_LOG WRITE_CALL_LOG POST_NOTIFICATIONS; do adb shell pm grant $ph android.permission.$p; done
adb shell cmd role add-role-holder android.app.role.DIALER $ph
adb shell am start -n $ph/.MainActivity; sleep 8
tap "Keypad"; for d in 5 5 5 1 2 3 4; do tap "$d"; done; shot 11-keypad 2
tap "Call"; shot 12-calling 6
adb emu gsm accept 5551234; shot 13-active 5
tap "Keypad"; shot 14-incall-keypad 2; tap "Hide"
tap "End"; sleep 4
tap "Recents"; shot 15-recents
adb emu gsm call 5559876; shot 16-incoming-banner 6
adb emu gsm cancel 5559876; sleep 4; shot 17-missed
adb shell input keyevent 26; sleep 3
adb emu gsm call 5559876; shot 18-incoming-locked 8
adb emu gsm cancel 5559876; sleep 3
adb shell input keyevent 224; adb shell wm dismiss-keyguard; sleep 2
adb shell am start -n $pkg/.MainActivity; sleep 3; tap "555"; sleep 2
adb shell uiautomator dump /sdcard/ui.xml >/dev/null
adb shell input tap 660 130; shot 19-call-from-messages 4

adb logcat -d -b crash > shots/crash.txt
adb logcat -d | grep -A20 "FATAL EXCEPTION" >> shots/crash.txt
true

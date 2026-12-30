# Helpers to drive the app in an emulator on port 5582, from Git Bash: `. scripts/emulator.sh`.
# Start it first, without window and without changing the saved phone:
#   emulator -avd <name> -no-window -no-audio -no-boot-anim -gpu swiftshader_indirect -memory 2048 -no-snapshot -read-only -port 5582
export MSYS_NO_PATHCONV=1
P=app.dozeoff
SDK="$LOCALAPPDATA/Android/Sdk"
adb() { "$SDK/platform-tools/adb.exe" -s emulator-5582 "$@"; }
booted() { for _ in $(seq 1 45); do [ "$(timeout 10 "$SDK/platform-tools/adb.exe" -s emulator-5582 shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ] && return 0; sleep 2; done; return 1; }
shot() { adb exec-out screencap -p > "$1"; }
# What is on screen: text | description | bounds
# It disconnects the accessibility services while it looks: a screen seen with this always says that the access is missing.
ui() { adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb exec-out cat /sdcard/u.xml | python -c "
import re,sys
for m in re.finditer(r'<node [^>]*?>',sys.stdin.buffer.read().decode('utf8','replace')):
    n=m.group(); g=lambda k: re.search(' '+k+'=\"([^\"]*)\"',n).group(1)
    if g('text') or g('content-desc'): print(g('text')[:90],'|',g('content-desc')[:90],'|',g('bounds'))
" ; }
# Taps the first thing on screen that matches.
tapt() { local r; r=$(PYTHONIOENCODING=utf8 ui | grep -E "$1" | head -1 | grep -oE '\[[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+\]$' | grep -oE '[0-9]+' | tr '\n' ' '); set -- $r; [ -z "${4:-}" ] && { echo "not found"; return 1; }; adb shell input tap $((($1+$3)/2)) $((($2+$4)/2)); }
# The saved state. Debug builds only.
state() { adb exec-out run-as $P cat no_backup/dozeoff.json; }
notes() { adb shell dumpsys notification --noredact | grep -A60 "NotificationRecord.*$P" | grep -E "NotificationRecord|android.title=|android.text=|channel=" | cut -c1-200; }
alarms() { adb shell dumpsys alarm | grep -A3 "Alarm{.*$P" | grep -oE "origWhen=[0-9-]+ [0-9:.]+"; }
# How the phone is, to compare before and after.
phone() { adb shell 'echo "wifi=$(settings get global wifi_on) bt=$(settings get global bluetooth_on) zen=$(settings get global zen_mode) bright=$(settings get system screen_brightness) auto=$(settings get system screen_brightness_mode) timeout=$(settings get system screen_off_timeout) media=$(cmd media_session volume --stream 3 --get | grep -oE "volume is [0-9]+")"'; }
R="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
# The final APK, on images with root (google_apis): the same file that goes to the phone.
put() { adb root >/dev/null; adb wait-for-device; adb install -r "$(cygpath -m "$R/app/build/outputs/apk/release/app-release.apk")"; }
file() { adb shell cat /data/user/0/$P/no_backup/dozeoff.json; }
session() { file | python -c "import json,sys; s=json.load(sys.stdin)['session']; print(s['type'], {k:v for k,v in s.items() if k not in ('profile','running','type')})"; }
report() { file | python -c "
import json,sys
s=json.load(sys.stdin)['session']; print(s['type'])
for r in s.get('report',[]): print(' ',r['step'],r.get('setting',''),r['outcome'],[(a['packageName'],a['outcome']) for a in r.get('apps',[])])
for r in s.get('restoreReport',[]): print('  back',r.get('setting',''),r['outcome'])"; }
grants() {
    adb shell pm grant $P android.permission.POST_NOTIFICATIONS 2>/dev/null
    adb shell appops set $P WRITE_SETTINGS allow
    adb shell cmd notification allow_dnd $P 2>/dev/null
    adb shell dumpsys deviceidle whitelist +$P >/dev/null
    # Forcing the app to stop takes the access away, a moment later.
    sleep 3; adb shell settings delete secure enabled_accessibility_services >/dev/null
    adb shell settings put secure enabled_accessibility_services $P/app.dozeoff.system.DozeoffAccessibility
    adb shell settings put secure accessibility_enabled 1
}
place() {
    adb shell "D=/data/user/0/$P; mkdir -p \$D/no_backup; cp /data/local/tmp/s.json \$D/no_backup/dozeoff.json; chown -R \$(stat -c %u:%g \$D) \$D/no_backup; restorecon -R \$D/no_backup"
}
# A phone with one profile that does everything. Arguments: minutes, lead, alert, close mode, chosen packages in JSON.
seed() {
    adb shell am force-stop $P
    python - "${1:-2}" "${2:-1}" "${3:-VIBRATE}" "${4:-USED}" "${5:-[]}" > /tmp/dz-seed.json <<'S'
import json,sys
m,lead,alert,mode,packages=sys.argv[1:]
print(json.dumps({"version":1,"settings":{"welcomed":True,"lastProfileId":"t"},"profiles":[{"id":"t","name":"Prueba","goal":{"type":"after","minutes":int(m)},
 "warning":{"leadMinutes":int(lead),"alert":alert},"actions":{"stopMedia":True,"closing":{"mode":mode,"packages":json.loads(packages)},
 "wifiOff":True,"bluetoothOff":True,"syncOff":True,"dnd":"ALARMS_ONLY","volumes":{"MEDIA":0,"RING":20},"brightness":10,"screenTimeoutSeconds":30,
 "goHome":True,"lockScreen":True},"restore":{"type":"byHand"}}]}))
S
    adb push "$(cygpath -m /tmp/dz-seed.json)" /data/local/tmp/s.json >/dev/null; adb shell chmod 644 /data/local/tmp/s.json
    place
}
# As from its icon: Android only shows the dialog of notifications to an app opened like this.
launch() { adb shell am start -W -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n $P/.MainActivity | grep -E "TotalTime|Error"; }
crashes() { adb logcat -d -b crash | grep -E "FATAL|$P|Exception" | head -20; }
# With quotes for the shell of the phone: some activities have a $ in their name.
openapp() { local c; c=$(adb shell cmd package resolve-activity --brief -c android.intent.category.LAUNCHER "$1" | tail -1 | tr -d '\r'); adb shell "am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n '$c'" | grep Error; sleep "${2:-4}"; }
asks() { for _ in $(seq 1 "${1:-45}"); do file | grep -q '"asking":true' && return 0; sleep 1; done; echo "no preguntó"; }
back2normal() { adb shell "svc wifi enable; svc bluetooth enable; cmd notification set_dnd off; settings put system screen_brightness 120; settings put system screen_off_timeout 600000; cmd media_session volume --stream 3 --set 9 >/dev/null"; adb shell input keyevent WAKEUP; adb shell wm dismiss-keyguard; }
stopped() { for a in "$@"; do echo "$a [$(adb shell pidof $a | tr -d '\r')] $(adb shell dumpsys package $a | grep -m1 -oE 'stopped=(true|false)')"; done; }
until_type() { for _ in $(seq 1 ${2:-15}); do file | grep -q "\"session\":{\"type\":\"$1\"" && return 0; sleep 2; done; echo "no llegó a $1"; }
# For images without root (Google Play): with the debug APK, the same through run-as. Call it once after loading this file.
debuggable() {
    put() { adb install -r "$(cygpath -m "$R/app/build/outputs/apk/debug/app-debug.apk")"; }
    file() { state; }
    place() { adb shell "run-as $P sh -c 'mkdir -p no_backup; cat > no_backup/dozeoff.json' < /data/local/tmp/s.json"; }
}

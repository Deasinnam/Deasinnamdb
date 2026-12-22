#!/usr/bin/env bash
# 가상 휴대폰 점검: 문자 넣기 → 앱이 읽고 나누기 → 엑셀 저장 → 저장된 파일 내용 확인
set -u
APK="$1"; PKG=com.daesinnam.munja
adb wait-for-device
# 문자함 쓰기는 셸에 잠깐 허용 (가상 휴대폰에서만)
adb shell appops set com.android.shell WRITE_SMS allow
adb push tools/emu_fill.sh /data/local/tmp/fill.sh
adb shell sh /data/local/tmp/fill.sh | grep -vE "^ |^usage|^$" | tee selftest-fill.txt
# 1) 권한이 없을 때 안내 화면
adb install -r "$APK" || exit 1
adb shell am start -W -n $PKG/.MainActivity; sleep 12
adb exec-out screencap -p > screen-1-permission.png
# 2) 실제 화면
adb shell pm grant $PKG android.permission.READ_SMS || { adb uninstall $PKG; adb install -g "$APK"; }
adb shell pm grant $PKG android.permission.READ_CONTACTS
adb shell am force-stop $PKG
adb shell am start -W -n $PKG/.MainActivity; sleep 10
adb exec-out screencap -p > screen-2-main.png
# 3) 전체 저장
run() {
adb shell am force-stop $PKG; adb logcat -c; adb shell 'rm -rf /sdcard/Download/*'
adb shell am start -W -n $PKG/.MainActivity --ez munja.selftest true
SDK=$(adb shell getprop ro.build.version.sdk | tr -d '\r')
OLD=; [ "$SDK" -lt 29 ] && OLD=old
log() { adb logcat -d -s MUNJA_SELFTEST:I chromium:I | tr -d '\r'; }
until_log() { for i in $(seq 1 25); do log | grep -qE "$1" && return 0; sleep 2; done; echo "기다리다 멈춤: $1"; return 1; }
# 안드로이드 8은 저장할 곳을 묻는 화면이 뜸: 오른쪽 아래 SAVE 를 누름 (pixel_5 화면 기준)
press_save() { sleep 5; adb shell input tap 949 2133; }
until_log '"LIST '; [ -n "$OLD" ] && press_save
until_log "SAVED"; sleep 1
adb exec-out screencap -p > screen-3-saved.png
until_log '"BANK '; sleep 2
adb exec-out screencap -p > screen-4-bank.png
if [ -n "$OLD" ]; then sleep 5; press_save; fi
for i in $(seq 1 15); do [ "$(log | grep -c SAVED)" -ge 2 ] && break; sleep 2; done
}
run
# 막 켠 가상 휴대폰은 Google Play 서비스가 스스로 다시 시작하면서, 그 글꼴을 쓰던 앱을 함께 끔(앱 잘못이 아님). 그 기록이 있을 때만 한 번 더
if adb logcat -d -b all | grep -qE "Killing [0-9]+:$PKG.*depends on provider com.google.android.gms"; then
  echo "Play 서비스가 다시 시작해 앱이 함께 꺼짐: 한 번 더 점검"; sleep 20; run
fi
adb logcat -d -s MUNJA_SELFTEST DeolnureumMunja chromium AndroidRuntime > selftest-log.txt; cat selftest-log.txt
# 앱이 도중에 사라졌을 때 까닭을 알 수 있게, 시스템이 앱을 끈 기록도 남김
adb logcat -d -b all | grep -E "am_kill|am_proc_died|am_crash|am_anr|Force stopping|Force removing|Killing [0-9]+|has died|lowmemorykiller|RenderProcess|webview.*(install|update|replac)|PACKAGE_REPLACED|dexopt.*webview|WebViewUpdate" | tail -80 > selftest-kill.txt
[ "$(log | grep -c SAVED)" -ge 2 ] || cat selftest-kill.txt
grep -q FATAL selftest-log.txt && exit 1
adb shell "ls -lR /sdcard/Download" | tee selftest-files.txt
adb exec-out "find /sdcard/Download/ -name '문자정리_*.xlsx' -exec cat {} +" > emulator.xlsx
adb exec-out "find /sdcard/Download/ -name '입출금_*.xlsx' -exec cat {} +" > emulator-bank.xlsx
python3 tools/check_xlsx.py emulator.xlsx emulator-bank.xlsx $OLD

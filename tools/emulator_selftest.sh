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
adb shell am force-stop $PKG; adb logcat -c
adb shell am start -W -n $PKG/.MainActivity --ez munja.selftest true
for i in $(seq 1 20); do sleep 2; adb logcat -d -s MUNJA_SELFTEST:I | grep -q SAVED && break; done
sleep 2
adb exec-out screencap -p > screen-3-saved.png
adb logcat -d -s MUNJA_SELFTEST DeolnureumMunja chromium AndroidRuntime > selftest-log.txt; cat selftest-log.txt
OLD=; [ "$(adb shell getprop ro.build.version.sdk | tr -d '\r')" -lt 29 ] && OLD=old
if [ -n "$OLD" ]; then
  # 안드로이드 8은 저장할 곳을 묻는 화면이 뜸: 오른쪽 아래 SAVE 를 누름 (pixel_5 화면 기준)
  adb shell dumpsys activity activities | grep -iE "mResumedActivity" | tee selftest-focus.txt
  adb shell input tap 949 2133; sleep 5
  adb exec-out screencap -p > screen-4-saved.png
fi
grep -q FATAL selftest-log.txt && exit 1
adb shell "ls -lR /sdcard/Download" | tee selftest-files.txt
adb exec-out "find /sdcard/Download/ -name '*.xlsx' -exec cat {} +" > emulator.xlsx
ls -l emulator.xlsx
if [ ! -s emulator.xlsx ]; then
  ID=$(adb shell content query --uri content://media/external/downloads --projection _id:_display_name | tee -a selftest-files.txt | grep xlsx | sed -n 's/.*_id=\([0-9]*\).*/\1/p' | tail -1)
  adb exec-out "content read --uri content://media/external/downloads/$ID" > emulator.xlsx; ls -l emulator.xlsx
fi
python3 tools/check_xlsx.py emulator.xlsx $OLD

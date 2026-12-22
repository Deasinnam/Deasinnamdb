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
if [ "$(adb shell getprop ro.build.version.sdk | tr -d '\r')" -lt 29 ]; then
  # 안드로이드 8은 저장할 곳을 묻는 화면이 뜨는 데까지만 확인
  adb shell dumpsys activity activities | grep -iE "mResumedActivity|mFocusedActivity" | tee selftest-focus.txt
  ! grep -q FATAL selftest-log.txt && grep -qi documentsui selftest-focus.txt; exit $?
fi
adb exec-out "cat /sdcard/Download/*/*.xlsx" > emulator.xlsx
python3 tools/check_xlsx.py emulator.xlsx

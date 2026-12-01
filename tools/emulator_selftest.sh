#!/bin/bash
# 덜누름 설치 도우미 자동 점검 (에뮬레이터)
#  1) 덱스를 '내려받은 파일'처럼 설치해 제한된 설정 상태를 기록
#  2) 설치 도우미로 덱스를 다시 설치(업데이트)하고 제한이 풀리는지 기록
set -u
APK="$1"
OUT=selftest-result.txt
: > $OUT
log() { echo "$*" | tee -a $OUT; }
shot() { adb exec-out screencap -p > "inst-screen-$1.png" 2>/dev/null || true; }
restr() { adb shell appops get com.daesinnam.dex ACCESS_RESTRICTED_SETTINGS 2>&1 | tr -d '\r'; }
src() { adb shell dumpsys package com.daesinnam.dex 2>/dev/null | tr -d '\r' | grep -E "installerPackageName|packageSource|installInitiatingPackageName" | head -4 | tr -s ' '; }

adb wait-for-device
log "API $(adb shell getprop ro.build.version.sdk | tr -d '\r')"
for i in 1 2 3 4; do adb install -r "$APK" && break; sleep 10; done
adb shell appops set com.daesinnam.installer REQUEST_INSTALL_PACKAGES allow

# 1) 브라우저로 받은 것처럼 설치 (패키지 출처 = 내려받은 파일)
curl -sL -o dex.apk https://github.com/Deasinnam/Deasinnamdb/releases/download/dex-preview/DeolnureumDex.apk
adb push dex.apk /data/local/tmp/dex.apk >/dev/null
SZ=$(stat -c %s dex.apk)
SID=$(adb shell pm install-create --package-source 4 -S $SZ 2>&1 | tr -d '\r' | sed -n 's/.*\[\([0-9]*\)\].*/\1/p')
if [ -n "$SID" ]; then
  adb shell pm install-write -S $SZ $SID base.apk /data/local/tmp/dex.apk >/dev/null
  log "browser-like install: $(adb shell pm install-commit $SID | tr -d '\r')"
else
  log "browser-like install: --package-source 미지원, 일반 설치로 대신"
  adb install -r dex.apk >/dev/null
fi
log "BEFORE restricted: $(restr)"
log "BEFORE source: $(src)"

# 2) 설치 도우미로 다시 설치
adb logcat -c
adb shell am start -n com.daesinnam.installer/.MainActivity --ez selftest true --es auto com.daesinnam.dex >/dev/null
OK=""
for i in $(seq 1 90); do
  sleep 2
  L=$(adb logcat -d -s DNR_INST 2>/dev/null | tr -d '\r')
  [ $i -eq 3 ] && shot list
  if echo "$L" | grep -q "INSTALL com.daesinnam.dex status="; then OK=$(echo "$L" | grep "INSTALL com.daesinnam.dex status=" | tail -1); break; fi
  # 설치 확인 창이 뜨면 [설치]/[업데이트] 누르기
  adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1
  X=$(adb shell cat /sdcard/u.xml 2>/dev/null | tr '>' '\n' | grep -E 'packageinstaller' | grep -E 'text="(Install|Update|설치|업데이트)"' | grep -E 'clickable="true"' | head -1 | sed -n 's/.*bounds="\[\([0-9]*\),\([0-9]*\)\]\[\([0-9]*\),\([0-9]*\)\]".*/\1 \2 \3 \4/p')
  if [ -n "$X" ]; then set -- $X; shot confirm; adb shell input tap $(( ($1+$3)/2 )) $(( ($2+$4)/2 )); log "tapped install confirm"; fi
done
adb logcat -d -s DNR_INST | tr -d '\r' > logcat-inst.txt
grep -E "INST READY|INST ERR|INST COMMIT" logcat-inst.txt | tee -a $OUT
log "RESULT: ${OK:-없음}"
log "AFTER restricted: $(restr)"
log "AFTER source: $(src)"
sleep 2; shot after
adb shell am start -n com.daesinnam.installer/.MainActivity >/dev/null; sleep 3; shot list-after

echo "$OK" | grep -q "status=0" || { log "FAIL: 설치 도우미로 설치하지 못함"; exit 1; }
grep -q "INST READY found=" logcat-inst.txt || { log "FAIL: 앱 목록을 못 불러옴"; exit 1; }
log "PASS"

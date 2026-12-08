#!/bin/bash
# 덜누름 펜 에뮬레이터 점검 (GitHub Actions)
# 태블릿 크기 화면에서 노트를 만들고, 필기 화면에 펜 · 지우개 끝 · 펜 단추 · 손가락 · 손바닥 입력을 흉내 내
# 필압 · 손바닥 무시 · 실행 취소 · 지우개 · 도형 보정 · 형광펜 · 올가미 · 동그라미 검색 · 확대 · 저장 · PDF 필기/내보내기를 확인.
# 실제 시스템 입력 경로도 adb "input stylus swipe"로 한 번 그어 봄.
APK="$1"
PKG=com.daesinnam.pen
set +e

adb wait-for-device
adb shell settings put global window_animation_scale 0
adb shell settings put global transition_animation_scale 0
adb shell settings put global animator_duration_scale 0
# 태블릿처럼 (1600×2560, 320dpi)
adb shell wm size 1600x2560
adb shell wm density 320
adb install -r -g "$APK" || { echo "설치 실패"; exit 1; }
adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard
sleep 2
adb logcat -c
adb shell am start -n "$PKG/.LibraryActivity" --ez pen.selftest true

real=0
for i in $(seq 1 120); do
  sleep 2
  L=$(adb logcat -d -s PEN_SELFTEST:I)
  if [ "$real" = 0 ] && echo "$L" | grep -q "REAL-READY"; then
    real=1
    set -- $(echo "$L" | grep -o "REAL-READY [0-9]* [0-9]* [0-9]* [0-9]*" | head -1)
    echo "실제 입력: input stylus swipe $2 $3 $4 $5"
    adb shell input stylus swipe "$2" "$3" "$4" "$5" 400
  fi
  for s in INK LASSO SEARCH PDF LIBRARY; do
    f="pen-screen-$(echo $s | tr A-Z a-z).png"
    if [ ! -f "$f" ] && echo "$L" | grep -q "SHOT-$s"; then sleep 1; adb exec-out screencap -p > "$f"; echo "사진: $f"; fi
  done
  if echo "$L" | grep -q "PEN_SELFTEST: DONE"; then break; fi
done

adb logcat -d -s PEN_SELFTEST:I PenInk:* PenEditor:* PenLibrary:* PenLibraryConsole:* PenPdf:* PenExport:* PenNotebook:* AndroidRuntime:E > selftest-result.txt
echo "===== 점검 기록 ====="
grep -E "PEN_SELFTEST|PenInk|AndroidRuntime" selftest-result.txt | cut -c1-220
adb logcat -d -b crash > crash-1.txt 2>/dev/null
pass=$(grep -c "PEN_SELFTEST: PASS" selftest-result.txt)
fail=$(grep -c "PEN_SELFTEST: FAIL" selftest-result.txt)
done_ok=$(grep -c "PEN_SELFTEST: DONE" selftest-result.txt)
echo "PASS=$pass FAIL=$fail DONE=$done_ok"
if [ -s crash-1.txt ]; then echo "===== 비정상 종료 ====="; head -40 crash-1.txt; fi
if [ "$fail" = 0 ] && [ "$pass" -ge 22 ] && [ "$done_ok" -ge 1 ]; then echo "자동 점검 통과"; exit 0; fi
echo "자동 점검 실패"
exit 1

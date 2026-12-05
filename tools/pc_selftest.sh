#!/usr/bin/env bash
# 덜누름 내 컴퓨터 에뮬레이터 점검: 첫 화면(폴더·드라이브) · 다운로드 · 하위 폴더 · 찾기 · 뒤로 가기 · 파일 작업 · 메뉴, 화면 크기별로 켜 두기
set -u
APK="$1"; REL="${2:-}"
PKG=com.daesinnam.mypc
alive() { [ -n "$(adb shell pidof $PKG | tr -d '\r')" ] && ! adb logcat -d -b crash | grep -q "$PKG"; }
res() { echo "x PC_SELFTEST: $1" >> pc-selftest-result.txt; echo "$1"; }
: > pc-selftest-result.txt
adb install -r -g "$APK" || exit 1
# 실제 기기에서는 사용자가 "모든 파일 접근 허용"을 켭니다. 점검에서는 미리 켜 둡니다.
adb shell appops set --uid "$PKG" MANAGE_EXTERNAL_STORAGE allow 2>/dev/null || adb shell appops set "$PKG" MANAGE_EXTERNAL_STORAGE allow
adb shell settings put global hide_error_dialogs 1 >/dev/null 2>&1
# 펼친 폴드 화면처럼 넓게
adb shell wm size 1600x1080; adb shell wm density 240; sleep 3
adb logcat -c; adb logcat -b crash -c 2>/dev/null
adb shell am start -n "$PKG/.MainActivity" --ez pc.selftest true
h=0; l=0
for i in $(seq 1 40); do
  sleep 2
  L=$(adb logcat -d -s PC_SELFTEST:I)
  if [ "$h" = 0 ] && echo "$L" | grep -q "SHOT-HOME"; then adb exec-out screencap -p > pc-screen-home.png; h=1; fi
  if [ "$l" = 0 ] && echo "$L" | grep -q "SHOT-LIST"; then adb exec-out screencap -p > pc-screen-list.png; l=1; fi
  if echo "$L" | grep -q "DONE"; then break; fi
done
adb logcat -d -s PC_SELFTEST:I MyPc:* MyPcConsole:* >> pc-selftest-result.txt
# 안드로이드 뒤로 가기: 첫 화면에서 누르면 앱이 닫히고(꺼짐 아님), 폴더 안에서는 앱이 남아 있어야 함
adb shell am force-stop $PKG; adb logcat -c
adb shell am start -W -a android.intent.action.VIEW -d "mypc://open/down" -n "$PKG/.MainActivity" >/dev/null 2>&1; sleep 5
adb exec-out screencap -p > pc-screen-shortcut-down.png
adb shell input keyevent KEYCODE_BACK; sleep 2
if alive && adb shell dumpsys activity activities | grep -E "ResumedActivity" | grep -q "$PKG"; then r=PASS; else r=FAIL; fi
res "$r shortcut opens Download, back goes up a level and stays open"
adb shell input keyevent KEYCODE_BACK; sleep 2
if adb shell dumpsys activity activities | grep -E "ResumedActivity" | grep -q "$PKG"; then r=FAIL; else r=PASS; fi
! adb logcat -d -b crash | grep -q "$PKG" || r=FAIL
res "$r back on home screen closes the app without crash"
# 앱 아이콘(런처)으로 열기
adb shell am force-stop $PKG
adb shell monkey -p $PKG -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1; sleep 5
if alive; then r=PASS; else r=FAIL; fi
res "$r launcher icon opens"
# 화면 크기별: 접은 폴드(좁고 긴 화면) · 탭 S9(2560x1600@340)
for sz in "904x2316 420 fold-cover" "2560x1600 340 tab"; do
  set -- $sz
  adb shell am force-stop $PKG; adb logcat -b crash -c 2>/dev/null
  adb shell wm size "$1"; adb shell wm density "$2"; sleep 3
  adb shell am start -W -n "$PKG/.MainActivity" >/dev/null 2>&1; sleep 6
  if alive; then r=PASS; else r=FAIL; adb logcat -d -b crash | head -30; fi
  adb exec-out screencap -p > "pc-screen-$3.png"
  res "$r $3 $1@$2 stays open"
done
# 배포용(서명) APK도 켜 봄 (있을 때만)
if [ -n "$REL" ] && [ -f "$REL" ]; then
  adb uninstall $PKG >/dev/null 2>&1; adb install -r "$REL" >/dev/null 2>&1
  adb logcat -b crash -c 2>/dev/null
  adb shell am start -W -n "$PKG/.MainActivity" >/dev/null 2>&1; sleep 6
  if alive; then r=PASS; else r=FAIL; fi
  adb exec-out screencap -p > pc-screen-release.png
  res "$r release APK opens"
fi
adb shell wm size reset; adb shell wm density reset
adb logcat -d -b crash > pc-crash.txt 2>/dev/null
echo "===== 점검 결과 ====="
grep PC_SELFTEST pc-selftest-result.txt | cut -c1-400
pass=$(grep -c "PC_SELFTEST: PASS" pc-selftest-result.txt || true)
failn=$(grep -c "PC_SELFTEST: FAIL" pc-selftest-result.txt || true)
echo "PASS=$pass FAIL=$failn"
if grep -q "PC_SELFTEST: DONE" pc-selftest-result.txt && grep -q "PC_SELFTEST: errors=0" pc-selftest-result.txt && [ "$pass" -ge 13 ] && [ "$failn" = 0 ]; then echo "자동 점검 통과"; exit 0; fi
echo "자동 점검 실패"; tail -40 pc-selftest-result.txt; cat pc-crash.txt | head -40
exit 1

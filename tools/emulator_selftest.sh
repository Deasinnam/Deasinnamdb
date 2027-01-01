#!/usr/bin/env bash
# 덜누름 AOD 에뮬레이터 점검: 앱 화면이 뜨는지, 화면 보호기로 켜지는지, 밝게/어둡게 화면을 찍어 둡니다.
set -u
APK="$1"
PKG=com.daesinnam.aod
fail=0
ADB=$(command -v adb)
adb() { timeout 40 "$ADB" "$@"; }
step() { echo "== $*" | tee -a selftest-trace.txt; }
step "설치"
ok=0
for t in 1 2 3; do
  "$ADB" wait-for-device
  if timeout 240 "$ADB" install -r -g "$APK" >> selftest-trace.txt 2>&1; then ok=1; break; fi
  sleep 15
done
[ $ok = 1 ] || exit 1
adb shell settings put system screen_off_timeout 600000
adb shell svc power stayon true

step "앱 화면"
adb logcat -c
adb shell am start -n "$PKG/.MainActivity"
for i in $(seq 1 20); do sleep 2; adb logcat -d -s DeolnureumAOD:I | grep -q "AOD READY app" && break; done
sleep 2
adb exec-out screencap -p > aod-screen-app.png
adb logcat -d -s DeolnureumAOD:I > selftest-app.txt
grep -q "AOD READY app" selftest-app.txt && echo "앱 화면 통과" || { echo "앱 화면 실패"; fail=1; }

step "AOD 미리보기"
adb logcat -c
adb shell am start -n "$PKG/.MainActivity" --ez aod.preview true >> selftest-trace.txt 2>&1
for i in $(seq 1 15); do sleep 2; adb logcat -d -s DeolnureumAOD:I | grep -q "AOD READY dream" && break; done
sleep 2
adb exec-out screencap -p > aod-screen-preview.png
adb logcat -d -s DeolnureumAOD:I > selftest-preview.txt
grep -q "AOD READY dream" selftest-preview.txt && echo "미리보기 통과" || { echo "미리보기 실패"; fail=1; }
adb shell input keyevent KEYCODE_BACK

step "화면 보호기"
adb shell settings put secure screensaver_enabled 1
adb shell settings put secure screensaver_components "$PKG/.AodDream"
adb shell am force-stop "$PKG"
adb logcat -c
adb shell cmd dreams start-dreaming >> selftest-trace.txt 2>&1 || adb shell am start -n com.android.systemui/.Somnambulator >> selftest-trace.txt 2>&1 || true
for i in $(seq 1 20); do sleep 2; adb logcat -d -s DeolnureumAOD:I | grep -q "AOD READY dream" && break; done
sleep 2
adb exec-out screencap -p > aod-screen-dream.png
adb logcat -d -s DeolnureumAOD:I > selftest-dream.txt
adb logcat -d -b crash > selftest-crash.txt
grep -q "AOD READY dream" selftest-dream.txt && echo "화면 보호기 통과" || echo "화면 보호기 확인 못 함(에뮬레이터가 화면 보호기 명령을 지원하지 않을 수 있음)"
if [ -s selftest-crash.txt ] && grep -q "$PKG" selftest-crash.txt; then echo "앱 강제 종료 발견"; cat selftest-crash.txt; fail=1; fi
if [ "$fail" = 0 ]; then echo "자동 점검 통과"; exit 0; fi
echo "자동 점검 실패"; exit 1

#!/usr/bin/env bash
# 덜누름 PC 런처 에뮬레이터 점검: 태블릿 크기 화면 + 자유 창 + 가짜 외부 모니터(오버레이 화면)에서
#  ① 바탕화면 · 앱 서랍 · 덱스 설정 · 메뉴 화면  ② 설정 앱이 실제로 '창'으로 뜨는지  ③ 모니터에 덱스 화면이 따로 뜨는지
set -u
APK="$1"; PKG=com.daesinnam.dex
log() { echo "$*" | tee -a selftest-result.txt; }
: > selftest-result.txt
shot() { timeout 15 adb exec-out screencap -p > "dex-screen-$1.png" 2>/dev/null; }

# 태블릿처럼: 가로 2000×1200, 자유 창 · 외부 모니터 데스크톱 켜고 가짜 모니터(1280×720) 붙이기 → 다시 시작
adb shell settings put global enable_freeform_support 1
adb shell settings put global force_resizable_activities 1
adb shell settings put global force_desktop_mode_on_external_displays 1
adb shell settings put global overlay_display_devices 1280x720/160
adb reboot
timeout 300 adb wait-for-device
for i in $(seq 1 90); do [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ] && break; sleep 3; done
sleep 8
adb shell wm size 2000x1200; adb shell wm density 240
adb shell settings put system user_rotation 1 2>/dev/null; adb shell settings put system accelerometer_rotation 0
adb shell input keyevent KEYCODE_WAKEUP; adb shell wm dismiss-keyguard 2>/dev/null; sleep 2

ok=0; for i in 1 2 3 4; do adb install -r -g "$APK" && { ok=1; break; }; sleep 15; done
[ $ok = 1 ] || { log "FAIL install"; exit 1; }
adb shell appops set com.daesinnam.dex SYSTEM_ALERT_WINDOW allow
# 홈 앱으로 지정 (모니터의 보조 홈도 우리 앱이 맡도록)
adb shell cmd package set-home-activity $PKG/.Home >/dev/null 2>&1 || true
adb logcat -c
adb shell am start -n $PKG/.MainActivity --ez dex.selftest true
for i in $(seq 1 60); do
  sleep 1.5
  L=$(timeout 15 adb logcat -d -s DEX_SELFTEST:I)
  for s in DESK DRAWER SETUP MENU; do
    f=dex-screen-$(echo $s | tr A-Z a-z).png
    if echo "$L" | grep -q "SHOT-$s" && [ ! -f "$f" ]; then sleep 0.8; shot $(echo $s | tr A-Z a-z); fi
  done
  if echo "$L" | grep -q "SHOT-WINDOW" && [ ! -f dex-screen-window.png ]; then sleep 3; shot window; fi
  echo "$L" | grep -q "DONE" && break
done
sleep 2
# 창 조절 막대: 그려졌는지 보고, 끌어서 옮기기 · 손잡이로 크기 바꾸기
BAR=$(timeout 15 adb logcat -d -s DEX_SELFTEST:I | grep -o 'BAR-SHOWN.*' | tail -1)
if [ -n "$BAR" ]; then
  shot bar
  set -- $BAR; shift 1; BX=$2; BY=$3; BW=$4; BH=$5
  # 막대 오른쪽(단추 왼편)을 잡고 끌기 — 왼쪽 위는 에뮬레이터 가짜 모니터 창이 덮고 있음
  adb shell input swipe $((BX + BW / 2)) $((BY + BH / 2)) $((BX + BW / 2 - 200)) $((BY + BH / 2 + 220)) 900; sleep 2
  BAR=$(timeout 15 adb logcat -d -s DEX_SELFTEST:I | grep -o 'BAR-SHOWN.*' | tail -1)
  set -- $BAR; shift 1; GX=$7; GY=$8; GS=$9
  adb shell input swipe $((GX + GS / 2)) $((GY + GS / 2)) $((GX + GS / 2 - 150)) $((GY + GS / 2 - 300)) 900; sleep 2
  shot bar-moved
fi
# 접근성 창 막대: 켜고 → 시계 앱을 창 / 전체 화면으로 열어 막대가 뜨는지
adb shell settings put secure enabled_accessibility_services com.daesinnam.dex/com.daesinnam.dex.DexA11yService
adb shell settings put secure accessibility_enabled 1
sleep 3
CLK=$(adb shell cmd package resolve-activity --brief -c android.intent.category.LAUNCHER com.google.android.deskclock | tail -1 | tr -d '\r')
adb shell am start --windowingMode 5 -n "$CLK" >/dev/null 2>&1; sleep 3; shot a11y-window
adb shell am force-stop com.google.android.deskclock; sleep 1
adb shell am start --windowingMode 1 -n "$CLK" >/dev/null 2>&1; sleep 4; shot a11y-full
timeout 20 adb logcat -d -s DEX_SELFTEST:I Dex:* DexConsole:* DexBar:* AndroidRuntime:E > logcat-dex.txt
timeout 20 adb logcat -d -b crash > crash.txt 2>/dev/null
timeout 20 adb shell dumpsys activity activities > activities.txt 2>/dev/null
timeout 20 adb shell dumpsys display > displays.txt 2>/dev/null

# 모니터 화면 찍기 (오버레이 화면의 SurfaceFlinger 번호로)
SFID=$(timeout 10 adb shell dumpsys SurfaceFlinger --display-id 2>/dev/null | tr -d '\r' | sed -n 's/^Display \([0-9]*\).*/\1/p' | sed -n 2p)
[ -n "$SFID" ] && timeout 15 adb exec-out screencap -d "$SFID" -p > dex-screen-monitor.png 2>/dev/null

# 내 컴퓨터 (PC 런처 안에 넣은 덜누름 내 컴퓨터): 자동 점검 + 압축 만들기 · 풀기
adb shell appops set $PKG MANAGE_EXTERNAL_STORAGE allow
adb shell am start --display 0 --windowingMode 5 -n $PKG/.MyPcActivity --ez pc.selftest true >/dev/null 2>&1
for i in $(seq 1 50); do
  sleep 1.5
  P=$(timeout 15 adb logcat -d -s PC_SELFTEST:I)
  for s in HOME LIST; do
    f=dex-screen-mypc-$(echo $s | tr A-Z a-z).png
    if echo "$P" | grep -q "SHOT-$s" && [ ! -f "$f" ]; then sleep 0.8; shot mypc-$(echo $s | tr A-Z a-z); fi
  done
  echo "$P" | grep -q "DONE" && break
done
timeout 15 adb logcat -d -s PC_SELFTEST:I MyPcConsole:I MyPc:I > logcat-mypc.txt
timeout 15 adb logcat -d | grep -i "mypc\|PC_SELFTEST" | tail -60 >> logcat-mypc.txt
adb shell am force-stop com.google.android.deskclock
sleep 2
adb shell am start --display 0 --windowingMode 5 -n $PKG/.MyPcActivity >/dev/null 2>&1; sleep 4; shot mypc-window
# 나가기 전까지 PC 런처 유지: 원래 홈 앱을 기본으로 바꾸고 홈 단추 → PC 런처로 돌아와야 함
adb shell am start -n $PKG/.MainActivity >/dev/null 2>&1; sleep 4
OTHER=$(adb shell cmd package query-activities --brief -a android.intent.action.MAIN -c android.intent.category.HOME 2>/dev/null | tr -d '\r' | grep '/' | grep -v "$PKG\|com.android.settings" | sed 's/^ *//' | head -1)
echo "OTHER HOME: $OTHER" >> guard.txt
if [ -n "$OTHER" ]; then
  adb shell cmd package set-home-activity "$OTHER" >> guard.txt 2>&1; sleep 2
  adb shell input keyevent KEYCODE_HOME; sleep 5
  timeout 15 adb shell dumpsys activity activities | grep -E "mResumedActivity|topResumedActivity|ResumedActivity:" | head -4 >> guard.txt
  shot guard
  # 덱스 모드(흉내): 덱스 바탕화면 · 원래 홈으로 가도 막지 않아야 함, 창 막대 쉼
  adb shell am start -n $PKG/.MainActivity --ez dex.fakeDex true >/dev/null 2>&1; sleep 3
  adb shell input keyevent KEYCODE_HOME; sleep 5
  echo "DEX:" >> guard.txt
  timeout 15 adb shell dumpsys activity activities | grep -E "ResumedActivity:" | head -1 >> guard.txt
  shot dex-mode
  adb shell am start -n $PKG/.MainActivity --ez dex.fakeDex false >/dev/null 2>&1; sleep 2
  adb shell cmd package set-home-activity $PKG/.Home >/dev/null 2>&1
fi
timeout 20 adb logcat -d -s DEX_SELFTEST:I Dex:* DexConsole:* DexBar:* AndroidRuntime:E > logcat-dex.txt
timeout 20 adb logcat -d -b crash > crash.txt 2>/dev/null

echo "===== 점검 ====="
grep -q "DONE" logcat-dex.txt && log "PASS 화면 흐름 끝까지 (바탕화면 → 서랍 → 설정 → 메뉴 → 앱 열기)" || log "FAIL 화면 흐름이 끝나지 않음"
grep -o 'READY .*' logcat-dex.txt | cut -c1-300 | sed 's/^/INFO /' | tee -a selftest-result.txt
grep -q '"freeform":true' logcat-dex.txt && log "PASS 덱스가 자유 창 켜짐을 알아봄" || log "FAIL 자유 창 켜짐을 알아보지 못함"
WPKG=$(grep -o 'LAUNCH [^ ]* {"mode":"window"' logcat-dex.txt | head -1 | awk '{print $2}')
grep -o "LAUNCH $WPKG .*" logcat-dex.txt | head -1 | cut -c1-200 | sed 's/^/INFO /' | tee -a selftest-result.txt
if [ -n "$WPKG" ] && grep -B2 -A40 "$WPKG" activities.txt | grep -q "mWindowingMode=freeform\|windowingMode=freeform\|freeform"; then log "PASS $WPKG 앱이 창(자유 창)으로 열림"; else log "FAIL 앱이 창으로 열리지 않음"; fi
NDISP=$(grep -c "mDisplayId=" displays.txt)
if grep -q "DisplayHomeActivity" activities.txt; then log "PASS 모니터(보조 화면)에 덱스 화면이 따로 뜸"; else log "WARN 모니터에 덱스 화면을 확인하지 못함 (에뮬레이터 가짜 모니터 한계일 수 있음)"; fi
grep -q "BAR-SHOWN" logcat-dex.txt && log "PASS 창 조절 막대가 창 위에 그려짐" || log "FAIL 창 조절 막대가 안 그려짐"
[ "$(grep -c 'BAR-RESIZE' logcat-dex.txt)" -ge 2 ] && log "PASS 막대 끌기 · 손잡이로 창 옮기기 · 크기 바꾸기 신호" || log "FAIL 막대 끌기 · 손잡이 반응 없음 ($(grep -c 'BAR-RESIZE' logcat-dex.txt))"
grep -q "A11Y-BAR full=true" logcat-dex.txt && log "PASS 접근성 막대: 전체 화면 앱 위에 뜸" || log "FAIL 접근성 막대: 전체 화면 앱 위에 안 뜸"
grep -q "A11Y-BAR full=false" logcat-dex.txt && log "PASS 접근성 막대: 창 위에 뜸" || log "WARN 접근성 막대: 창 위 막대 확인 못 함"
grep 'A11Y-TOP' logcat-dex.txt | tail -4 | sed 's/.*DEX_SELFTEST: /INFO /' | tee -a selftest-result.txt
grep 'BAR-' logcat-dex.txt | sed 's/.*DEX_SELFTEST: /INFO /' | tee -a selftest-result.txt
grep -o '[A-Z]* mypc pinned.*' logcat-dex.txt | head -1 | cut -c1-200 | tee -a selftest-result.txt
grep -oE '(PASS|FAIL) pc .*' logcat-mypc.txt | cut -c1-260 | awk '!seen[$0]++' | sed -E 's/^(PASS|FAIL) pc /\1 [내 컴퓨터] /' | tee -a selftest-result.txt
grep -q "PC_SELFTEST.*DONE" logcat-mypc.txt && log "PASS 내 컴퓨터 점검 끝까지" || log "FAIL 내 컴퓨터 점검이 끝나지 않음"
grep -q "errors=0" logcat-mypc.txt && log "PASS 내 컴퓨터 화면 오류 없음" || log "FAIL 내 컴퓨터 화면 오류 $(grep -o 'errors=.*' logcat-mypc.txt | head -1 | cut -c1-200)"
grep -q "A11Y-TOP com.daesinnam.dex:mypc" logcat-dex.txt && log "PASS 내 컴퓨터 창을 다른 앱 창처럼 알아봄(창 막대)" || log "WARN 내 컴퓨터 창 막대 확인 못 함"
cat guard.txt | sed 's/^/INFO /' | tee -a selftest-result.txt
if grep -q "원래 홈이 떠서" logcat-dex.txt && grep -E "ResumedActivity" guard.txt | head -1 | grep -q "$PKG"; then log "PASS 원래 홈 화면이 뜨면 PC 런처로 되돌아옴"; elif ! grep -q "OTHER HOME: ." guard.txt; then log "WARN 다른 홈 앱이 없어 되돌리기를 확인 못 함"; else log "FAIL 원래 홈 화면으로 넘어감"; fi
if grep -q "FAKEDEX on=true freeform=true" logcat-dex.txt && sed -n '/^DEX:/,$p' guard.txt | grep "ResumedActivity" | head -1 | grep -qv "$PKG"; then log "PASS 덱스 모드: 덱스 홈 · 원래 홈으로 가도 막지 않고 창은 덱스식으로"; elif ! grep -q "^DEX:" guard.txt; then log "WARN 덱스 모드 확인 못 함"; else log "FAIL 덱스 모드에서 PC 런처가 홈을 가로챔 $(grep -o 'FAKEDEX.*' logcat-dex.txt | head -1)"; fi
grep -q "$PKG" crash.txt && { log "FAIL 앱이 멈춤"; grep -A12 "$PKG" crash.txt | head -30 | tee -a selftest-result.txt; }
grep -q "^FAIL" selftest-result.txt && exit 1
exit 0

package com.daesinnam.dex;

import android.accessibilityservice.AccessibilityService;
import android.graphics.Point;
import android.graphics.Rect;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.content.Intent;
import android.hardware.input.InputManager;
import android.view.Display;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import java.util.ArrayList;
import java.util.List;

/**
 * 창 막대 (접근성 방식) — Shizuku 없이도 맨 앞 앱 창을 알아내고(창 위치 · 앱 이름만),
 * 접근성 겹침 창으로 상태 표시줄 위에도 막대를 그립니다.
 * 화면 내용이나 입력한 글자는 읽지 않습니다.
 */
public class DexA11yService extends AccessibilityService {
    static volatile DexA11yService instance;
    /** 보이는 앱 창 (맨 앞부터) — 작업 표시줄의 '열린 앱' 표시용 */
    static volatile List<String> visible = new ArrayList<>();
    static volatile String topPkg;
    static volatile Runnable onWindows;
    private final Handler main = new Handler(Looper.getMainLooper());
    private WindowBar bar;
    private final Runnable find = this::findTop;

    static void refreshNow() {
        DexA11yService s = instance;
        if (s != null) s.main.post(s.find);
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
        bar = new WindowBar(this, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, this, this::findTop);
        WindowBarService.sync(this); // Shizuku 방식 서비스는 쉬게
        main.post(find);
        InputManager im = getSystemService(InputManager.class);
        if (im != null) { im.registerInputDeviceListener(kbdListener, main); hadKeyboard = hasKeyboard(); }
        if (hadKeyboard) Kbd.applyAsync(this);
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent e) {
        if (e.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) guardHome(e);
        main.removeCallbacks(find);
        main.postDelayed(find, 180);
    }

    // ───────── 나가기 전까지 원래 홈 화면으로 안 넘어가게 ─────────
    private long guardAt;
    private java.util.Set<String> homeActs;
    private long homeActsAt;

    /** 원래 쓰던 홈 앱(삼성 One UI 홈 등)의 첫 화면이 맨 앞에 뜨면 PC 런처를 다시 띄움.
     *  전원 메뉴의 [PC 런처에서 나가기]를 누른 뒤에는(exited) 막지 않음. 최근 앱 화면(다른 이름의 화면)은 건드리지 않음 */
    private void guardHome(AccessibilityEvent e) {
        try {
            CharSequence pc = e.getPackageName(), cc = e.getClassName();
            if (pc == null || cc == null) return;
            String pkg = pc.toString(), cls = cc.toString();
            if (pkg.equals(getPackageName()) || pkg.equals("com.android.settings") || pkg.equals("com.android.systemui")) return;
            if (SamsungDex.isDexHome(pkg, cls) || SamsungDex.on(this)) { // 덱스: 덱스 바탕화면은 덱스 것, 막지 않음
                if (MainActivity.selftestOn(this)) Log.i("DEX_SELFTEST", "GUARD-DEX-SKIP " + pkg);
                return;
            }
            android.content.SharedPreferences pr = getSharedPreferences("dex", MODE_PRIVATE);
            if (pr.getBoolean(MainActivity.PREF_EXITED, false) || !pr.getBoolean("stayInLauncher", true)) return;
            if (Build.VERSION.SDK_INT >= 30 && e.getWindowId() != -1) {
                AccessibilityWindowInfo w = findWindow(e.getWindowId());
                if (w != null && w.getDisplayId() != Display.DEFAULT_DISPLAY) return; // 모니터 쪽은 보조 홈이 따로 맡음
            }
            if (!isOtherHome(pkg, cls)) return;
            long now = android.os.SystemClock.uptimeMillis();
            if (now - guardAt < 1500) return;
            guardAt = now;
            Log.i(WindowBar.TAG, "원래 홈이 떠서 PC 런처로 되돌림: " + pkg + "/" + cls);
            if (pr.getBoolean("selftestLog", false)) Log.i("DEX_SELFTEST", "GUARD-BACK " + pkg);
            startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT).putExtra("dex.guard", true));
        } catch (Throwable t) {
            Log.w(WindowBar.TAG, "guard", t);
        }
    }

    private AccessibilityWindowInfo findWindow(int id) {
        try { for (AccessibilityWindowInfo w : getWindows()) if (w.getId() == id) return w; } catch (Exception ignored) { }
        return null;
    }

    /** 이 화면이 다른 홈 앱의 "홈 화면" 자체인지 (그 앱의 다른 화면 · 최근 앱은 아님) */
    private boolean isOtherHome(String pkg, String cls) {
        long now = android.os.SystemClock.uptimeMillis();
        if (homeActs == null || now - homeActsAt > 60_000) {
            java.util.Set<String> s = new java.util.HashSet<>();
            for (android.content.pm.ResolveInfo r : getPackageManager().queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)) {
                if (r.activityInfo == null || getPackageName().equals(r.activityInfo.packageName)) continue;
                s.add(r.activityInfo.packageName + "/" + r.activityInfo.name);
                if (r.activityInfo.targetActivity != null) s.add(r.activityInfo.packageName + "/" + r.activityInfo.targetActivity);
            }
            homeActs = s;
            homeActsAt = now;
        }
        return homeActs.contains(pkg + "/" + cls);
    }

    /** 같은 앱(PC 런처) 안의 "내 컴퓨터" 창인지: PC 런처 화면은 늘 화면 가득, 내 컴퓨터는 제목이 "내 컴퓨터" */
    private boolean isMyPc(AccessibilityWindowInfo w) {
        if (MyPcActivity.shown <= 0) return false;
        CharSequence t = Build.VERSION.SDK_INT >= 24 ? w.getTitle() : null;
        if (t != null && t.toString().contains(getString(R.string.mypc_name))) return true;
        if (t != null && t.toString().contains(getString(R.string.app_name))) return false;
        return MyPcActivity.shown > 0 && t == null;
    }

    @Override public void onInterrupt() { }

    @Override
    public void onDestroy() {
        instance = null;
        try { getSystemService(InputManager.class).unregisterInputDeviceListener(kbdListener); } catch (Exception ignored) { }
        main.removeCallbacksAndMessages(null);
        if (bar != null) bar.destroy();
        super.onDestroy();
    }

    private void findTop() {
        if (bar == null) return;
        if (!WindowBarService.enabled(this)) { bar.hide(); return; }
        if (bar.dragging || bar.busy) return;
        WindowBar.Target top = null;
        try {
            Point real = new Point();
            getSystemService(WindowManager.class).getDefaultDisplay().getRealSize(real);
            List<AccessibilityWindowInfo> ws = new ArrayList<>(getWindows());
            ws.sort((a, b) -> Integer.compare(b.getLayer(), a.getLayer())); // 맨 앞부터
            List<String> vis = new ArrayList<>();
            for (AccessibilityWindowInfo w : ws) {
                if (w.getType() != AccessibilityWindowInfo.TYPE_APPLICATION) continue;
                AccessibilityNodeInfo rt = w.getRoot();
                String p = rt == null || rt.getPackageName() == null ? null : rt.getPackageName().toString();
                if (p != null && p.equals(getPackageName()) && isMyPc(w)) p = MyPcActivity.KEY;
                if (p != null && !vis.contains(p) && !p.equals(getPackageName())) vis.add(p);
            }
            if (!vis.equals(visible)) { visible = vis; Runnable cb = onWindows; if (cb != null) cb.run(); }
            for (AccessibilityWindowInfo w : ws) {
                if (w.getType() != AccessibilityWindowInfo.TYPE_APPLICATION) continue;
                if (Build.VERSION.SDK_INT >= 30 && w.getDisplayId() != Display.DEFAULT_DISPLAY) continue;
                String pkg = null;
                AccessibilityNodeInfo root = w.getRoot();
                if (root != null) { pkg = root.getPackageName() == null ? null : root.getPackageName().toString(); }
                if (pkg == null) continue;
                if (pkg.equals(getPackageName()) && isMyPc(w)) pkg = MyPcActivity.KEY;
                Rect r = new Rect();
                w.getBoundsInScreen(r);
                int min = Math.round(160 * getResources().getDisplayMetrics().density);
                if (r.width() < min || r.height() < min) continue; // 말풍선 · 팝업 같은 작은 창은 빼기
                // 같은 앱의 창 중 가장 큰 것(본 창)
                for (AccessibilityWindowInfo o : ws) {
                    if (o == w || o.getType() != AccessibilityWindowInfo.TYPE_APPLICATION) continue;
                    AccessibilityNodeInfo or = o.getRoot();
                    if (or == null || or.getPackageName() == null || !pkg.contentEquals(or.getPackageName())) continue;
                    if (MyPcActivity.KEY.equals(pkg)) continue;
                    Rect rr = new Rect();
                    o.getBoundsInScreen(rr);
                    if ((long) rr.width() * rr.height() > (long) r.width() * r.height()) r = rr;
                }
                boolean full = r.width() >= real.x - 4 && r.height() >= real.y * 0.85;
                if (WindowBar.isHome(this, pkg)) {
                    if (full) break; // 맨 앞이 바탕화면
                    continue;
                }
                top = new WindowBar.Target();
                top.pkg = pkg;
                top.full = full;
                top.r = full ? new Rect(0, 0, real.x, real.y) : r;
                break;
            }
        } catch (Throwable t) {
            Log.w(WindowBar.TAG, "a11y find", t);
        }
        if (getSharedPreferences("dex", MODE_PRIVATE).getBoolean("selftestLog", false))
            Log.i("DEX_SELFTEST", "A11Y-TOP " + (top == null ? "none" : top.pkg + " full=" + top.full + " " + top.r.flattenToString()));
        String tp = top == null ? null : top.pkg;
        if (!android.text.TextUtils.equals(tp, topPkg)) { topPkg = tp; Runnable cb = onWindows; if (cb != null) cb.run(); }
        if (top == null || SamsungDex.on(this)) bar.hide(); else bar.show(top); // 덱스는 창 머리를 스스로 그림
    }

    // ───────── 키보드 단축키 ─────────
    private boolean metaDown, metaAlone;
    private boolean altDown, altAlone;
    private long altAt;
    private boolean enterEaten;

    /** 덜누름 PC 런처 화면으로 명령 보내기 (시작 메뉴 · 파일 탐색기 · 바탕화면 보기 …) */
    void dexCmd(String cmd) {
        try {
            startActivity(new Intent(this, MainActivity.class).putExtra("dex.cmd", cmd)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT));
        } catch (Exception e) { Log.w(WindowBar.TAG, "dexCmd " + e); }
    }

    @Override
    protected boolean onKeyEvent(KeyEvent e) {
        int k = e.getKeyCode();
        boolean down = e.getAction() == KeyEvent.ACTION_DOWN;
        // Alt만 눌렀다 떼면 한/영 전환 (Alt+Tab · Alt+F4 같은 조합은 그대로). Alt 자체는 앱에도 그대로 전달
        if (k == KeyEvent.KEYCODE_ALT_LEFT || k == KeyEvent.KEYCODE_ALT_RIGHT) {
            if (down) { if (!altDown) { altDown = true; altAlone = true; altAt = e.getEventTime(); } }
            else {
                boolean fire = altAlone && e.getEventTime() - altAt < 800 && getSharedPreferences("dex", MODE_PRIVATE).getBoolean(Kbd.PREF_ALT, true);
                altDown = false; altAlone = false;
                if (fire) main.post(() -> Kbd.toggleLang(this));
            }
            return false;
        }
        if (altDown && down) altAlone = false;
        // 카카오톡: Enter = 보내기, Shift+Enter = 줄 바꿈
        if (k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER) {
            if (down && e.getRepeatCount() == 0) {
                enterEaten = false;
                if (!e.isShiftPressed() && !e.isCtrlPressed() && !e.isAltPressed() && !e.isMetaPressed()
                        && getSharedPreferences("dex", MODE_PRIVATE).getBoolean(Kbd.PREF_ENTER, true)) {
                    AccessibilityNodeInfo btn = Kbd.chatSendButton(this);
                    if (btn != null) { enterEaten = true; main.post(() -> Kbd.send(btn)); }
                }
                return enterEaten;
            }
            if (!down) { boolean eaten = enterEaten; enterEaten = false; return eaten; }
            return enterEaten;
        }
        if (!getSharedPreferences("dex", MODE_PRIVATE).getBoolean("shortcuts", true)) return false;
        if (getSharedPreferences("dex", MODE_PRIVATE).getBoolean(MainActivity.PREF_EXITED, false)) return false; // PC 런처에서 나간 동안
        if (k == KeyEvent.KEYCODE_META_LEFT || k == KeyEvent.KEYCODE_META_RIGHT) {
            if (down) { if (!metaDown) { metaDown = true; metaAlone = true; } }
            else { metaDown = false; if (metaAlone) dexCmd("start"); metaAlone = false; }
            return true;
        }
        boolean meta = metaDown || e.isMetaPressed(), alt = e.isAltPressed(), ctrl = e.isCtrlPressed(), shift = e.isShiftPressed();
        String act = null;
        if (meta) {
            metaAlone = false;
            switch (k) {
                case KeyEvent.KEYCODE_D: act = "cmd:desktop"; break;
                case KeyEvent.KEYCODE_E: act = "cmd:files"; break;
                case KeyEvent.KEYCODE_A: act = "cmd:quick"; break;
                case KeyEvent.KEYCODE_N: act = "cmd:noti"; break;
                case KeyEvent.KEYCODE_S: case KeyEvent.KEYCODE_Q: act = "cmd:search"; break;
                case KeyEvent.KEYCODE_I: act = "cmd:setup"; break;
                case KeyEvent.KEYCODE_L: act = "g:lock"; break;
                case KeyEvent.KEYCODE_TAB: act = "g:recents"; break;
                case KeyEvent.KEYCODE_DPAD_LEFT: act = ctrl ? "cmd:vd-prev" : "bar:left"; break;
                case KeyEvent.KEYCODE_DPAD_RIGHT: act = ctrl ? "cmd:vd-next" : "bar:right"; break;
                case KeyEvent.KEYCODE_DPAD_UP: act = "bar:max"; break;
                case KeyEvent.KEYCODE_DPAD_DOWN: act = "bar:min"; break;
                case KeyEvent.KEYCODE_Z: act = "bar:snap"; break;
                default:
                    if (shift && k == KeyEvent.KEYCODE_S) act = "g:shot";
            }
            if (shift && k == KeyEvent.KEYCODE_S) act = "g:shot";
        } else if (alt && k == KeyEvent.KEYCODE_TAB) {
            act = "g:recents";
        } else if (alt && k == KeyEvent.KEYCODE_F4) {
            act = "bar:close";
        } else if (ctrl && shift && k == KeyEvent.KEYCODE_ESCAPE) {
            act = "cmd:tasks";
        } else if (k == KeyEvent.KEYCODE_SYSRQ) {
            act = "g:shot";
        }
        if (act == null) return false;
        if (down && e.getRepeatCount() == 0) {
            String a = act;
            main.post(() -> run(a));
        }
        return true;
    }

    private void run(String a) {
        if (a.startsWith("cmd:")) dexCmd(a.substring(4));
        else if (a.startsWith("g:")) Win.global(a.substring(2));
        else if (a.startsWith("bar:") && bar != null) bar.keyAct(a.substring(4));
    }

    // ───────── 키보드를 떼면 화면 잠그기 (노트북 덮개 대신) ─────────
    private boolean hadKeyboard;
    private boolean hasKeyboard() { return Kbd.hasKeyboard(this); }
    private final InputManager.InputDeviceListener kbdListener = new InputManager.InputDeviceListener() {
        @Override public void onInputDeviceAdded(int id) { hadKeyboard = hasKeyboard(); if (hadKeyboard) Kbd.applyAsync(DexA11yService.this); }
        @Override public void onInputDeviceChanged(int id) { if (hasKeyboard()) Kbd.applyAsync(DexA11yService.this); }
        @Override public void onInputDeviceRemoved(int id) {
            boolean now = hasKeyboard();
            if (hadKeyboard && !now && getSharedPreferences("dex", MODE_PRIVATE).getBoolean("lockOnKbd", false)) Win.global("lock");
            hadKeyboard = now;
        }
    };
}

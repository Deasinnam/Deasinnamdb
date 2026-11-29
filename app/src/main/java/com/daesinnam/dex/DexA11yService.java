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
    /** 보이는 앱 창 (맨 앞부터) — 덱스 작업 표시줄의 '열린 앱' 표시용 */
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
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent e) {
        main.removeCallbacks(find);
        main.postDelayed(find, 180);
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
                Rect r = new Rect();
                w.getBoundsInScreen(r);
                int min = Math.round(160 * getResources().getDisplayMetrics().density);
                if (r.width() < min || r.height() < min) continue; // 말풍선 · 팝업 같은 작은 창은 빼기
                // 같은 앱의 창 중 가장 큰 것(본 창)
                for (AccessibilityWindowInfo o : ws) {
                    if (o == w || o.getType() != AccessibilityWindowInfo.TYPE_APPLICATION) continue;
                    AccessibilityNodeInfo or = o.getRoot();
                    if (or == null || or.getPackageName() == null || !pkg.contentEquals(or.getPackageName())) continue;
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
        if (top == null) bar.hide(); else bar.show(top);
    }

    // ───────── 키보드 단축키 ─────────
    private boolean metaDown, metaAlone;

    /** 덜누름 덱스 화면으로 명령 보내기 (시작 메뉴 · 파일 탐색기 · 바탕화면 보기 …) */
    void dexCmd(String cmd) {
        try {
            startActivity(new Intent(this, MainActivity.class).putExtra("dex.cmd", cmd)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT));
        } catch (Exception e) { Log.w(WindowBar.TAG, "dexCmd " + e); }
    }

    @Override
    protected boolean onKeyEvent(KeyEvent e) {
        if (!getSharedPreferences("dex", MODE_PRIVATE).getBoolean("shortcuts", true)) return false;
        int k = e.getKeyCode();
        boolean down = e.getAction() == KeyEvent.ACTION_DOWN;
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
    private boolean hasKeyboard() {
        for (int id : InputDevice.getDeviceIds()) {
            InputDevice d = InputDevice.getDevice(id);
            if (d != null && !d.isVirtual() && d.getKeyboardType() == InputDevice.KEYBOARD_TYPE_ALPHABETIC && (d.getSources() & InputDevice.SOURCE_KEYBOARD) != 0) return true;
        }
        return false;
    }
    private final InputManager.InputDeviceListener kbdListener = new InputManager.InputDeviceListener() {
        @Override public void onInputDeviceAdded(int id) { hadKeyboard = hasKeyboard(); }
        @Override public void onInputDeviceChanged(int id) { }
        @Override public void onInputDeviceRemoved(int id) {
            boolean now = hasKeyboard();
            if (hadKeyboard && !now && getSharedPreferences("dex", MODE_PRIVATE).getBoolean("lockOnKbd", false)) Win.global("lock");
            hadKeyboard = now;
        }
    };
}

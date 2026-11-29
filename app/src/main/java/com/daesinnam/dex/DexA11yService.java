package com.daesinnam.dex;

import android.accessibilityservice.AccessibilityService;
import android.graphics.Point;
import android.graphics.Rect;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.Display;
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
        if (top == null) bar.hide(); else bar.show(top);
    }
}

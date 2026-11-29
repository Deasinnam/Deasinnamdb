package com.daesinnam.dex;

import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Point;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.Settings;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 창 조절 막대 — 시스템이 창 위에 옮기기·크기 조절 막대를 그려 주지 않는 태블릿에서
 * 맨 앞 창 위에 덜누름 덱스가 직접 막대(끌어서 옮기기 · 절반/최대/닫기)와
 * 오른쪽 아래 크기 손잡이를 그립니다. 실제로 창을 옮기는 일은 Shizuku의 `am task resize`.
 */
public class WindowBarService extends Service {
    static final String TAG = "DexBar";
    static final String PREF_ON = "windowBars";

    private WindowManager wm;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private LinearLayout bar;
    private TextView title, maxBtn;
    private View grip;
    private WindowManager.LayoutParams barLp, gripLp;
    private TaskParser.T cur;            // 막대를 그린 창
    private Rect before;                 // 최대로 키우기 전 자리 (되돌리기)
    private boolean dragging, busy, polling;
    private Rect testRect;               // 에뮬레이터 점검용 (Shizuku 없이 그리기만)

    static boolean canRun(Context c) {
        return Settings.canDrawOverlays(c) && Shizu.granted()
                && c.getSharedPreferences("dex", MODE_PRIVATE).getBoolean(PREF_ON, true);
    }

    static void sync(Context c) {
        Intent i = new Intent(c, WindowBarService.class);
        try {
            if (canRun(c)) c.startService(i); else c.stopService(i);
        } catch (Exception e) {
            Log.w(TAG, "sync", e);
        }
    }

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override
    public void onCreate() {
        super.onCreate();
        wm = getSystemService(WindowManager.class);
        buildViews();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && intent.hasExtra("test_rect")) {
            testRect = Rect.unflattenFromString(intent.getStringExtra("test_rect"));
            TaskParser.T t = new TaskParser.T();
            t.task = -1; t.pkg = "com.android.settings";
            t.l = testRect.left; t.t = testRect.top; t.r = testRect.right; t.b = testRect.bottom;
            show(t);
            return START_NOT_STICKY;
        }
        main.removeCallbacks(tick);
        main.post(tick);
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        main.removeCallbacksAndMessages(null);
        hide();
        worker.shutdownNow();
        super.onDestroy();
    }

    private int dp(float v) { return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics())); }

    // ───────── 맨 앞 창 찾기 ─────────
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (testRect != null) return;
            if (!canRun(WindowBarService.this)) { stopSelf(); return; }
            PowerManager pm = getSystemService(PowerManager.class);
            boolean on = pm == null || pm.isInteractive();
            if (on && !dragging && !busy && !polling) poll();
            main.postDelayed(this, on ? 800 : 3000);
        }
    };

    private void poll() {
        polling = true;
        worker.submit(() -> {
            TaskParser.T top = null;
            try {
                String out = Shizu.run("am stack list", 1500);
                List<TaskParser.T> all = TaskParser.stackList(out);
                if (all.isEmpty()) all = TaskParser.dumpsys(Shizu.run("dumpsys activity activities", 2500));
                Point real = new Point();
                wm.getDefaultDisplay().getRealSize(real);
                for (TaskParser.T t : all) {
                    if (t.display > 0 || !t.visible || !t.hasBounds) continue;
                    if (getPackageName().equals(t.pkg) || isHome(t.pkg)) continue;
                    int w = t.r - t.l, h = t.b - t.t;
                    if (w <= 0 || h <= 0) continue;
                    boolean full = t.l <= 0 && t.t <= 0 && t.r >= real.x && t.b >= real.y;
                    if (full) break;            // 맨 앞이 전체 화면 앱이면 막대 없음
                    top = t;                    // 목록은 맨 앞 창부터
                    break;
                }
            } catch (Throwable e) {
                Log.w(TAG, "poll", e);
            }
            TaskParser.T f = top;
            main.post(() -> { polling = false; if (!dragging && !busy) { if (f == null) hide(); else show(f); } });
        });
    }

    private String homePkg;
    private boolean isHome(String pkg) {
        if (homePkg == null) {
            Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
            android.content.pm.ResolveInfo ri = getPackageManager().resolveActivity(i, PackageManager.MATCH_DEFAULT_ONLY);
            homePkg = ri != null && ri.activityInfo != null ? ri.activityInfo.packageName : "";
        }
        return pkg.equals(homePkg) || pkg.contains("launcher") || pkg.equals("com.android.systemui");
    }

    // ───────── 막대 그리기 ─────────
    private void buildViews() {
        bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xF0181C30);
        bg.setCornerRadii(new float[]{dp(10), dp(10), dp(10), dp(10), 0, 0, 0, 0});
        bg.setStroke(dp(1), 0x33FFFFFF);
        bar.setBackground(bg);
        bar.setPadding(dp(12), 0, dp(4), 0);

        title = new TextView(this);
        title.setTextColor(0xFFE8EBFF);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        bar.addView(title, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f));
        title.setGravity(Gravity.CENTER_VERTICAL);

        bar.addView(btn("◧", "왼쪽 절반", v -> act("left")));
        bar.addView(btn("◨", "오른쪽 절반", v -> act("right")));
        maxBtn = btn("□", "최대로", v -> act(isMax() ? "restore" : "max"));
        bar.addView(maxBtn);
        TextView close = btn("✕", "닫기", v -> act("close"));
        close.setTextColor(0xFFFF8A8A);
        bar.addView(close);

        // 막대를 끌면 창 옮기기
        bar.setOnTouchListener(new View.OnTouchListener() {
            float sx, sy; int ox, oy; boolean moved;
            @Override public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN: sx = e.getRawX(); sy = e.getRawY(); ox = barLp.x; oy = barLp.y; moved = false; dragging = true; return true;
                    case MotionEvent.ACTION_MOVE: {
                        int dx = Math.round(e.getRawX() - sx), dy = Math.round(e.getRawY() - sy);
                        if (Math.abs(dx) + Math.abs(dy) > dp(4)) moved = true;
                        barLp.x = ox + dx; barLp.y = oy + dy; safeUpdate(bar, barLp);
                        gripLp.x = cur.r - gripSize() + dx; gripLp.y = cur.b - gripSize() + dy; safeUpdate(grip, gripLp);
                        return true;
                    }
                    case MotionEvent.ACTION_UP: case MotionEvent.ACTION_CANCEL: {
                        dragging = false;
                        if (!moved || cur == null) return true;
                        int dx = barLp.x - ox, dy = barLp.y - oy;
                        Rect r = new Rect(cur.l + dx, cur.t + dy, cur.r + dx, cur.b + dy);
                        clampTop(r);
                        resize(r);
                        return true;
                    }
                }
                return false;
            }
        });

        // 오른쪽 아래 손잡이를 끌면 크기 바꾸기
        grip = new View(this);
        GradientDrawable gbg = new GradientDrawable();
        gbg.setColor(0xCC5468FF);
        gbg.setCornerRadii(new float[]{dp(14), dp(14), 0, 0, dp(6), dp(6), 0, 0});
        grip.setBackground(gbg);
        grip.setContentDescription("창 크기 바꾸기");
        grip.setOnTouchListener(new View.OnTouchListener() {
            float sx, sy; int ox, oy;
            @Override public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN: sx = e.getRawX(); sy = e.getRawY(); ox = gripLp.x; oy = gripLp.y; dragging = true; return true;
                    case MotionEvent.ACTION_MOVE:
                        gripLp.x = ox + Math.round(e.getRawX() - sx); gripLp.y = oy + Math.round(e.getRawY() - sy); safeUpdate(grip, gripLp);
                        return true;
                    case MotionEvent.ACTION_UP: case MotionEvent.ACTION_CANCEL: {
                        dragging = false;
                        if (cur == null) return true;
                        int r = gripLp.x + gripSize(), b = gripLp.y + gripSize();
                        r = Math.max(r, cur.l + dp(280)); b = Math.max(b, cur.t + dp(200));
                        resize(new Rect(cur.l, cur.t, r, b));
                        return true;
                    }
                }
                return false;
            }
        });

        int type = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY;
        int fl = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS;
        barLp = new WindowManager.LayoutParams(dp(300), barH(), type, fl, PixelFormat.TRANSLUCENT);
        gripLp = new WindowManager.LayoutParams(gripSize(), gripSize(), type, fl, PixelFormat.TRANSLUCENT);
        for (WindowManager.LayoutParams lp : new WindowManager.LayoutParams[]{barLp, gripLp}) {
            lp.gravity = Gravity.TOP | Gravity.START;
            lp.setTitle("DexWindowBar");
            if (Build.VERSION.SDK_INT >= 30) lp.setFitInsetsTypes(0);
            if (Build.VERSION.SDK_INT >= 28) lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
    }

    private TextView btn(String t, String desc, View.OnClickListener l) {
        TextView b = new TextView(this);
        b.setText(t);
        b.setTextColor(0xFFDDE2FF);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        b.setGravity(Gravity.CENTER);
        b.setContentDescription(desc);
        b.setOnClickListener(l);
        android.util.TypedValue tv = new android.util.TypedValue();
        getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, tv, true);
        if (tv.resourceId != 0) b.setBackgroundResource(tv.resourceId);
        b.setLayoutParams(new LinearLayout.LayoutParams(dp(40), LinearLayout.LayoutParams.MATCH_PARENT));
        return b;
    }

    private int barH() { return dp(34); }
    private int gripSize() { return dp(26); }

    private int statusTop() {
        int id = getResources().getIdentifier("status_bar_height", "dimen", "android");
        return id > 0 ? getResources().getDimensionPixelSize(id) : dp(24);
    }

    private void show(TaskParser.T t) {
        boolean same = cur != null && cur.task == t.task && cur.l == t.l && cur.t == t.t && cur.r == t.r && cur.b == t.b && bar.isAttachedToWindow();
        if (cur == null || cur.task != t.task) before = null;
        cur = t;
        if (same) return;
        title.setText(label(t.pkg));
        maxBtn.setText(isMax() ? "❐" : "□");
        int w = t.r - t.l;
        barLp.width = Math.max(dp(220), w);
        barLp.x = t.l;
        // 창 바로 위에 붙이고, 자리가 없으면(상태 표시줄) 창 안쪽 맨 위에
        barLp.y = t.t - barH() >= statusTop() ? t.t - barH() : t.t;
        gripLp.x = t.r - gripSize();
        gripLp.y = t.b - gripSize();
        attach(bar, barLp);
        attach(grip, gripLp);
        if (testRect != null) Log.i("DEX_SELFTEST", "BAR-SHOWN attached=" + bar.isAttachedToWindow() + " overlay=" + Settings.canDrawOverlays(this) + " " + barLp.x + " " + barLp.y + " " + barLp.width + " " + barLp.height + " grip " + gripLp.x + " " + gripLp.y + " " + gripSize());
    }

    private void hide() {
        cur = null;
        detach(bar);
        detach(grip);
    }

    private void attach(View v, WindowManager.LayoutParams lp) {
        try {
            if (v.isAttachedToWindow()) wm.updateViewLayout(v, lp); else wm.addView(v, lp);
        } catch (Exception e) {
            Log.w(TAG, "attach", e);
            if (testRect != null) Log.i("DEX_SELFTEST", "BAR-ATTACH-FAIL " + e);
        }
    }

    private void safeUpdate(View v, WindowManager.LayoutParams lp) {
        try { if (v.isAttachedToWindow()) wm.updateViewLayout(v, lp); } catch (Exception ignored) { }
    }

    private void detach(View v) {
        try { if (v != null && v.isAttachedToWindow()) wm.removeView(v); } catch (Exception ignored) { }
    }

    private String label(String pkg) {
        try {
            ApplicationInfo ai = getPackageManager().getApplicationInfo(pkg, 0);
            return getPackageManager().getApplicationLabel(ai).toString();
        } catch (Exception e) {
            return pkg;
        }
    }

    // ───────── 창 옮기기 · 크기 ─────────
    private Rect work() {
        Rect saved = Rect.unflattenFromString(getSharedPreferences("dex", MODE_PRIVATE).getString("work", ""));
        if (saved != null && saved.height() > dp(200)) { saved.top = Math.max(saved.top, statusTop()) + barH(); return saved; }
        Point real = new Point();
        wm.getDefaultDisplay().getRealSize(real);
        int nav = 0;
        int id = getResources().getIdentifier("navigation_bar_height", "dimen", "android");
        if (id > 0) nav = getResources().getDimensionPixelSize(id);
        float bar = getSharedPreferences("dex", MODE_PRIVATE).getFloat("taskbarPx", dp(52));
        return new Rect(0, statusTop() + barH(), real.x, real.y - nav - Math.round(bar));
    }

    private boolean isMax() {
        if (cur == null) return false;
        Rect w = work();
        return cur.l <= w.left + dp(8) && cur.r >= w.right - dp(8) && cur.b >= w.bottom - dp(8);
    }

    private void clampTop(Rect r) {
        Rect w = work();
        if (r.top < w.top) r.offset(0, w.top - r.top);
        if (r.top > w.bottom - dp(60)) r.offset(0, w.bottom - dp(60) - r.top);
        if (r.right < dp(80)) r.offset(dp(80) - r.right, 0);
        if (r.left > w.right - dp(80)) r.offset(w.right - dp(80) - r.left, 0);
    }

    private void act(String a) {
        if (cur == null) return;
        Rect w = work();
        Rect r;
        switch (a) {
            case "left": r = new Rect(w.left, w.top, w.centerX(), w.bottom); break;
            case "right": r = new Rect(w.centerX(), w.top, w.right, w.bottom); break;
            case "max": before = new Rect(cur.l, cur.t, cur.r, cur.b); r = new Rect(w); break;
            case "restore": {
                r = before != null ? before : new Rect(w.left + w.width() / 5, w.top + w.height() / 8, w.right - w.width() / 5, w.bottom - w.height() / 8);
                before = null;
                break;
            }
            case "close": {
                int task = cur.task;
                hide();
                busy = true;
                worker.submit(() -> { Shizu.run("am stack remove " + task, 2500); main.post(() -> busy = false); });
                return;
            }
            default: return;
        }
        if (!"max".equals(a) && !"restore".equals(a)) before = null;
        resize(r);
    }

    private void resize(Rect r) {
        if (cur == null) return;
        TaskParser.T t = cur;
        if (t.task < 0) { // 점검용
            t.l = r.left; t.t = r.top; t.r = r.right; t.b = r.bottom; cur = null; show(t);
            Log.i("DEX_SELFTEST", "BAR-RESIZE " + r.flattenToString());
            return;
        }
        busy = true;
        worker.submit(() -> {
            String out = Shizu.run(String.format(Locale.ROOT, "am task resize %d %d %d %d %d", t.task, r.left, r.top, r.right, r.bottom), 2500);
            Log.i(TAG, "resize " + t.task + " " + r + " → " + out);
            main.post(() -> { busy = false; cur = null; poll(); });
        });
    }
}

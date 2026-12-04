package com.daesinnam.sagwa;

import android.accessibilityservice.AccessibilityService;
import android.app.ActivityOptions;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.PixelFormat;
import android.graphics.Point;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 앱 창 위 '창 막대' — 시스템이 창 조절 막대를 그려 주지 않는 태블릿용.
 *  · 창(자유 창): 창 바로 위에 막대 [이름 · — ◧ ◨ □ ✕] + 오른쪽 아래 크기 손잡이 (끌어서 옮기기 · 크기는 Shizuku)
 *  · 전체 화면 앱: 화면 맨 위 가운데에 작은 막대 [이름 · — 최소화 · ◧ 나란히 · ▢ 창으로 · ✕ 닫기]
 * 그리는 곳: 접근성 서비스가 켜져 있으면 접근성 겹침 창(상태 표시줄 위에도 그려짐), 아니면 '다른 앱 위에 표시'.
 */
final class WindowBar {
    static final String TAG = "DexBar";

    static final class Target {
        int task = -1;
        String pkg;
        Rect r = new Rect();
        boolean full;
        boolean same(Target o) { return o != null && TextUtils.equals(pkg, o.pkg) && task == o.task && r.equals(o.r) && full == o.full; }
    }

    private final Context ctx;
    private final WindowManager wm;
    private final AccessibilityService a11y;   // 없으면 null
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Runnable refresh;           // 창이 바뀐 뒤 다시 찾기

    private LinearLayout bar;
    private TextView title, minB, leftB, rightB, maxB, closeB, dots;
    private boolean expanded;   // iPad처럼: 평소엔 ••• 만, 누르면 펼침
    private final Runnable collapse = () -> { if (this.expanded) { this.expanded = false; Target c = this.cur; this.cur = null; if (c != null) show(c); } };
    private View grip;
    private WindowManager.LayoutParams barLp, gripLp;
    private Target cur;
    private Rect before;
    boolean dragging, busy;
    boolean test;

    WindowBar(Context ctx, int overlayType, AccessibilityService a11y, Runnable refresh) {
        this.ctx = ctx;
        this.a11y = a11y;
        this.refresh = refresh;
        wm = ctx.getSystemService(WindowManager.class);
        build(overlayType);
    }

    int dp(float v) { return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, ctx.getResources().getDisplayMetrics())); }

    SharedPreferences prefs() { return ctx.getSharedPreferences("dex", Context.MODE_PRIVATE); }

    boolean canMove() { return test || Shizu.granted(); }

    // ───────── 그리기 ─────────
    private void build(int type) {
        bar = new LinearLayout(ctx);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(12), 0, dp(4), 0);

        dots = btn("•••", "멀티태스킹 (누르면 펼침)", v -> {
            expanded = !expanded;
            Target c = cur; cur = null;
            if (c != null) show(c);
            main.removeCallbacks(collapse);
            if (expanded) main.postDelayed(collapse, 6000);
        });
        dots.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        dots.setLetterSpacing(-0.05f);
        bar.addView(dots);
        title = new TextView(ctx);
        title.setTextColor(0xFFE8EBFF);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setGravity(Gravity.CENTER_VERTICAL);
        title.setMaxWidth(dp(260));
        bar.addView(title, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f));

        minB = btn("—", "최소화 (바탕화면 보기)", v -> act("min"));
        leftB = btn("◧", "왼쪽 절반", v -> act(cur != null && (cur.full || !canMove()) ? "split" : "left"));
        rightB = btn("◨", "오른쪽 절반", v -> act("right"));
        maxB = btn("□", "최대로", v -> {
            if (cur == null) return;
            if (cur.full) act("window");
            else if (!canMove()) act("full");
            else act(isMax() ? "restore" : "max");
        });
        maxB.setOnLongClickListener(v -> { snap(); return true; });
        maxB.setOnHoverListener((v, e) -> {
            if (e.getAction() == MotionEvent.ACTION_HOVER_ENTER) main.postDelayed(snapLater, 550);
            else if (e.getAction() == MotionEvent.ACTION_HOVER_EXIT) main.removeCallbacks(snapLater);
            return false;
        });
        closeB = btn("✕", "닫기", v -> act("close"));
        closeB.setTextColor(0xFFFF8A8A);
        for (View b : new View[]{minB, leftB, rightB, maxB, closeB}) bar.addView(b);

        View.OnTouchListener mover = new View.OnTouchListener() {
            float sx, sy; int ox, oy; boolean moved;
            @Override public boolean onTouch(View v, MotionEvent e) {
                if (cur == null || cur.full || !canMove()) return false;
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN: sx = e.getRawX(); sy = e.getRawY(); ox = barLp.x; oy = barLp.y; moved = false; dragging = true; return true;
                    case MotionEvent.ACTION_MOVE: {
                        int dx = Math.round(e.getRawX() - sx), dy = Math.round(e.getRawY() - sy);
                        if (Math.abs(dx) + Math.abs(dy) > dp(4)) moved = true;
                        barLp.x = ox + dx; barLp.y = oy + dy; update(bar, barLp);
                        gripLp.x = cur.r.right - grip() + dx; gripLp.y = cur.r.bottom - grip() + dy; update(grip, gripLp);
                        return true;
                    }
                    case MotionEvent.ACTION_UP: case MotionEvent.ACTION_CANCEL: {
                        dragging = false;
                        if (!moved) { if (v == dots && e.getActionMasked() == MotionEvent.ACTION_UP) v.performClick(); return true; }
                        Rect r = new Rect(cur.r);
                        r.offset(barLp.x - ox, barLp.y - oy);
                        clamp(r);
                        resize(r);
                        return true;
                    }
                }
                return false;
            }
        };
        bar.setOnTouchListener(mover);
        dots.setOnTouchListener(mover);

        grip = new View(ctx);
        GradientDrawable g = new GradientDrawable();
        g.setColor(0xCC5468FF);
        g.setCornerRadii(new float[]{dp(14), dp(14), 0, 0, dp(6), dp(6), 0, 0});
        grip.setBackground(g);
        grip.setContentDescription("창 크기 바꾸기");
        grip.setOnTouchListener(new View.OnTouchListener() {
            float sx, sy; int ox, oy;
            @Override public boolean onTouch(View v, MotionEvent e) {
                if (cur == null) return false;
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN: sx = e.getRawX(); sy = e.getRawY(); ox = gripLp.x; oy = gripLp.y; dragging = true; return true;
                    case MotionEvent.ACTION_MOVE:
                        gripLp.x = ox + Math.round(e.getRawX() - sx); gripLp.y = oy + Math.round(e.getRawY() - sy); update(grip, gripLp);
                        return true;
                    case MotionEvent.ACTION_UP: case MotionEvent.ACTION_CANCEL: {
                        dragging = false;
                        int r = Math.max(gripLp.x + grip(), cur.r.left + dp(280)), b = Math.max(gripLp.y + grip(), cur.r.top + dp(200));
                        resize(new Rect(cur.r.left, cur.r.top, r, b));
                        return true;
                    }
                }
                return false;
            }
        });

        int fl = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS;
        barLp = new WindowManager.LayoutParams(dp(300), dp(34), type, fl, PixelFormat.TRANSLUCENT);
        gripLp = new WindowManager.LayoutParams(grip(), grip(), type, fl, PixelFormat.TRANSLUCENT);
        for (WindowManager.LayoutParams lp : new WindowManager.LayoutParams[]{barLp, gripLp}) {
            lp.gravity = Gravity.TOP | Gravity.START;
            lp.setTitle("DexWindowBar");
            if (Build.VERSION.SDK_INT >= 30) lp.setFitInsetsTypes(0);
            if (Build.VERSION.SDK_INT >= 28) lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
    }

    private TextView btn(String t, String desc, View.OnClickListener l) {
        TextView b = new TextView(ctx);
        b.setText(t);
        b.setTextColor(0xFFDDE2FF);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        b.setGravity(Gravity.CENTER);
        b.setContentDescription(desc);
        b.setOnClickListener(l);
        b.setOnLongClickListener(v -> { Toast.makeText(ctx, desc, Toast.LENGTH_SHORT).show(); return true; });
        TypedValue tv = new TypedValue();
        ctx.getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, tv, true);
        if (tv.resourceId != 0) b.setBackgroundResource(tv.resourceId);
        b.setLayoutParams(new LinearLayout.LayoutParams(dp(40), LinearLayout.LayoutParams.MATCH_PARENT));
        return b;
    }

    int grip() { return dp(26); }

    // ───────── 키보드 단축키에서 ─────────
    void keyAct(String a) {
        if (cur == null) { if ("min".equals(a)) return; return; }
        switch (a) {
            case "left": case "right": act(canMove() && !cur.full ? a : "split"); break;
            case "max": if (cur.full) return; act(canMove() ? (isMax() ? "restore" : "max") : "full"); break;
            case "min": act("min"); break;
            case "close": act("close"); break;
            case "snap": snap(); break;
        }
    }

    // ───────── 창 배치 고르기 (스냅 레이아웃) ─────────
    private LinearLayout snapView;
    private final Runnable snapLater = this::snap;

    private void snap() {
        if (cur == null || cur.full) return;
        if (!canMove()) { toast("창 배치는 Shizuku 연결이 필요해요"); return; }
        hideSnap();
        Rect w = work();
        int W = w.width(), H = w.height(), x = w.left, y = w.top;
        Object[][] opts = {
                {"◧ 왼쪽 ½", new Rect(x, y, x + W / 2, y + H)}, {"◨ 오른쪽 ½", new Rect(x + W / 2, y, x + W, y + H)}, {"□ 최대", new Rect(w)},
                {"왼쪽 ⅔", new Rect(x, y, x + W * 2 / 3, y + H)}, {"오른쪽 ⅓", new Rect(x + W * 2 / 3, y, x + W, y + H)}, {"▢ 가운데", new Rect(x + W / 6, y + H / 10, x + W * 5 / 6, y + H * 9 / 10)},
                {"왼쪽 ⅓", new Rect(x, y, x + W / 3, y + H)}, {"오른쪽 ⅔", new Rect(x + W / 3, y, x + W, y + H)}, {"가운데 ⅓", new Rect(x + W / 3, y, x + W * 2 / 3, y + H)},
                {"↖ ¼", new Rect(x, y, x + W / 2, y + H / 2)}, {"↗ ¼", new Rect(x + W / 2, y, x + W, y + H / 2)}, {"", null},
                {"↙ ¼", new Rect(x, y + H / 2, x + W / 2, y + H)}, {"↘ ¼", new Rect(x + W / 2, y + H / 2, x + W, y + H)}, {"", null}};
        snapView = new LinearLayout(ctx);
        snapView.setOrientation(LinearLayout.VERTICAL);
        snapView.setPadding(dp(8), dp(8), dp(8), dp(8));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xF5181C30); bg.setCornerRadius(dp(12)); bg.setStroke(dp(1), 0x33FFFFFF);
        snapView.setBackground(bg);
        TextView head = new TextView(ctx);
        head.setText("창 배치");
        head.setTextColor(0xFFAAB0C6);
        head.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        head.setPadding(dp(6), 0, 0, dp(6));
        snapView.addView(head);
        LinearLayout row = null;
        for (int i = 0; i < opts.length; i++) {
            if (i % 3 == 0) { row = new LinearLayout(ctx); snapView.addView(row); }
            TextView b = new TextView(ctx);
            b.setText((String) opts[i][0]);
            b.setTextColor(0xFFE8EBFF);
            b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            b.setGravity(Gravity.CENTER);
            Rect r = (Rect) opts[i][1];
            if (r != null) {
                GradientDrawable cb = new GradientDrawable();
                cb.setColor(0x22FFFFFF); cb.setCornerRadius(dp(8));
                b.setBackground(cb);
                b.setOnClickListener(v -> { hideSnap(); before = "□ 최대".equals(((TextView) v).getText().toString()) ? new Rect(cur.r) : null; resize(r); });
            }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(96), dp(36));
            lp.setMargins(dp(3), dp(3), dp(3), dp(3));
            row.addView(b, lp);
        }
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
                barLp.type, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH, PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.x = Math.max(0, barLp.x + barLp.width - dp(330));
        lp.y = barLp.y + barLp.height + dp(4);
        snapView.setOnTouchListener((v, e) -> { if (e.getAction() == MotionEvent.ACTION_OUTSIDE) hideSnap(); return false; });
        try { wm.addView(snapView, lp); } catch (Exception e) { Log.w(TAG, "snap", e); }
        main.postDelayed(this::hideSnap, 8000);
    }

    private void hideSnap() {
        if (snapView != null) detach(snapView);
        snapView = null;
    }

    int statusTop() {
        int id = ctx.getResources().getIdentifier("status_bar_height", "dimen", "android");
        return id > 0 ? ctx.getResources().getDimensionPixelSize(id) : dp(24);
    }

    void show(Target t) {
        if (dragging || busy) return;
        if (t.same(cur) && bar.isAttachedToWindow()) return;
        if (cur == null || !TextUtils.equals(cur.pkg, t.pkg)) { before = null; expanded = false; }
        cur = t;
        boolean move = canMove();
        title.setText(label(t.pkg));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(expanded ? 0xF2232326 : 0xB0202024);
        bg.setStroke(dp(1), 0x22FFFFFF);
        // 평소엔 iPad의 ••• 단추만, 누르면 [이름 · — ◧ (◨) ▢ ✕]
        int vis = expanded ? View.VISIBLE : View.GONE;
        title.setVisibility(vis); minB.setVisibility(vis); leftB.setVisibility(vis); maxB.setVisibility(vis); closeB.setVisibility(vis);
        rightB.setVisibility(expanded && move && !t.full ? View.VISIBLE : View.GONE);
        dots.setText(expanded ? "×" : "•••");
        bar.setPadding(expanded ? dp(6) : 0, 0, expanded ? dp(6) : 0, 0);
        int h = expanded ? dp(36) : dp(24);
        bg.setCornerRadius(h / 2f);
        int w = expanded ? (t.full ? dp(360) : Math.max(dp(320), Math.min(dp(420), t.r.width()))) : dp(64);
        if (t.full) {
            leftB.setText("◧"); leftB.setContentDescription("Split View (나란히)");
            if (a11y == null && !Shizu.granted()) leftB.setVisibility(View.GONE);
            maxB.setText("▢"); maxB.setContentDescription("창으로 (Stage)");
            closeB.setContentDescription(move ? "닫기" : "닫기 (최근 앱에서 위로 밀기)");
            barLp.width = w; barLp.height = h;
            barLp.x = t.r.left + (t.r.width() - w) / 2;
            barLp.y = a11y != null ? Math.max(0, (statusTop() - h) / 2) : statusTop() + dp(4);
            bar.setBackground(bg);
            attach(bar, barLp);
            detach(grip);
        } else {
            leftB.setText("◧"); leftB.setContentDescription(move ? "왼쪽 절반" : "Split View (나란히)");
            maxB.setText(move && isMax() ? "❐" : "□");
            maxB.setContentDescription(move ? "최대로" : "전체 화면으로");
            closeB.setContentDescription(move ? "닫기" : "닫기 (최근 앱에서 위로 밀기)");
            barLp.width = w; barLp.height = h;
            barLp.x = t.r.left + (t.r.width() - w) / 2;
            int top = a11y != null ? 0 : statusTop();
            barLp.y = t.r.top - h - dp(4) >= top ? t.r.top - h - dp(4) : t.r.top + dp(4);
            bar.setBackground(bg);
            attach(bar, barLp);
            if (move) {
                gripLp.x = t.r.right - grip();
                gripLp.y = t.r.bottom - grip();
                attach(grip, gripLp);
            } else detach(grip);
        }
        if (test || prefs().getBoolean("selftestLog", false)) Log.i("DEX_SELFTEST", (test ? "BAR-SHOWN" : "A11Y-BAR") + " full=" + t.full + " " + barLp.x + " " + barLp.y + " " + barLp.width + " " + barLp.height + " grip " + gripLp.x + " " + gripLp.y + " " + grip());
    }

    void hide() {
        if (dragging) return;
        hideSnap();
        cur = null;
        detach(bar);
        detach(grip);
    }

    void destroy() {
        cur = null;
        detach(bar);
        detach(grip);
        worker.shutdownNow();
    }

    private void attach(View v, WindowManager.LayoutParams lp) {
        try {
            if (v.isAttachedToWindow() || v.getParent() != null) wm.updateViewLayout(v, lp); else wm.addView(v, lp);
        } catch (Exception e) {
            Log.w(TAG, "attach", e);
            if (test) Log.i("DEX_SELFTEST", "BAR-ATTACH-FAIL " + e);
        }
    }

    private void update(View v, WindowManager.LayoutParams lp) {
        try { if (v.getParent() != null) wm.updateViewLayout(v, lp); } catch (Exception ignored) { }
    }

    private void detach(View v) {
        try { if (v != null && v.getParent() != null) wm.removeView(v); } catch (Exception ignored) { }
    }

    private String label(String pkg) {
        try {
            ApplicationInfo ai = ctx.getPackageManager().getApplicationInfo(pkg, 0);
            return ctx.getPackageManager().getApplicationLabel(ai).toString();
        } catch (Exception e) {
            return pkg == null ? "" : pkg;
        }
    }

    // ───────── 창 자리 ─────────
    Rect work() {
        Rect saved = Rect.unflattenFromString(prefs().getString("work", ""));
        if (saved != null && saved.height() > dp(200)) { saved.top = Math.max(saved.top, statusTop()) + dp(34); return saved; }
        Point real = new Point();
        wm.getDefaultDisplay().getRealSize(real);
        return new Rect(0, statusTop() + dp(34), real.x, real.y - dp(48) - dp(52));
    }

    private boolean isMax() {
        if (cur == null) return false;
        Rect w = work();
        return cur.r.left <= w.left + dp(8) && cur.r.right >= w.right - dp(8) && cur.r.bottom >= w.bottom - dp(8);
    }

    private void clamp(Rect r) {
        Rect w = work();
        if (r.top < w.top) r.offset(0, w.top - r.top);
        if (r.top > w.bottom - dp(60)) r.offset(0, w.bottom - dp(60) - r.top);
        if (r.right < dp(80)) r.offset(dp(80) - r.right, 0);
        if (r.left > w.right - dp(80)) r.offset(w.right - dp(80) - r.left, 0);
    }

    // ───────── 단추 ─────────
    private void act(String a) {
        if (cur == null) return;
        expanded = false;
        main.removeCallbacks(collapse);
        Target t = cur;
        if (test) Log.i("DEX_SELFTEST", "BAR-ACT " + a);
        Rect w = work();
        switch (a) {
            case "left": before = null; resize(new Rect(w.left, w.top, w.centerX(), w.bottom)); return;
            case "right": before = null; resize(new Rect(w.centerX(), w.top, w.right, w.bottom)); return;
            case "max": before = new Rect(t.r); resize(new Rect(w)); return;
            case "restore": {
                Rect r = before != null ? before : new Rect(w.left + w.width() / 5, w.top + w.height() / 8, w.right - w.width() / 5, w.bottom - w.height() / 8);
                before = null; resize(r); return;
            }
            case "min": {
                hide();
                if (a11y != null) a11y.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME);
                else openDex();
                later();
                return;
            }
            case "split": {
                if (a11y != null && a11y.performGlobalAction(AccessibilityService.GLOBAL_ACTION_TOGGLE_SPLIT_SCREEN)) { later(); return; }
                if (a11y == null && Shizu.granted()) { worker.submit(() -> Shizu.run("input keyevent KEYCODE_APP_SWITCH", 1500)); return; }
                toast("나란히 보기는 접근성의 '덜누름 사과 런처 멀티태스킹'를 켜야 돼요");
                return;
            }
            case "window": case "full": {
                relaunch(t.pkg, "window".equals(a));
                later();
                return;
            }
            case "close": {
                if (Shizu.granted()) {
                    hide();
                    busy = true;
                    worker.submit(() -> {
                        int task = t.task >= 0 ? t.task : taskOf(t.pkg);
                        if (task >= 0) Shizu.run("am stack remove " + task, 2500);
                        else Shizu.run("am force-stop " + t.pkg, 2500);
                        main.post(() -> { busy = false; later(); });
                    });
                } else if (a11y != null) {
                    a11y.performGlobalAction(AccessibilityService.GLOBAL_ACTION_RECENTS);
                    toast("최근 앱에서 " + label(t.pkg) + "을(를) 위로 밀면 닫혀요");
                } else {
                    // 접근성 · Shizuku 없이는 다른 앱을 끌 수 없어서: 내리고 안내
                    hide();
                    openDex();
                    toast("내렸어요 · 완전히 닫으려면 최근 앱에서 위로 밀어 주세요");
                }
            }
        }
    }

    private void later() { if (refresh != null) { main.postDelayed(refresh, 450); main.postDelayed(refresh, 1200); } }

    private void toast(String s) { main.post(() -> Toast.makeText(ctx, s, Toast.LENGTH_LONG).show()); }

    private void openDex() {
        try {
            ctx.startActivity(new Intent(ctx, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT));
        } catch (Exception e) {
            Log.w(TAG, "openDex", e);
        }
    }

    /** 같은 앱을 창 / 전체 화면 방식으로 다시 띄워 보기 (자유 창이 켜진 기기) */
    private void relaunch(String pkg, boolean window) {
        Intent i = ctx.getPackageManager().getLaunchIntentForPackage(pkg);
        if (i == null) return;
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        Bundle opts;
        try {
            ActivityOptions o = ActivityOptions.makeBasic();
            if (window) {
                Rect w = work();
                o.setLaunchBounds(new Rect(w.left + w.width() / 6, w.top + w.height() / 10, w.right - w.width() / 6, w.bottom - w.height() / 10));
            }
            opts = o.toBundle();
            opts.putInt("android.activity.windowingMode", window ? 5 : 1);
        } catch (RuntimeException e) {
            opts = null;
        }
        boolean ff = ctx.getPackageManager().hasSystemFeature(PackageManager.FEATURE_FREEFORM_WINDOW_MANAGEMENT)
                || Settings.Global.getInt(ctx.getContentResolver(), "enable_freeform_support", 0) == 1;
        if (window && !ff) { toast("창 모드가 꺼져 있어요 · 덜누름 사과 런처 설정의 자유 창을 켜 주세요"); return; }
        if (window && Shizu.granted() && cur != null) {
            // Shizuku: 이미 떠 있는 작업을 바로 창으로 바꿔 보기
            Target t = cur;
            hide();
            busy = true;
            worker.submit(() -> {
                int task = t.task >= 0 ? t.task : taskOf(pkg);
                Rect w = work();
                Rect r = new Rect(w.left + w.width() / 6, w.top + w.height() / 10, w.right - w.width() / 6, w.bottom - w.height() / 10);
                String out = task < 0 ? null : Shizu.run("am task set-windowing-mode " + task + " 5 2>&1; am task resize " + task + " "
                        + r.left + " " + r.top + " " + r.right + " " + r.bottom, 3000);
                Log.i(TAG, "to window " + task + " → " + out);
                main.post(() -> busy = false);
            });
        }
        try { ctx.startActivity(i, opts); } catch (Exception e) { Log.w(TAG, "relaunch", e); }
    }

    // ───────── Shizuku ─────────
    private void resize(Rect r) {
        if (cur == null) return;
        Target t = cur;
        if (test) {
            t.r = new Rect(r); cur = null; show(t);
            Log.i("DEX_SELFTEST", "BAR-RESIZE " + r.flattenToString());
            return;
        }
        if (!Shizu.granted()) { toast("창 옮기기 · 크기 바꾸기는 Shizuku 연결이 필요해요"); return; }
        busy = true;
        worker.submit(() -> {
            int task = t.task >= 0 ? t.task : taskOf(t.pkg);
            String out = task < 0 ? null : Shizu.run(String.format(Locale.ROOT, "am task resize %d %d %d %d %d", task, r.left, r.top, r.right, r.bottom), 2500);
            Log.i(TAG, "resize " + task + " " + r + " → " + out);
            main.post(() -> { busy = false; cur = null; if (refresh != null) refresh.run(); });
        });
    }

    static int taskOf(String pkg) {
        List<TaskParser.T> all = TaskParser.stackList(Shizu.run("am stack list", 1500));
        if (all.isEmpty()) all = TaskParser.dumpsys(Shizu.run("dumpsys activity activities", 2500));
        for (TaskParser.T t : all) if (pkg.equals(t.pkg) && t.visible) return t.task;
        for (TaskParser.T t : all) if (pkg.equals(t.pkg)) return t.task;
        return -1;
    }

    static boolean isHome(Context c, String pkg) {
        if (pkg == null) return true;
        if (pkg.equals(c.getPackageName()) || pkg.equals("com.android.systemui") || pkg.contains("launcher")) return true;
        Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
        android.content.pm.ResolveInfo ri = c.getPackageManager().resolveActivity(i, PackageManager.MATCH_DEFAULT_ONLY);
        return ri != null && ri.activityInfo != null && pkg.equals(ri.activityInfo.packageName);
    }
}

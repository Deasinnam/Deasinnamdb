package com.daesinnam.dex;

import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.graphics.Point;
import android.graphics.Rect;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.Settings;
import android.util.Log;
import android.view.WindowManager;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 창 막대 — Shizuku로 맨 앞 창을 찾아 '다른 앱 위에 표시'로 그리는 방식.
 * 접근성 서비스(DexA11yService)가 켜져 있으면 그쪽이 막대를 맡으므로 이 서비스는 쉽니다.
 */
public class WindowBarService extends Service {
    static final String TAG = "DexBar";
    static final String PREF_ON = "windowBars";

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private WindowBar bar;
    private boolean polling, testing;

    static boolean enabled(Context c) {
        android.content.SharedPreferences p = c.getSharedPreferences("dex", MODE_PRIVATE);
        return p.getBoolean(PREF_ON, true) && !p.getBoolean(MainActivity.PREF_EXITED, false);
    }

    /** 접근성이 꺼져 있어도 '다른 앱 위에 표시'만 허용되면 막대를 띄움 (Shizuku가 있으면 창 위치까지 정확히) */
    static boolean canRun(Context c) {
        return enabled(c) && DexA11yService.instance == null && Settings.canDrawOverlays(c) && !SamsungDex.on(c);
    }

    /** 사용 정보 접근이 허용됐으면 맨 앞 앱을 알 수 있음 (선택) */
    static boolean usageOk(Context c) {
        try {
            android.app.AppOpsManager ao = c.getSystemService(android.app.AppOpsManager.class);
            int m = ao.unsafeCheckOpNoThrow(android.app.AppOpsManager.OPSTR_GET_USAGE_STATS, android.os.Process.myUid(), c.getPackageName());
            return m == android.app.AppOpsManager.MODE_ALLOWED;
        } catch (Throwable t) { return false; }
    }

    private long usageFrom;
    private String usageCur;
    /** 지난번 이후 새로 생긴 '앱이 앞으로 옴' 기록만 읽음 (가볍게) */
    private String usageTop() {
        try {
            android.app.usage.UsageStatsManager um = getSystemService(android.app.usage.UsageStatsManager.class);
            long now = System.currentTimeMillis();
            if (usageFrom == 0) usageFrom = now - 3 * 3600_000L;
            android.app.usage.UsageEvents ev = um.queryEvents(usageFrom, now);
            android.app.usage.UsageEvents.Event e = new android.app.usage.UsageEvents.Event();
            while (ev.hasNextEvent()) {
                ev.getNextEvent(e);
                if (e.getEventType() == android.app.usage.UsageEvents.Event.ACTIVITY_RESUMED) { usageCur = e.getPackageName(); usageFrom = e.getTimeStamp() + 1; }
            }
            return usageCur;
        } catch (Throwable t) { return null; }
    }

    static void sync(Context c) {
        Intent i = new Intent(c, WindowBarService.class);
        try {
            if (canRun(c)) c.startService(i); else c.stopService(i);
        } catch (Exception e) {
            Log.w(TAG, "sync", e);
        }
        DexA11yService.refreshNow();
    }

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override
    public void onCreate() {
        super.onCreate();
        bar = new WindowBar(this, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null, this::poll);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && intent.hasExtra("test_rect")) {
            // 에뮬레이터 점검용: Shizuku 없이 막대만 그려 보기
            testing = true;
            bar.test = true;
            WindowBar.Target t = new WindowBar.Target();
            t.pkg = "com.android.settings";
            t.r = Rect.unflattenFromString(intent.getStringExtra("test_rect"));
            t.full = intent.getBooleanExtra("test_full", false);
            bar.show(t);
            return START_NOT_STICKY;
        }
        main.removeCallbacks(tick);
        main.post(tick);
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        main.removeCallbacksAndMessages(null);
        bar.destroy();
        worker.shutdownNow();
        super.onDestroy();
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (testing) return;
            if (!canRun(WindowBarService.this)) { stopSelf(); return; }
            PowerManager pm = getSystemService(PowerManager.class);
            boolean on = pm == null || pm.isInteractive();
            if (on) poll();
            main.postDelayed(this, on ? 800 : 3000);
        }
    };

    private void poll() {
        if (polling || bar.dragging || bar.busy || testing) return;
        polling = true;
        worker.submit(() -> {
            WindowBar.Target top = null;
            if (!Shizu.granted()) {
                // 가벼운 방식: 맨 앞 앱 = 사용 정보(허용 시) 또는 런처에서 마지막으로 연 앱
                android.content.SharedPreferences pr = getSharedPreferences("dex", MODE_PRIVATE);
                String pkg = usageOk(this) ? usageTop() : (pr.getBoolean("dexFront", true) ? null : pr.getString("lastLaunch", null));
                if (getPackageName().equals(pkg) && MyPcActivity.shown > 0) pkg = MyPcActivity.KEY; // 맨 앞이 내 컴퓨터 창
                if (pkg != null && !WindowBar.isHome(this, pkg) && !pkg.equals("com.android.systemui")) {
                    Point real = new Point();
                    getSystemService(WindowManager.class).getDefaultDisplay().getRealSize(real);
                    top = new WindowBar.Target();
                    top.pkg = pkg; top.full = true; top.r = new Rect(0, 0, real.x, real.y);
                }
                WindowBar.Target f0 = top;
                main.post(() -> { polling = false; if (testing) return; if (f0 == null) bar.hide(); else bar.show(f0); });
                return;
            }
            try {
                List<TaskParser.T> all = TaskParser.stackList(Shizu.run("am stack list", 1500));
                if (all.isEmpty()) all = TaskParser.dumpsys(Shizu.run("dumpsys activity activities", 2500));
                Point real = new Point();
                getSystemService(WindowManager.class).getDefaultDisplay().getRealSize(real);
                for (TaskParser.T t : all) {
                    if (t.display > 0 || !t.visible || !t.hasBounds) continue;
                    if (getPackageName().equals(t.pkg) && t.cls != null && t.cls.endsWith(".MyPcActivity")) t.pkg = MyPcActivity.KEY;
                    boolean full = t.l <= 0 && t.t <= 0 && t.r >= real.x && t.b >= real.y;
                    if (WindowBar.isHome(this, t.pkg)) {
                        if (full) break; // 맨 앞이 바탕화면
                        continue;
                    }
                    if (t.r - t.l <= 0 || t.b - t.t <= 0) continue;
                    top = new WindowBar.Target();
                    top.task = t.task; top.pkg = t.pkg; top.full = full;
                    top.r = full ? new Rect(0, 0, real.x, real.y) : new Rect(t.l, t.t, t.r, t.b);
                    break;
                }
            } catch (Throwable e) {
                Log.w(TAG, "poll", e);
            }
            WindowBar.Target f = top;
            main.post(() -> { polling = false; if (testing) return; if (f == null) bar.hide(); else bar.show(f); });
        });
    }
}

package com.daesinnam.sagwa;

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

    static boolean enabled(Context c) { return c.getSharedPreferences("dex", MODE_PRIVATE).getBoolean(PREF_ON, true); }

    static boolean canRun(Context c) {
        return enabled(c) && DexA11yService.instance == null && Settings.canDrawOverlays(c) && Shizu.granted();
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
            try {
                List<TaskParser.T> all = TaskParser.stackList(Shizu.run("am stack list", 1500));
                if (all.isEmpty()) all = TaskParser.dumpsys(Shizu.run("dumpsys activity activities", 2500));
                Point real = new Point();
                getSystemService(WindowManager.class).getDefaultDisplay().getRealSize(real);
                for (TaskParser.T t : all) {
                    if (t.display > 0 || !t.visible || !t.hasBounds) continue;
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
            main.post(() -> { polling = false; if (f == null) bar.hide(); else bar.show(f); });
        });
    }
}

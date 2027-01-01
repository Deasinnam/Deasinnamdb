package com.daesinnam.aod;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.database.ContentObserver;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.CalendarContract;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;

/** 앱 화면: 화면 보호기와 같은 달력 + 설정(테마 · 캘린더 허용 · 화면 보호기로 설정). */
public class MainActivity extends Activity implements AodWeb.Host {
    private AodWeb aod;
    private ContentObserver calObs;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
        aod = new AodWeb(this, "app", this);
        setContentView(aod.web);
        hideBars();
        calObs = new ContentObserver(new Handler(Looper.getMainLooper())) {
            @Override public void onChange(boolean self) { aod.refresh(); }
        };
        try { getContentResolver().registerContentObserver(CalendarContract.CONTENT_URI, true, calObs); } catch (Exception ignored) { }
        maybePreview(getIntent());
    }

    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); maybePreview(i); }

    /** 바로 AOD 미리보기로 (런처 길게 누르기 · 점검용: --ez aod.preview true) */
    private void maybePreview(Intent i) {
        if (i != null && i.getBooleanExtra("aod.preview", false)) openIntent(new Intent(this, PreviewActivity.class));
    }

    @SuppressWarnings("deprecation")
    private void hideBars() {
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
            WindowInsetsController c = getWindow().getInsetsController();
            if (c != null) {
                c.hide(WindowInsets.Type.systemBars());
                c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            }
        } else {
            getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
        }
    }

    @Override public void onWindowFocusChanged(boolean f) { super.onWindowFocusChanged(f); if (f) hideBars(); }

    @Override protected void onResume() { super.onResume(); aod.refresh(); }

    @Override public void askCalendar() {
        if (AodWeb.hasCal(this)) { aod.refresh(); return; }
        requestPermissions(new String[]{Manifest.permission.READ_CALENDAR}, 7);
    }

    @Override public void onRequestPermissionsResult(int code, String[] p, int[] r) {
        super.onRequestPermissionsResult(code, p, r);
        aod.refresh();
    }

    @Override @SuppressWarnings("deprecation") public void onBackPressed() {
        aod.web.evaluateJavascript("window.back && window.back()", r -> { if (!"true".equals(r)) finish(); });
    }

    @Override public void openIntent(Intent i) { AodWeb.safeStart(this, i); }

    @Override protected void onDestroy() {
        try { getContentResolver().unregisterContentObserver(calObs); } catch (Exception ignored) { }
        aod.destroy();
        super.onDestroy();
    }
}

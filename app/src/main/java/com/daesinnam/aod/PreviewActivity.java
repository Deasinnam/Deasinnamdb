package com.daesinnam.aod;

import android.app.Activity;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.Toast;

/** AOD 미리보기: 충전 중 화면 보호기와 같은 화면을 지금 바로 보여 줌(밝기 · 화면 켜 둠 포함). 뒤로 가기로 끝. */
public class PreviewActivity extends Activity implements AodWeb.Host {
    private AodWeb aod;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON | WindowManager.LayoutParams.FLAG_FULLSCREEN);
        if (Build.VERSION.SDK_INT >= 27) setShowWhenLocked(true);
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.screenBrightness = AodWeb.isDarkNow(this) ? 0.08f : WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE;   // 화면 보호기처럼 어두울 때 밝기 낮춤
        getWindow().setAttributes(lp);
        aod = new AodWeb(this, "dream", this);
        setContentView(aod.web);
        hideBars();
        Toast.makeText(this, "AOD 미리보기 · 뒤로 가기를 누르면 끝납니다", Toast.LENGTH_LONG).show();
    }

    @SuppressWarnings("deprecation")
    private void hideBars() {
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
            WindowInsetsController c = getWindow().getInsetsController();
            if (c != null) { c.hide(WindowInsets.Type.systemBars()); c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE); }
        } else {
            getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
        }
    }

    @Override public void onWindowFocusChanged(boolean f) { super.onWindowFocusChanged(f); if (f) hideBars(); }
    @Override protected void onResume() { super.onResume(); aod.refresh(); }

    @Override public void askCalendar() { finish(); }
    @Override public void openIntent(Intent i) { AodWeb.safeStart(this, i); }

    @Override protected void onDestroy() { aod.destroy(); super.onDestroy(); }
}

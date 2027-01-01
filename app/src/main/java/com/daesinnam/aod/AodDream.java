package com.daesinnam.aod;

import android.content.Intent;
import android.database.ContentObserver;
import android.os.Handler;
import android.os.Looper;
import android.provider.CalendarContract;
import android.service.dreams.DreamService;

/** 충전 중 화면 보호기(안드로이드 Daydream). 만질 수 있고, 어두운 테마에서는 화면을 어둡게 둡니다. */
public class AodDream extends DreamService implements AodWeb.Host {
    private AodWeb aod;
    private ContentObserver calObs;

    @Override public void onAttachedToWindow() {
        super.onAttachedToWindow();
        setInteractive(true);
        setFullscreen(true);
        setScreenBright(!AodWeb.isDarkNow(this));
        aod = new AodWeb(this, "dream", this);
        setContentView(aod.web);
        calObs = new ContentObserver(new Handler(Looper.getMainLooper())) {
            @Override public void onChange(boolean self) { aod.refresh(); }
        };
        try { getContentResolver().registerContentObserver(CalendarContract.CONTENT_URI, true, calObs); } catch (Exception ignored) { }
    }

    @Override public void onDreamingStarted() { super.onDreamingStarted(); if (aod != null) aod.refresh(); }

    /** 화면 보호기 안에서는 권한 창을 못 띄우므로 앱을 엽니다. */
    @Override public void askCalendar() {
        openIntent(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    @Override public void openIntent(Intent i) {
        AodWeb.safeStart(this, i);
        wakeUp();
    }

    /** 알림을 열었으면 화면 보호기를 끝내고 그 앱을 보여 줌 */
    @Override public void openedSomething() { wakeUp(); }

    @Override public void onDetachedFromWindow() {
        try { getContentResolver().unregisterContentObserver(calObs); } catch (Exception ignored) { }
        if (aod != null) aod.destroy();
        super.onDetachedFromWindow();
    }
}

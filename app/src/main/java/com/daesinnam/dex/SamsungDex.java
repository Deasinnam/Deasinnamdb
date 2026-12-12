package com.daesinnam.dex;

import android.content.Context;
import android.content.res.Configuration;

/**
 * 삼성 덱스(DeX) 모드인지 알아보기 (0.8.6).
 * 덱스는 자기 바탕화면(홈) · 작업 표시줄 · 창 머리를 따로 그려요. 그래서 덱스가 켜져 있으면
 * PC 런처는 덱스 안의 한 창(전체 화면)으로 돌고, "원래 홈 되돌리기" · "기본 홈 앱 묻기" · 창 막대는 쉬어요.
 *  - 예전 덱스(One UI 7까지): Configuration.semDesktopModeEnabled == SEM_DESKTOP_MODE_ENABLED (삼성 개발자 문서의 방법)
 *  - 새 덱스(One UI 8, 안드로이드 데스크톱 모드 위): 화면 종류가 "데스크(desk)"로 바뀜
 *  - 덱스 바탕화면 앱(com.sec.android.app.desktoplauncher)이 맨 앞에 떠도 덱스로 봄
 */
final class SamsungDex {
    private SamsungDex() { }

    static final String DESKTOP_LAUNCHER = "com.sec.android.app.desktoplauncher";

    static boolean on(Context c) {
        // 자동 점검용(시험판만): 에뮬레이터에는 덱스가 없어서 "덱스 켜짐"을 흉내 냄
        if (BuildConfig.DEBUG && c.getSharedPreferences("dex", Context.MODE_PRIVATE).getBoolean("fakeDex", false)) return true;
        try {
            Configuration cfg = c.getResources().getConfiguration();
            if (classic(cfg)) return true;
            return (cfg.uiMode & Configuration.UI_MODE_TYPE_MASK) == Configuration.UI_MODE_TYPE_DESK;
        } catch (Throwable t) {
            return false;
        }
    }

    static boolean classic(Configuration cfg) {
        try {
            Class<?> k = cfg.getClass();
            int en = k.getField("SEM_DESKTOP_MODE_ENABLED").getInt(k);
            int v = k.getField("semDesktopModeEnabled").getInt(cfg);
            return v == en;
        } catch (Throwable t) {
            return false;
        }
    }

    /** 이 화면이 덱스의 바탕화면(덱스 홈)인지: 이름에 desktop이 들어간 삼성 홈 화면 */
    static boolean isDexHome(String pkg, String cls) {
        if (DESKTOP_LAUNCHER.equals(pkg)) return true;
        return pkg != null && pkg.startsWith("com.sec.android.app") && cls != null && cls.toLowerCase(java.util.Locale.ROOT).contains("desktop");
    }
}

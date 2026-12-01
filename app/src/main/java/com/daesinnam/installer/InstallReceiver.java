package com.daesinnam.installer;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.util.Log;

/** 설치 세션 결과: 확인 창이 필요하면 띄우고, 끝나면 화면에 알림 */
public class InstallReceiver extends BroadcastReceiver {
    static volatile Listener listener;
    interface Listener { void done(String pkg, boolean ok, String msg); }

    @Override
    public void onReceive(Context c, Intent i) {
        int st = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        String pkg = i.getStringExtra("pkg"), name = i.getStringExtra("name");
        if (st == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent confirm = i.getParcelableExtra(Intent.EXTRA_INTENT);
            if (confirm != null) {
                confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                try { c.startActivity(confirm); } catch (Exception e) { Log.w(MainActivity.TAG, "confirm " + e); }
            }
            return;
        }
        String sys = i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
        String msg;
        switch (st) {
            case PackageInstaller.STATUS_SUCCESS: msg = name + " 설치를 마쳤어요"; break;
            case PackageInstaller.STATUS_FAILURE_ABORTED: msg = "설치를 취소했어요"; break;
            case PackageInstaller.STATUS_FAILURE_BLOCKED: msg = "기기가 설치를 막았어요 — 설정 → 보안 및 개인 정보 보호 → 자동 차단을 확인해 주세요"; break;
            case PackageInstaller.STATUS_FAILURE_CONFLICT:
            case PackageInstaller.STATUS_FAILURE_INCOMPATIBLE: msg = "지금 깔린 " + name + "와 서명이 달라 덮어 설치할 수 없어요 — [지우기] 후 다시 설치하세요"; break;
            case PackageInstaller.STATUS_FAILURE_STORAGE: msg = "저장 공간이 모자라요"; break;
            default: msg = "설치하지 못했어요" + (sys == null ? "" : " (" + sys + ")");
        }
        Log.i(MainActivity.TAG, "INSTALL " + pkg + " status=" + st + " " + sys);
        Listener l = listener;
        if (l != null) l.done(pkg, st == PackageInstaller.STATUS_SUCCESS, msg);
    }
}

package com.daesinnam.installer;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.os.Build;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * 내려받기 + 설치 세션(PackageInstaller)으로 설치.
 * 브라우저 · 파일 앱으로 설치한 앱과 달리, 세션으로 설치한 앱은 안드로이드 13+ '제한된 설정'
 * (접근성 · 알림 접근 막힘)에 걸리지 않는 것이 목적입니다.
 */
final class Installer {
    static final String ACTION = "com.daesinnam.installer.INSTALL_DONE";

    interface Progress { void on(long done, long total); }

    static File download(Context c, Catalog.App a, Progress p) throws Exception {
        File dir = new File(c.getCacheDir(), "apk");
        dir.mkdirs();
        File f = new File(dir, a.pkg + ".apk");
        HttpURLConnection h = (HttpURLConnection) new URL(a.url).openConnection();
        h.setInstanceFollowRedirects(true);
        h.setConnectTimeout(15000);
        h.setReadTimeout(30000);
        h.setRequestProperty("User-Agent", "DeolnureumInstaller");
        int code = h.getResponseCode();
        if (code != 200) throw new Exception("내려받기 실패 (HTTP " + code + ")");
        long total = h.getContentLengthLong() > 0 ? h.getContentLengthLong() : a.size;
        try (InputStream in = h.getInputStream(); OutputStream out = new FileOutputStream(f)) {
            byte[] buf = new byte[65536];
            long done = 0, last = 0;
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                done += n;
                if (done - last > 256 * 1024) { last = done; p.on(done, total); }
            }
            p.on(done, total);
        } finally { h.disconnect(); }
        // 받은 파일이 정말 그 앱인지 확인
        PackageInfo pi = c.getPackageManager().getPackageArchiveInfo(f.getPath(), 0);
        if (pi == null) throw new Exception("받은 파일이 APK가 아니에요");
        if (!a.pkg.equals(pi.packageName)) throw new Exception("다른 앱 파일이에요 (" + pi.packageName + ")");
        return f;
    }

    static void install(Context c, Catalog.App a, File f) throws Exception {
        PackageInstaller pi = c.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams sp = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        sp.setAppPackageName(a.pkg);
        sp.setSize(f.length());
        sp.setInstallReason(PackageManager.INSTALL_REASON_USER);
        if (Build.VERSION.SDK_INT >= 31) sp.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
        // 덜누름 앱을 나눠 주는 '앱 스토어'로 설치 — 내려받은 파일(브라우저 · 파일 앱)로 설치한 것과 달리 '제한된 설정'에 걸리지 않음
        if (Build.VERSION.SDK_INT >= 33) sp.setPackageSource(PackageInstaller.PACKAGE_SOURCE_STORE);
        int id = pi.createSession(sp);
        try (PackageInstaller.Session s = pi.openSession(id)) {
            try (InputStream in = new FileInputStream(f); OutputStream out = s.openWrite("base.apk", 0, f.length())) {
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                s.fsync(out);
            }
            Intent i = new Intent(c, InstallReceiver.class).setAction(ACTION).putExtra("pkg", a.pkg).putExtra("name", a.name);
            int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
            s.commit(PendingIntent.getBroadcast(c, id, i, flags).getIntentSender());
        }
    }
}

package com.daesinnam.dex;

import android.accessibilityservice.AccessibilityService;
import android.app.ActivityOptions;
import android.app.NotificationManager;
import android.content.ClipData;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Rect;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.media.AudioManager;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.PowerManager;
import android.provider.Settings;
import android.service.notification.StatusBarNotification;
import android.util.Log;
import android.webkit.MimeTypeMap;


import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/** 윈도우 노트북처럼 쓰기 위한 기능 모음: 파일 탐색기 · 알림 센터 · 빠른 설정 · 전원 */
final class Win {
    private Win() { }
    static final String TAG = "DexWin";

    // ───────────────────────── 파일 탐색기 ─────────────────────────
    static boolean allFiles() {
        return Build.VERSION.SDK_INT >= 30 ? Environment.isExternalStorageManager() : true;
    }

    static Intent allFilesIntent(Context c) {
        if (Build.VERSION.SDK_INT >= 30)
            return new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:" + c.getPackageName()));
        return new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + c.getPackageName()));
    }

    static File root() { return Environment.getExternalStorageDirectory(); }

    /** 저장소 밖으로 못 나가게 — 내장 저장공간 · SD 카드 · USB(/storage/ 아래)만 (0.9.0) */
    static File safe(String path) throws IOException {
        File f = new File(path == null || path.isEmpty() ? root().getPath() : path).getCanonicalFile();
        String p = f.getPath();
        if (!p.startsWith("/storage/")) throw new IOException("저장소 밖 경로");
        return f;
    }

    /** 드라이브 맨 위 폴더인지 (/storage/emulated/0, /storage/XXXX-XXXX) — 그 위는 '내 컴퓨터' */
    static boolean driveRoot(File d) {
        String up = d.getParent();
        return up == null || up.equals("/storage") || up.equals("/storage/emulated");
    }

    static JSONObject roots(Context c) throws JSONException {
        return roots().put("drives", FxMore.drivesJson(c)).put("places", FxMore.places());
    }

    static JSONObject roots() throws JSONException {
        File r = root();
        JSONArray a = new JSONArray();
        String[][] list = {
                {"내장 저장공간", r.getPath(), "drive"},
                {"다운로드", new File(r, Environment.DIRECTORY_DOWNLOADS).getPath(), "down"},
                {"문서", new File(r, Environment.DIRECTORY_DOCUMENTS).getPath(), "doc"},
                {"사진 (DCIM)", new File(r, Environment.DIRECTORY_DCIM).getPath(), "pic"},
                {"그림", new File(r, Environment.DIRECTORY_PICTURES).getPath(), "pic"},
                {"동영상", new File(r, Environment.DIRECTORY_MOVIES).getPath(), "vid"},
                {"음악", new File(r, Environment.DIRECTORY_MUSIC).getPath(), "music"}};
        for (String[] x : list) if (new File(x[1]).exists()) a.put(new JSONObject().put("name", x[0]).put("path", x[1]).put("icon", x[2]));
        StatFsInfo s = StatFsInfo.of(r);
        return new JSONObject().put("roots", a).put("root", r.getPath()).put("free", s.free).put("total", s.total).put("access", allFiles());
    }

    static final class StatFsInfo {
        long free, total;
        static StatFsInfo of(File f) {
            StatFsInfo s = new StatFsInfo();
            try { android.os.StatFs st = new android.os.StatFs(f.getPath()); s.free = st.getAvailableBytes(); s.total = st.getTotalBytes(); } catch (Exception ignored) { }
            return s;
        }
    }

    static JSONObject list(String path) throws Exception {
        File d = safe(path);
        if (!allFiles()) return new JSONObject().put("ok", false).put("need", "files");
        File[] fs = d.listFiles();
        JSONArray a = new JSONArray();
        if (fs != null) {
            Arrays.sort(fs, (x, y) -> x.isDirectory() != y.isDirectory() ? (x.isDirectory() ? -1 : 1) : x.getName().compareToIgnoreCase(y.getName()));
            for (File f : fs) {
                JSONObject o = new JSONObject().put("name", f.getName()).put("path", f.getPath()).put("dir", f.isDirectory())
                        .put("size", f.isDirectory() ? -1 : f.length()).put("time", f.lastModified()).put("hidden", f.getName().startsWith("."));
                if (f.isDirectory()) { String[] k = f.list(); o.put("count", k == null ? 0 : k.length); }
                a.put(o);
            }
        }
        File up = d.getParentFile();
        boolean atRoot = driveRoot(d);
        return new JSONObject().put("ok", true).put("path", d.getPath()).put("parent", atRoot || up == null ? JSONObject.NULL : up.getPath()).put("items", a);
    }

    /** op: mkdir · rename · delete · copy · move · zip · unzip */
    static JSONObject op(JSONObject j) throws Exception {
        if (!allFiles()) return new JSONObject().put("ok", false).put("need", "files");
        String op = j.getString("op");
        JSONArray src = j.optJSONArray("paths");
        String dest = j.optString("dest", "");
        int done = 0;
        switch (op) {
            case "mkdir": {
                File n = unique(safe(dest), j.optString("name", "새 폴더"));
                if (!n.mkdirs()) throw new IOException("폴더를 만들지 못함");
                return new JSONObject().put("ok", true).put("path", n.getPath());
            }
            case "rename": {
                File f = safe(src.getString(0));
                String name = j.getString("name").replace("/", "").trim();
                if (name.isEmpty()) throw new IOException("이름이 비었음");
                File n = new File(f.getParentFile(), name);
                if (n.exists()) throw new IOException("같은 이름이 있음");
                if (!f.renameTo(n)) throw new IOException("이름을 바꾸지 못함");
                return new JSONObject().put("ok", true).put("path", n.getPath());
            }
            case "delete":
                for (int i = 0; i < src.length(); i++) { File f = safe(src.getString(i)); if (driveRoot(f)) continue; if (deleteAll(f)) done++; }
                break;
            case "copy": case "move": {
                File to = safe(dest);
                for (int i = 0; i < src.length(); i++) {
                    File f = safe(src.getString(i));
                    if (to.getPath().equals(f.getPath()) || to.getPath().startsWith(f.getPath() + File.separator)) continue; // 자기 안으로
                    File n = unique(to, f.getName());
                    if ("move".equals(op) && f.renameTo(n)) { done++; continue; }
                    copyAll(f, n);
                    if ("move".equals(op)) deleteAll(f);
                    done++;
                }
                break;
            }
            case "zip": {
                File first = safe(src.getString(0));
                String base = src.length() == 1 ? first.getName().replaceAll("\\.[^.]*$", "") : "압축";
                File z = unique(first.getParentFile(), base + ".zip");
                try (ZipOutputStream zo = new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(z)))) {
                    for (int i = 0; i < src.length(); i++) { File f = safe(src.getString(i)); zipAdd(zo, f, f.getName()); }
                }
                return new JSONObject().put("ok", true).put("path", z.getPath());
            }
            case "unzip": {
                File z = safe(src.getString(0));
                File out = unique(z.getParentFile(), z.getName().replaceAll("\\.zip$", ""));
                String outC = out.getCanonicalPath();
                try (ZipInputStream zi = new ZipInputStream(new BufferedInputStream(new FileInputStream(z)))) {
                    ZipEntry e;
                    while ((e = zi.getNextEntry()) != null) {
                        File f = new File(out, e.getName()).getCanonicalFile();
                        if (!f.getPath().startsWith(outC + File.separator)) continue; // ../ 막기
                        if (e.isDirectory()) { f.mkdirs(); continue; }
                        File p = f.getParentFile();
                        if (p != null) p.mkdirs();
                        try (OutputStream o = new BufferedOutputStream(new FileOutputStream(f))) { pipe(zi, o); }
                        done++;
                    }
                }
                return new JSONObject().put("ok", true).put("path", out.getPath()).put("done", done);
            }
            default: throw new IOException("모르는 작업");
        }
        return new JSONObject().put("ok", true).put("done", done);
    }

    private static File unique(File dir, String name) {
        File f = new File(dir, name);
        if (!f.exists()) return f;
        String stem = name, ext = "";
        int dot = name.lastIndexOf('.');
        if (dot > 0) { stem = name.substring(0, dot); ext = name.substring(dot); }
        for (int i = 2; i < 999; i++) { f = new File(dir, stem + " (" + i + ")" + ext); if (!f.exists()) return f; }
        return f;
    }

    private static boolean deleteAll(File f) {
        File[] k = f.isDirectory() ? f.listFiles() : null;
        if (k != null) for (File c : k) deleteAll(c);
        return f.delete();
    }

    private static void copyAll(File f, File to) throws IOException {
        if (f.isDirectory()) {
            if (!to.mkdirs() && !to.isDirectory()) throw new IOException("폴더를 만들지 못함");
            File[] k = f.listFiles();
            if (k != null) for (File c : k) copyAll(c, new File(to, c.getName()));
        } else {
            try (InputStream i = new FileInputStream(f); OutputStream o = new FileOutputStream(to)) { pipe(i, o); }
            to.setLastModified(f.lastModified());
        }
    }

    private static void zipAdd(ZipOutputStream zo, File f, String name) throws IOException {
        if (f.isDirectory()) {
            zo.putNextEntry(new ZipEntry(name + "/"));
            zo.closeEntry();
            File[] k = f.listFiles();
            if (k != null) for (File c : k) zipAdd(zo, c, name + "/" + c.getName());
        } else {
            zo.putNextEntry(new ZipEntry(name));
            try (InputStream i = new FileInputStream(f)) { pipe(i, zo); }
            zo.closeEntry();
        }
    }

    private static void pipe(InputStream i, OutputStream o) throws IOException {
        byte[] b = new byte[64 * 1024];
        int n;
        while ((n = i.read(b)) > 0) o.write(b, 0, n);
    }

    static String mime(File f) {
        String ext = MimeTypeMap.getFileExtensionFromUrl(Uri.fromFile(f).toString());
        if (ext == null || ext.isEmpty()) { int d = f.getName().lastIndexOf('.'); ext = d >= 0 ? f.getName().substring(d + 1) : ""; }
        String m = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext.toLowerCase(Locale.ROOT));
        if (m == null && ext.equalsIgnoreCase("hwp")) m = "application/x-hwp";
        if (m == null && ext.equalsIgnoreCase("md")) m = "text/markdown";
        return m == null ? "*/*" : m;
    }

    static Uri uri(Context c, File f) {
        return androidx.core.content.FileProvider.getUriForFile(c, c.getPackageName() + ".files", f);
    }

    /** 파일 열기 — 자유 창이 켜져 있으면 창으로 */
    static boolean open(Context c, String path, Bundle opts) throws IOException {
        File f = safe(path);
        Intent i = new Intent(Intent.ACTION_VIEW).setDataAndType(uri(c, f), mime(f))
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
        try { c.startActivity(i, opts); return true; }
        catch (Exception e) {
            try { c.startActivity(Intent.createChooser(i, f.getName()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return true; }
            catch (Exception e2) { Log.w(TAG, "open " + e2); return false; }
        }
    }

    static void share(Context c, JSONArray paths) throws Exception {
        ArrayList<Uri> us = new ArrayList<>();
        for (int k = 0; k < paths.length(); k++) us.add(uri(c, safe(paths.getString(k))));
        if (us.isEmpty()) return;
        Intent i = us.size() == 1 ? new Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, us.get(0))
                : new Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, us);
        i.setType("*/*");
        ClipData cd = ClipData.newRawUri("", us.get(0));
        for (int k = 1; k < us.size(); k++) cd.addItem(new ClipData.Item(us.get(k)));
        i.setClipData(cd);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        c.startActivity(Intent.createChooser(i, "보내기").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    // ───────────────────────── 알림 센터 ─────────────────────────
    static boolean notiAccess(Context c) {
        String s = Settings.Secure.getString(c.getContentResolver(), "enabled_notification_listeners");
        return s != null && s.contains(c.getPackageName() + "/");
    }

    static JSONObject notis(Context c) throws JSONException {
        JSONObject r = new JSONObject().put("access", notiAccess(c));
        JSONArray a = new JSONArray();
        DexNotiService s = DexNotiService.instance;
        if (s != null) {
            StatusBarNotification[] all;
            try { all = s.getActiveNotifications(); } catch (Exception e) { all = new StatusBarNotification[0]; }
            if (all == null) all = new StatusBarNotification[0];
            Arrays.sort(all, (x, y) -> Long.compare(y.getPostTime(), x.getPostTime()));
            PackageManager pm = c.getPackageManager();
            for (StatusBarNotification n : all) {
                if (n.getNotification() == null) continue;
                Bundle ex = n.getNotification().extras;
                CharSequence title = ex.getCharSequence(android.app.Notification.EXTRA_TITLE);
                CharSequence text = ex.getCharSequence(android.app.Notification.EXTRA_TEXT);
                if (title == null && text == null) continue;
                if ((n.getNotification().flags & android.app.Notification.FLAG_GROUP_SUMMARY) != 0) continue;
                String app;
                try { app = pm.getApplicationLabel(pm.getApplicationInfo(n.getPackageName(), 0)).toString(); } catch (Exception e) { app = n.getPackageName(); }
                a.put(new JSONObject().put("key", n.getKey()).put("pkg", n.getPackageName()).put("app", app)
                        .put("title", title == null ? "" : title.toString()).put("text", text == null ? "" : text.toString())
                        .put("time", n.getPostTime()).put("clear", n.isClearable()));
            }
            r.put("dnd", s.getCurrentInterruptionFilter() > 1);
        }
        return r.put("items", a);
    }

    static void notiOpen(String key) {
        DexNotiService s = DexNotiService.instance;
        if (s == null) return;
        try {
            for (StatusBarNotification n : s.getActiveNotifications()) {
                if (!n.getKey().equals(key)) continue;
                if (n.getNotification().contentIntent != null) {
                    if (Build.VERSION.SDK_INT >= 34) {
                        android.app.ActivityOptions o = android.app.ActivityOptions.makeBasic();
                        o.setPendingIntentBackgroundActivityStartMode(android.app.ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED);
                        n.getNotification().contentIntent.send(s, 0, null, null, null, null, o.toBundle());
                    } else n.getNotification().contentIntent.send();
                }
                if ((n.getNotification().flags & android.app.Notification.FLAG_AUTO_CANCEL) != 0) s.cancelNotification(key);
                return;
            }
        } catch (Exception e) { Log.w(TAG, "notiOpen " + e); }
    }

    static void notiDismiss(String key) {
        DexNotiService s = DexNotiService.instance;
        if (s == null) return;
        try { if (key == null || key.isEmpty()) s.cancelAllNotifications(); else s.cancelNotification(key); } catch (Exception e) { Log.w(TAG, "dismiss " + e); }
    }

    static boolean setDnd(boolean on) {
        DexNotiService s = DexNotiService.instance;
        if (s == null) return false;
        try { s.requestInterruptionFilter(on ? DexNotiService.INTERRUPTION_FILTER_PRIORITY : DexNotiService.INTERRUPTION_FILTER_ALL); return true; }
        catch (Exception e) { return false; }
    }

    // ───────────────────────── 빠른 설정 ─────────────────────────
    private static boolean torch;

    static JSONObject quick(Context c) throws JSONException {
        AudioManager am = c.getSystemService(AudioManager.class);
        JSONObject r = new JSONObject();
        r.put("vol", am.getStreamVolume(AudioManager.STREAM_MUSIC)).put("volMax", am.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
        r.put("canWrite", Settings.System.canWrite(c));
        try {
            r.put("bright", Settings.System.getInt(c.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS));
            r.put("auto", Settings.System.getInt(c.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS_MODE) == 1);
            r.put("rotate", Settings.System.getInt(c.getContentResolver(), Settings.System.ACCELEROMETER_ROTATION, 0) == 1);
        } catch (Exception ignored) { }
        r.put("torch", torch);
        PowerManager pm = c.getSystemService(PowerManager.class);
        r.put("saver", pm != null && pm.isPowerSaveMode());
        BatteryManager bm = c.getSystemService(BatteryManager.class);
        if (bm != null) {
            r.put("battery", bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY));
            r.put("charging", bm.isCharging());
            if (Build.VERSION.SDK_INT >= 28) r.put("chargeLeft", bm.computeChargeTimeRemaining());
            r.put("nowUa", bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW));
            r.put("chargeUah", bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER));
        }
        return r;
    }

    static void setVolume(Context c, int v) {
        AudioManager am = c.getSystemService(AudioManager.class);
        am.setStreamVolume(AudioManager.STREAM_MUSIC, Math.max(0, Math.min(v, am.getStreamMaxVolume(AudioManager.STREAM_MUSIC))), AudioManager.FLAG_SHOW_UI);
    }

    static boolean setBright(Context c, int v) {
        if (!Settings.System.canWrite(c)) return false;
        ContentResolver cr = c.getContentResolver();
        Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, 0);
        return Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, Math.max(1, Math.min(255, v)));
    }

    static boolean setRotate(Context c, boolean on) {
        if (!Settings.System.canWrite(c)) return false;
        return Settings.System.putInt(c.getContentResolver(), Settings.System.ACCELEROMETER_ROTATION, on ? 1 : 0);
    }

    static boolean toggleTorch(Context c) {
        try {
            CameraManager cm = c.getSystemService(CameraManager.class);
            for (String id : cm.getCameraIdList()) {
                Boolean f = cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                if (Boolean.TRUE.equals(f)) { torch = !torch; cm.setTorchMode(id, torch); return true; }
            }
        } catch (Exception e) { Log.w(TAG, "torch " + e); }
        return false;
    }

    static Intent panel(Context c, String kind) {
        switch (kind) {
            case "wifi": return Build.VERSION.SDK_INT >= 29 ? new Intent(Settings.Panel.ACTION_WIFI) : new Intent(Settings.ACTION_WIFI_SETTINGS);
            case "internet": return Build.VERSION.SDK_INT >= 29 ? new Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY) : new Intent(Settings.ACTION_WIRELESS_SETTINGS);
            case "bt": return new Intent(Settings.ACTION_BLUETOOTH_SETTINGS);
            case "saver": return new Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS);
            case "display": return new Intent(Settings.ACTION_DISPLAY_SETTINGS);
            case "sound": return Build.VERSION.SDK_INT >= 29 ? new Intent(Settings.Panel.ACTION_VOLUME) : new Intent(Settings.ACTION_SOUND_SETTINGS);
            case "write": return new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:" + c.getPackageName()));
            case "noti": return new Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS");
            case "battery": return new Intent(Intent.ACTION_POWER_USAGE_SUMMARY);
            case "files": return allFilesIntent(c);
            case "a11y": return new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS);
            case "hardkbd": {
                Intent i = new Intent("android.settings.HARD_KEYBOARD_SETTINGS");
                return i.resolveActivity(c.getPackageManager()) != null ? i : new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS);
            }
            default: return new Intent(Settings.ACTION_SETTINGS);
        }
    }

    // ───────────────────────── 전원 · 시스템 (접근성) ─────────────────────────
    static boolean global(String what) {
        AccessibilityService s = DexA11yService.instance;
        if (s == null) return false;
        int a;
        switch (what) {
            case "lock": a = Build.VERSION.SDK_INT >= 28 ? AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN : -1; break;
            case "power": a = AccessibilityService.GLOBAL_ACTION_POWER_DIALOG; break;
            case "recents": a = AccessibilityService.GLOBAL_ACTION_RECENTS; break;
            case "notifications": a = AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS; break;
            case "quick": a = AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS; break;
            case "home": a = AccessibilityService.GLOBAL_ACTION_HOME; break;
            case "back": a = AccessibilityService.GLOBAL_ACTION_BACK; break;
            case "split": a = AccessibilityService.GLOBAL_ACTION_TOGGLE_SPLIT_SCREEN; break;
            case "shot": a = Build.VERSION.SDK_INT >= 28 ? AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT : -1; break;
            default: a = -1;
        }
        return a >= 0 && s.performGlobalAction(a);
    }

    static Bundle windowOpts(Context c, Rect bounds) {
        boolean ff = c.getPackageManager().hasSystemFeature(PackageManager.FEATURE_FREEFORM_WINDOW_MANAGEMENT)
                || Settings.Global.getInt(c.getContentResolver(), "enable_freeform_support", 0) == 1;
        if (!ff || bounds == null) return null;
        try {
            ActivityOptions o = ActivityOptions.makeBasic();
            o.setLaunchBounds(bounds);
            Bundle b = o.toBundle();
            b.putInt("android.activity.windowingMode", 5);
            return b;
        } catch (RuntimeException e) { return null; }
    }

    static NotificationManager nm(Context c) { return c.getSystemService(NotificationManager.class); }
}

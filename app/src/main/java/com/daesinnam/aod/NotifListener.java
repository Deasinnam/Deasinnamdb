package com.daesinnam.aod;

import android.app.ActivityOptions;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import android.util.Base64;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/** 휴대폰 알림을 읽어 달력 화면에 앱 아이콘으로 보여 줍니다(사용자가 '알림 접근'을 허용해야 동작). */
public class NotifListener extends NotificationListenerService {
    static volatile NotifListener inst;
    static final List<Runnable> watchers = new CopyOnWriteArrayList<>();
    private static final Map<String, String> iconCache = new HashMap<>();

    @Override public void onListenerConnected() { inst = this; changed(); }
    @Override public void onListenerDisconnected() { inst = null; changed(); }
    @Override public void onNotificationPosted(StatusBarNotification sbn) { changed(); }
    @Override public void onNotificationRemoved(StatusBarNotification sbn) { changed(); }

    static void changed() { for (Runnable r : watchers) r.run(); }

    static boolean hasAccess(Context c) {
        String s = Settings.Secure.getString(c.getContentResolver(), "enabled_notification_listeners");
        return s != null && s.contains(new ComponentName(c, NotifListener.class).flattenToString());
    }

    /** 앱별로 묶은 알림: k=가장 최근 알림 키, app=앱 이름, ic=아이콘(data URI), t/x=제목·내용, n=개수 */
    static String json(Context c) {
        JSONArray out = new JSONArray();
        NotifListener l = inst;
        if (l == null) return out.toString();
        try {
            StatusBarNotification[] all = l.getActiveNotifications();
            if (all == null) return out.toString();
            Ranking rk = new Ranking();
            RankingMap rm = l.getCurrentRanking();
            Map<String, List<StatusBarNotification>> by = new LinkedHashMap<>();
            for (StatusBarNotification s : all) {
                Notification n = s.getNotification();
                if (s.isOngoing() || s.getPackageName().equals(c.getPackageName())) continue;
                if ((n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) continue;
                if (Notification.CATEGORY_SERVICE.equals(n.category) || Notification.CATEGORY_TRANSPORT.equals(n.category)) continue;
                if (rm != null && rm.getRanking(s.getKey(), rk) && rk.getImportance() <= NotificationManager.IMPORTANCE_MIN) continue;
                by.computeIfAbsent(s.getPackageName(), k -> new ArrayList<>()).add(s);
            }
            List<Map.Entry<String, List<StatusBarNotification>>> es = new ArrayList<>(by.entrySet());
            es.sort((a, b) -> Long.compare(latest(b.getValue()).getPostTime(), latest(a.getValue()).getPostTime()));
            PackageManager pm = c.getPackageManager();
            for (Map.Entry<String, List<StatusBarNotification>> e : es) {
                StatusBarNotification s = latest(e.getValue());
                Bundle x = s.getNotification().extras;
                JSONObject o = new JSONObject();
                o.put("k", s.getKey());
                o.put("p", e.getKey());
                String app = e.getKey();
                try { app = pm.getApplicationLabel(pm.getApplicationInfo(e.getKey(), 0)).toString(); } catch (Exception ignored) { }
                o.put("app", app);
                o.put("ic", icon(pm, e.getKey()));
                CharSequence t = x == null ? null : x.getCharSequence(Notification.EXTRA_TITLE);
                CharSequence tx = x == null ? null : x.getCharSequence(Notification.EXTRA_TEXT);
                o.put("t", t == null ? "" : t.toString());
                o.put("x", tx == null ? "" : tx.toString());
                o.put("n", e.getValue().size());
                out.put(o);
            }
        } catch (Exception ex) {
            Log.w(AodWeb.TAG, "notifs", ex);
        }
        return out.toString();
    }

    private static StatusBarNotification latest(List<StatusBarNotification> l) {
        StatusBarNotification m = l.get(0);
        for (StatusBarNotification s : l) if (s.getPostTime() > m.getPostTime()) m = s;
        return m;
    }

    private static synchronized String icon(PackageManager pm, String pkg) {
        String c = iconCache.get(pkg);
        if (c != null) return c;
        String r = "";
        try {
            Drawable d = pm.getApplicationIcon(pkg);
            Bitmap b = Bitmap.createBitmap(72, 72, Bitmap.Config.ARGB_8888);
            Canvas cv = new Canvas(b);
            d.setBounds(0, 0, 72, 72);
            d.draw(cv);
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            b.compress(Bitmap.CompressFormat.PNG, 100, bo);
            r = "data:image/png;base64," + Base64.encodeToString(bo.toByteArray(), Base64.NO_WRAP);
        } catch (Exception ignored) { }
        iconCache.put(pkg, r);
        return r;
    }

    /** 알림을 눌렀을 때처럼 엽니다. */
    static boolean open(String key) {
        NotifListener l = inst;
        if (l == null || key == null) return false;
        try {
            StatusBarNotification[] one = l.getActiveNotifications(new String[]{key});
            if (one == null || one.length == 0) return false;
            Notification n = one[0].getNotification();
            PendingIntent pi = n.contentIntent;
            if (pi == null) return false;
            if (Build.VERSION.SDK_INT >= 34) {
                ActivityOptions ao = ActivityOptions.makeBasic();
                ao.setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED);
                pi.send(l, 0, null, null, null, null, ao.toBundle());
            } else {
                pi.send();
            }
            if ((n.flags & Notification.FLAG_AUTO_CANCEL) != 0) l.cancelNotification(key);
            return true;
        } catch (Exception e) {
            Log.w(AodWeb.TAG, "open notif", e);
            return false;
        }
    }
}

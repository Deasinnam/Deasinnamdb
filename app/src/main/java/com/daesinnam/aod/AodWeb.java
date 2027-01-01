package com.daesinnam.aod;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Color;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Handler;
import android.os.Looper;
import android.provider.CalendarContract;
import android.provider.Settings;
import android.util.Log;
import android.webkit.ConsoleMessage;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import org.json.JSONArray;
import org.json.JSONObject;

/** 달력 화면(WebView)과 자바 사이를 잇는 부분. 앱 화면과 화면 보호기가 같이 씁니다. */
final class AodWeb {
    static final String TAG = "DeolnureumAOD";
    static final String PREFS = "aod";

    interface Host {
        void askCalendar();
        void openIntent(Intent i);
        void openedSomething();
    }

    final Context ctx;
    final WebView web;
    final String mode;
    final Host host;
    final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable notifWatch = this::notifChanged;

    private void notifChanged() { main.post(() -> web.evaluateJavascript("window.aodNotifs && window.aodNotifs()", null)); }

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    AodWeb(Context ctx, String mode, Host host) {
        this.ctx = ctx;
        this.mode = mode;
        this.host = host;
        web = new WebView(ctx);
        web.setBackgroundColor(isDarkNow(ctx) ? Color.rgb(18, 20, 24) : Color.rgb(228, 231, 237));
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setTextZoom(100);
        web.setVerticalScrollBarEnabled(false);
        web.setHorizontalScrollBarEnabled(false);
        web.setOverScrollMode(WebView.OVER_SCROLL_NEVER);
        web.addJavascriptInterface(new Bridge(), "AOD");
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, String url) { return !url.startsWith("file:///android_asset/"); }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onConsoleMessage(ConsoleMessage m) {
                Log.i(TAG, m.message());
                return true;
            }
        });
        web.loadUrl("file:///android_asset/ui/index.html");
        NotifListener.watchers.add(notifWatch);
    }

    private void js(String fn, String arg) {
        main.post(() -> web.evaluateJavascript("window." + fn + " && window." + fn + "(" + JSONObject.quote(arg) + ")", null));
    }

    void refresh() { main.post(() -> web.evaluateJavascript("window.aodRefresh && window.aodRefresh()", null)); }

    void destroy() {
        NotifListener.watchers.remove(notifWatch);
        try { web.removeJavascriptInterface("AOD"); web.destroy(); } catch (Exception ignored) { }
    }

    static boolean hasCal(Context c) {
        return c.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED;
    }

    static String theme(Context c) { return c.getSharedPreferences(PREFS, 0).getString("theme", "auto"); }

    static boolean isDarkNow(Context c) {
        String t = theme(c);
        if ("dark".equals(t)) return true;
        if ("light".equals(t)) return false;
        int h = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY);
        return h >= 19 || h < 7;
    }

    final class Bridge {
        @JavascriptInterface public String mode() { return mode; }

        @JavascriptInterface public boolean hasCal() { return AodWeb.hasCal(ctx); }

        @JavascriptInterface public void askCal() { main.post(host::askCalendar); }

        @JavascriptInterface public String getTheme() { return theme(ctx); }

        @JavascriptInterface public void setTheme(String t) {
            SharedPreferences.Editor e = ctx.getSharedPreferences(PREFS, 0).edit();
            e.putString("theme", t).apply();
        }

        @JavascriptInterface public String getPref(String k) { return ctx.getSharedPreferences(PREFS, 0).getString("p_" + k, ""); }

        @JavascriptInterface public void setPref(String k, String v) {
            if ("region".equals(k)) ctx.getSharedPreferences(PREFS, 0).edit().putString("region", v).apply();
            ctx.getSharedPreferences(PREFS, 0).edit().putString("p_" + k, v).apply();
        }

        /** 저장된 날씨를 바로 주고, 30분이 지났으면 새로 받아 aodWeather()로 다시 알려 줌 */
        @JavascriptInterface public String weather() {
            if (Weather.stale(ctx, 30 * 60_000L)) Weather.refresh(ctx, j -> js("aodWeather", j));
            return Weather.cached(ctx);
        }

        @JavascriptInterface public void refreshWeather() {
            if (Weather.stale(ctx, 20 * 60_000L)) Weather.refresh(ctx, j -> js("aodWeather", j));
        }

        @JavascriptInterface public void geocode(String q) { Weather.geocode(q, j -> js("aodGeo", j)); }

        @JavascriptInterface public boolean notifAccess() { return NotifListener.hasAccess(ctx); }

        @JavascriptInterface public String notifs() { return NotifListener.json(ctx); }

        @JavascriptInterface public void openNotif(String key) {
            main.post(() -> { if (NotifListener.open(key)) host.openedSomething(); });
        }

        @JavascriptInterface public void notifSettings() {
            Intent i = new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            main.post(() -> host.openIntent(i));
        }

        /** 기간 안의 일정(반복 일정 포함). b/e=시작·끝(ms), t=제목, l=장소, a=종일 */
        @JavascriptInterface public String events(double from, double to) {
            JSONArray out = new JSONArray();
            if (!AodWeb.hasCal(ctx)) return out.toString();
            Uri.Builder ub = CalendarContract.Instances.CONTENT_URI.buildUpon();
            android.content.ContentUris.appendId(ub, (long) from);
            android.content.ContentUris.appendId(ub, (long) to);
            String[] cols = {
                CalendarContract.Instances.BEGIN, CalendarContract.Instances.END,
                CalendarContract.Instances.TITLE, CalendarContract.Instances.EVENT_LOCATION,
                CalendarContract.Instances.ALL_DAY, CalendarContract.Instances.DISPLAY_COLOR
            };
            String where = CalendarContract.Instances.VISIBLE + "=1 AND " + CalendarContract.Instances.STATUS + "!=" + CalendarContract.Events.STATUS_CANCELED;
            try (Cursor c = ctx.getContentResolver().query(ub.build(), cols, where, null, CalendarContract.Instances.BEGIN + " ASC")) {
                while (c != null && c.moveToNext() && out.length() < 800) {
                    JSONObject o = new JSONObject();
                    o.put("b", c.getLong(0));
                    o.put("e", c.getLong(1));
                    o.put("t", c.getString(2) == null ? "" : c.getString(2));
                    o.put("l", c.getString(3) == null ? "" : c.getString(3));
                    o.put("a", c.getInt(4) != 0);
                    o.put("c", c.getInt(5));
                    out.put(o);
                }
            } catch (Exception ex) {
                Log.w(TAG, "calendar", ex);
            }
            return out.toString();
        }

        /** 캘린더 앱에서 이 날 일정 추가 */
        @JavascriptInterface public void add(double startMs) {
            long b = (long) startMs;
            Intent i = new Intent(Intent.ACTION_INSERT)
                .setData(CalendarContract.Events.CONTENT_URI)
                .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, b)
                .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, b + 3600_000L)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            main.post(() -> host.openIntent(i));
        }

        @JavascriptInterface public void dreamSettings() {
            Intent i = new Intent(Settings.ACTION_DREAM_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            main.post(() -> host.openIntent(i));
        }

        @JavascriptInterface public String battery() {
            try {
                Intent b = ctx.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
                if (b == null) return "{\"p\":-1,\"c\":false}";
                int lv = b.getIntExtra(BatteryManager.EXTRA_LEVEL, -1), sc = b.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
                int st = b.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
                boolean ch = st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL;
                int p = lv < 0 ? -1 : Math.round(lv * 100f / Math.max(1, sc));
                return "{\"p\":" + p + ",\"c\":" + ch + "}";
            } catch (Exception e) {
                return "{\"p\":-1,\"c\":false}";
            }
        }
    }

    static void safeStart(Context c, Intent i) {
        try { c.startActivity(i); } catch (ActivityNotFoundException | SecurityException e) { Log.w(TAG, "start", e); }
    }
}

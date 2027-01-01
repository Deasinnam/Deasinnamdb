package com.daesinnam.aod;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.Locale;

/** 날씨(Open-Meteo, 키 없이 무료)와 지역 찾기. 30분마다 새로 받고 마지막 값을 저장해 둡니다. */
final class Weather {
    interface Done { void done(String json); }

    static String cached(Context c) {
        SharedPreferences p = c.getSharedPreferences(AodWeb.PREFS, 0);
        return p.getString("wxKey", "").equals(regionKey(c)) ? p.getString("wx", "") : "";
    }

    static boolean stale(Context c, long maxAgeMs) {
        SharedPreferences p = c.getSharedPreferences(AodWeb.PREFS, 0);
        return !p.getString("wxKey", "").equals(regionKey(c)) || System.currentTimeMillis() - p.getLong("wxAt", 0) > maxAgeMs;
    }

    private static String regionKey(Context c) { return c.getSharedPreferences(AodWeb.PREFS, 0).getString("region", ""); }

    static void refresh(Context c, Done cb) {
        final String key = regionKey(c);
        if (key.isEmpty()) return;
        new Thread(() -> {
            try {
                JSONObject r = new JSONObject(key);
                String u = String.format(Locale.US,
                    "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f&current=temperature_2m,weather_code,is_day&daily=weather_code,temperature_2m_max,temperature_2m_min&timezone=auto&forecast_days=7",
                    r.getDouble("lat"), r.getDouble("lon"));
                String body = get(u);
                new JSONObject(body); // 올바른 JSON인지 확인
                c.getSharedPreferences(AodWeb.PREFS, 0).edit()
                    .putString("wx", body).putString("wxKey", key).putLong("wxAt", System.currentTimeMillis()).apply();
                cb.done(body);
            } catch (Exception e) {
                Log.w(AodWeb.TAG, "weather", e);
            }
        }, "aod-weather").start();
    }

    /** 지역 이름 찾기 → [{name, area, lat, lon}] */
    static void geocode(String q, Done cb) {
        new Thread(() -> {
            JSONArray out = new JSONArray();
            try {
                String body = get("https://geocoding-api.open-meteo.com/v1/search?count=8&language=ko&format=json&name=" + URLEncoder.encode(q, "UTF-8"));
                JSONArray rs = new JSONObject(body).optJSONArray("results");
                for (int i = 0; rs != null && i < rs.length(); i++) {
                    JSONObject g = rs.getJSONObject(i);
                    JSONObject o = new JSONObject();
                    o.put("name", g.optString("name"));
                    String area = g.optString("admin1", "");
                    String country = g.optString("country", "");
                    if (!country.isEmpty() && !"대한민국".equals(country)) area = area.isEmpty() ? country : area + ", " + country;
                    o.put("area", area);
                    o.put("lat", g.getDouble("latitude"));
                    o.put("lon", g.getDouble("longitude"));
                    out.put(o);
                }
            } catch (Exception e) {
                Log.w(AodWeb.TAG, "geocode", e);
            }
            cb.done(out.toString());
        }, "aod-geo").start();
    }

    private static String get(String u) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL(u).openConnection();
        h.setConnectTimeout(8000);
        h.setReadTimeout(8000);
        h.setRequestProperty("User-Agent", "DeolnureumAOD/1.0");
        try (InputStream in = h.getInputStream()) {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            return bo.toString("UTF-8");
        } finally {
            h.disconnect();
        }
    }
}

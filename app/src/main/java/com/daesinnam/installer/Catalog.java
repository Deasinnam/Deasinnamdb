package com.daesinnam.installer;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 설치할 수 있는 덜누름 앱 목록과, GitHub 릴리스에서 찾은 최신 APK */
final class Catalog {
    static final String REPO = "Deasinnam/Deasinnamdb";

    static final class App {
        final String name, pkg, what, asset;
        final List<String> tags;    // 이 순서로 찾음. "xxx-v*" 는 가장 최근 버전 릴리스
        final boolean preview;
        // 릴리스에서 찾은 값
        String url, version, releaseName;
        long size, updatedAt;

        App(String name, String pkg, String what, String asset, boolean preview, String... tags) {
            this.name = name; this.pkg = pkg; this.what = what; this.asset = asset; this.preview = preview;
            this.tags = Arrays.asList(tags);
        }
        boolean found() { return url != null; }
    }

    static List<App> apps() {
        List<App> l = new ArrayList<>();
        l.add(new App("덜누름 데스크", "com.daesinnam.desk", "윈도우 11식 홈 화면", "DeolnureumDesk.apk", false, "desk-latest", "desk-v*"));
        l.add(new App("덜누름 덱스", "com.daesinnam.dex", "태블릿을 노트북처럼 — 창 막대 · 단축키", "DeolnureumDex.apk", true, "dex-preview"));
        l.add(new App("덜누름 사과", "com.daesinnam.sagwa", "iPadOS 느낌 홈 화면", "DeolnureumSagwa.apk", true, "sagwa-preview"));
        l.add(new App("덜누름 워크", "com.daesinnam.work", "문서 · 표 · 발표", "DeolnureumWork.apk", false, "work-latest", "work-v*"));
        l.add(new App("덜누름 노트", "com.daesinnam.note", "손글씨 노트", "DeolnureumNote.apk", false, "note-latest", "note-v*"));
        l.add(new App("덜누름 게임", "com.daesinnam.game", "게임 모음", "DeolnureumGame.apk", false, "game-latest", "game-v*"));
        l.add(new App("덜누름 패드", "com.daesinnam.pad", "패드", "DeolnureumPad.apk", false, "pad-latest", "pad-v*"));
        l.add(new App("덜누름 TV", "com.daesinnam.tv", "TV", "DeolnureumTV.apk", false, "tv-latest", "tv-v*"));
        l.add(new App("덜누름 PC 런처", "com.daesinnam.pc", "PC 런처", "DeolnureumPC.apk", false, "pc-latest", "pc-v*"));
        l.add(new App("덜누름 테이블", "com.daesinnam.tableorder", "테이블 주문", "DeolnureumTableOrder.apk", false, "tableorder-latest", "tableorder-v*"));
        l.add(new App("덜누름 벤치", "com.daesinnam.bench", "성능 측정", "DeolnureumBench.apk", true, "bench-preview"));
        l.add(new App("Chat DNR Ai", "com.daesinnam.localai", "기기 안에서 도는 AI", "ChatDNRAi.apk", false, "localai-android-latest", "localai-android-v*"));
        l.add(new App("에어포스원", "com.daesinnam.airforceone", "에어포스원", "AirForceOne-full.apk", false, "airforceone-v*"));
        l.add(new App("대신남 스피드미터", "com.daesinnam.speedometer", "스피드미터", "DaesinnamSpeedometer.apk", false, "speedometer-v*"));
        return l;
    }

    static String get(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(20000);
        c.setRequestProperty("Accept", "application/vnd.github+json");
        c.setRequestProperty("User-Agent", "DeolnureumInstaller");
        int code = c.getResponseCode();
        if (code != 200) throw new Exception("HTTP " + code);
        try (InputStream in = c.getInputStream()) {
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
            return b.toString("UTF-8");
        } finally { c.disconnect(); }
    }

    /** 릴리스 목록을 한 번 받아 각 앱의 내려받을 APK를 찾음 */
    static void resolve(List<App> apps) throws Exception {
        JSONArray rs = new JSONArray(get("https://api.github.com/repos/" + REPO + "/releases?per_page=100"));
        for (App a : apps) {
            a.url = null;
            for (String t : a.tags) {
                JSONObject best = null;
                for (int i = 0; i < rs.length(); i++) {
                    JSONObject r = rs.getJSONObject(i);
                    if (r.optBoolean("draft")) continue;
                    String tag = r.optString("tag_name");
                    boolean hit = t.endsWith("*") ? tag.startsWith(t.substring(0, t.length() - 1)) : tag.equals(t);
                    if (!hit || asset(r, a.asset) == null) continue;
                    if (best == null || r.optString("published_at").compareTo(best.optString("published_at")) > 0) best = r;
                }
                if (best == null) continue;
                JSONObject as = asset(best, a.asset);
                a.url = as.optString("browser_download_url");
                a.size = as.optLong("size");
                a.updatedAt = iso(as.optString("updated_at"));
                a.releaseName = best.optString("name");
                a.version = version(a.releaseName, best.optString("tag_name"));
                break;
            }
        }
    }

    private static JSONObject asset(JSONObject r, String name) {
        JSONArray as = r.optJSONArray("assets");
        if (as == null) return null;
        for (int i = 0; i < as.length(); i++) if (name.equals(as.optJSONObject(i).optString("name"))) return as.optJSONObject(i);
        return null;
    }

    private static String version(String name, String tag) {
        Matcher m = Pattern.compile("(\\d+(?:\\.\\d+)+)").matcher(name + " " + tag);
        return m.find() ? m.group(1) : null;
    }

    static long iso(String s) {
        try { return java.time.Instant.parse(s).toEpochMilli(); } catch (Exception e) { return 0; }
    }

    /** 1.10 > 1.9 처럼 숫자로 비교. 앞부분만 비교(0.7.9-one 같은 꼬리는 무시) */
    static int compare(String a, String b) {
        String[] x = a.replaceAll("[^0-9.].*", "").split("\\."), y = b.replaceAll("[^0-9.].*", "").split("\\.");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int p = i < x.length && !x[i].isEmpty() ? Integer.parseInt(x[i]) : 0;
            int q = i < y.length && !y[i].isEmpty() ? Integer.parseInt(y[i]) : 0;
            if (p != q) return Integer.compare(p, q);
        }
        return 0;
    }
}

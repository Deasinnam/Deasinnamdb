package com.daesinnam.tableorder;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.net.Uri;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.util.Log;
import android.view.View;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Collections;

/**
 * 덜누름 테이블 — 한 앱, 두 가지 쓰임.
 *  · 카운터(사장님 폴드, 덱스): 주문 서버를 켜고 주문 처리 화면(admin.html)을 띄움
 *  · 테이블 주문기(안 쓰는 태블릿 · 구형 폰): 와이파이에서 카운터를 찾아 주문 화면(table.html)을 띄움
 * 처음 켜면 어느 쪽으로 쓸지 고릅니다(start.html). 화면은 모두 웹(assets/web)으로 만들어 큰 화면 · 작은 화면에 맞춰 바뀝니다.
 */
public class MainActivity extends Activity {
    static final String TAG = "TableOrder";
    static final String SELFTEST_TAG = "TO_SELFTEST";
    static volatile boolean foreground;
    private static volatile boolean selftestStarted;
    private volatile String kitchenToken = ""; // 화면이 다시 만들어져도 점검은 한 번만

    private WebView web;
    private SharedPreferences prefs;
    private volatile String currentUrl = "";
    private final Handler ui = new Handler(Looper.getMainLooper());
    private NsdManager nsd;
    private NsdManager.DiscoveryListener discovery;
    private ValueCallback<Uri[]> fileCb;
    private boolean selftest;

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("tableorder", MODE_PRIVATE);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().setStatusBarColor(Color.parseColor("#F6F5F1"));
        if (Build.VERSION.SDK_INT >= 23) getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);

        web = new WebView(this);
        web.setBackgroundColor(Color.parseColor("#F6F5F1"));
        WebSettings ws = web.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setMediaPlaybackRequiresUserGesture(false);
        ws.setTextZoom(100);
        ws.setAllowFileAccess(false);
        ws.setAllowContentAccess(false);
        ws.setCacheMode(WebSettings.LOAD_DEFAULT);
        web.addJavascriptInterface(new Bridge(), "TO");
        web.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageStarted(WebView v, String url, android.graphics.Bitmap f) { currentUrl = url == null ? "" : url; }

            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                String h = r.getUrl().getHost();
                String s = r.getUrl().getScheme();
                if ("file".equals(s) || "127.0.0.1".equals(h) || (h != null && h.equals(prefs.getString("host", "")))) return false;
                return true; // 매장 밖 주소는 열지 않음(키오스크)
            }

            @Override
            public void onReceivedError(WebView v, WebResourceRequest r, WebResourceError e) {
                if (!r.isForMainFrame()) return;
                // 카운터를 못 찾음(꺼짐 · 와이파이 바뀜) → 다시 찾는 화면으로
                if ("table".equals(mode()) || "sub".equals(mode())) load("file:///android_asset/web/start.html#lost");
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onConsoleMessage(android.webkit.ConsoleMessage m) {
                if (selftest) Log.i(SELFTEST_TAG, "CONSOLE " + m.messageLevel() + " " + m.message() + " @" + m.lineNumber());
                return false;
            }

            @Override
            public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams p) {
                if (fileCb != null) fileCb.onReceiveValue(null);
                fileCb = cb;
                // 화면이 고른 종류대로: 사진(image/*) · 알림벨 소리(audio/*)
                String acc = "";
                try { String[] at = p.getAcceptTypes(); if (at != null && at.length > 0 && at[0] != null) acc = at[0]; } catch (Exception ignored) { }
                boolean audio = acc.startsWith("audio") || acc.contains(".mp3") || acc.contains(".wav");
                Intent i = new Intent(Intent.ACTION_GET_CONTENT).setType(audio ? "audio/*" : "image/*").addCategory(Intent.CATEGORY_OPENABLE);
                if (audio) i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"audio/*", "application/ogg"});
                try { startActivityForResult(Intent.createChooser(i, audio ? "알림벨 소리 고르기" : "메뉴 사진 고르기"), 7); } catch (Exception ex) { fileCb = null; return false; }
                return true;
            }
        });
        if ((getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0) WebView.setWebContentsDebuggingEnabled(true);
        android.widget.FrameLayout root = new android.widget.FrameLayout(this);
        root.setBackgroundColor(Color.parseColor("#F6F5F1"));
        root.addView(web, new android.widget.FrameLayout.LayoutParams(-1, -1));
        root.setOnApplyWindowInsetsListener((v, in) -> {
            int t = in.getSystemWindowInsetTop(), bo = in.getSystemWindowInsetBottom(), l = in.getSystemWindowInsetLeft(), r = in.getSystemWindowInsetRight();
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets i = in.getInsets(android.view.WindowInsets.Type.systemBars() | android.view.WindowInsets.Type.displayCutout() | android.view.WindowInsets.Type.ime());
                t = i.top; bo = i.bottom; l = i.left; r = i.right;
            }
            v.setPadding(l, t, r, bo);
            return in;
        });
        setContentView(root);

        selftest = getIntent().getBooleanExtra("to.selftest", false);
        if (selftest && !selftestStarted && b == null) { selftestStarted = true; runSelftest(); return; }
        go();
    }

    /** 고른 쓰임에 맞는 화면으로 */
    private void go() {
        String m = mode();
        if ("counter".equals(m)) {
            if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 3);
            OrderService.start(this);
            waitServerThen(() -> load("http://127.0.0.1:" + OrderServer.PORT + "/admin.html"));
        } else if (waitMode() && !prefs.getString("host", "").isEmpty()) { // 웨이팅 태블릿: 입구 접수 · 번호표 · 부르기
            load("http://" + prefs.getString("host", "") + ":" + OrderServer.PORT + "/wait.html");
            if (prefs.getBoolean("waitKiosk", true)) kiosk(true);
        } else if (pointMode() && !prefs.getString("host", "").isEmpty()) { // 0.8.5: 마일리지 적립 전용 화면(손님용 잠금 항상)
            load("http://" + prefs.getString("host", "") + ":" + OrderServer.PORT + "/point.html");
            kiosk(true);
        } else if ("sub".equals(m) && !prefs.getString("host", "").isEmpty()) { // 서브 기기: 메인 카운터의 주문판을 그대로
            load("http://" + prefs.getString("host", "") + ":" + OrderServer.PORT + "/admin.html");
        } else if ("table".equals(m) && !prefs.getString("host", "").isEmpty()) {
            load("http://" + prefs.getString("host", "") + ":" + OrderServer.PORT + "/table.html?t=" + prefs.getInt("table", 1));
            if (prefs.getBoolean("kiosk", false)) kiosk(true);
        } else {
            load("file:///android_asset/web/start.html");
        }
    }

    private void load(String url) { ui.post(() -> web.loadUrl(url)); }

    private String mode() { return prefs.getString("mode", ""); }

    /** 웨이팅 태블릿(서브 기기 중 웨이팅 역할) */
    private boolean waitMode() { return "sub".equals(mode()) && "wait".equals(prefs.getString("subRole", "")); }

    /** 0.8.5: 마일리지 적립 전용 화면(서브 기기 중 point 역할) */
    private boolean pointMode() { return "sub".equals(mode()) && "point".equals(prefs.getString("subRole", "")); }

    /** 서버가 실제로 켜질 때까지 잠깐 기다렸다가 화면을 띄움 */
    private void waitServerThen(Runnable r) {
        new Thread(() -> {
            for (int i = 0; i < 50; i++) {
                if (http("GET", "http://127.0.0.1:" + OrderServer.PORT + "/api/ping", null, null) != null) break;
                try { Thread.sleep(100); } catch (InterruptedException ignored) { }
            }
            ui.post(r);
        }).start();
    }

    @Override
    protected void onResume() {
        super.onResume();
        foreground = true;
        if (relockOnResume && "table".equals(mode())) { relockOnResume = false; if (prefs.getBoolean("kiosk", false)) kiosk(true); js("window.onAdminBack && onAdminBack()"); }
        // 0.8.5: 웨이팅 태블릿도 밖으로 나갔다 돌아오면 손님용 잠금을 다시
        if (relockOnResume && waitMode()) { relockOnResume = false; if (prefs.getBoolean("waitKiosk", true)) kiosk(true); js("window.onAdminBack && onAdminBack()"); }
        if (relockOnResume && pointMode()) { relockOnResume = false; kiosk(true); js("window.onAdminBack && onAdminBack()"); }
    }

    @Override
    protected void onPause() { super.onPause(); foreground = false; }

    @Override
    protected void onDestroy() {
        stopDiscovery();
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if ("table".equals(mode()) || waitMode() || pointMode()) { js("window.onBack && onBack()"); return; } // 손님이 뒤로 가기로 나가지 못하게
        if (web.canGoBack()) web.goBack(); else super.onBackPressed();
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == 8) { // 화면 잠금 확인 → 한 번 쓰는 허가(5분)를 카운터 화면에
            String g = res == RESULT_OK ? OrderServer.newResetGrant() : "";
            js("window.onOwnerLock && onOwnerLock(" + JSONObject.quote(g) + ")");
            return;
        }
        if (req == 11) { // 백업 저장
            Uri u = res == RESULT_OK && data != null ? data.getData() : null;
            if (u == null) { js("window.onBackup && onBackup('')"); return; }
            new Thread(() -> {
                String msg;
                try (OutputStream o = getContentResolver().openOutputStream(u, "wt")) {
                    int n = Backup.write(MainActivity.this, o);
                    msg = "백업 파일을 저장했어요 (사진 · 소리 " + n + "개 포함)";
                } catch (Exception e) {
                    Log.w(TAG, "backup: " + e);
                    msg = "백업하지 못했어요: " + e.getMessage();
                }
                js("window.onBackup && onBackup(" + JSONObject.quote(msg) + ")");
            }).start();
            return;
        }
        if (req == 12) { // 백업에서 되살리기
            Uri u = res == RESULT_OK && data != null ? data.getData() : null;
            if (u == null) { js("window.onRestore && onRestore('', false)"); return; }
            new Thread(() -> {
                String msg; boolean ok = false;
                try (InputStream in = getContentResolver().openInputStream(u)) {
                    Backup.read(MainActivity.this, in);
                    ok = true;
                    msg = "백업을 되살렸어요. 메뉴 · 가격 · 설정 · 마일리지 · 기록이 모두 옮겨졌어요";
                } catch (Exception e) {
                    Log.w(TAG, "restore: " + e);
                    msg = e instanceof IllegalArgumentException ? e.getMessage() : "되살리지 못했어요: " + e.getMessage();
                }
                final boolean fok = ok; final String fm = msg;
                ui.post(() -> {
                    if (fok && !"counter".equals(mode())) { prefs.edit().putString("mode", "counter").apply(); go(); ui.postDelayed(() -> toastJs(fm), 1500); return; }
                    js("window.onRestore && onRestore(" + JSONObject.quote(fm) + "," + fok + ")");
                });
            }).start();
            return;
        }
        if (req == 7 && fileCb != null) {
            Uri u = res == RESULT_OK && data != null ? data.getData() : null;
            fileCb.onReceiveValue(u == null ? null : new Uri[]{u});
            fileCb = null;
        }
    }

    // 테이블 관리자: 연 시각까지 · 틀린 횟수 · 잠금 · 밖으로 나갔다 돌아오면 다시 잠금
    private volatile long adminUntil = 0, pinLockUntil = 0;
    private volatile int pinFails = 0;
    private volatile boolean relockOnResume = false;

    private void js(String code) { ui.post(() -> web.evaluateJavascript(code, null)); }

    private void toastJs(String m) { ui.post(() -> android.widget.Toast.makeText(this, m, android.widget.Toast.LENGTH_LONG).show()); }

    /** 블루투스 연결 권한: 안드로이드 12(API 31)부터 BLUETOOTH_CONNECT, 그 아래는 설치할 때 받은 BLUETOOTH */
    private boolean btAllowed() {
        return Build.VERSION.SDK_INT < 31 || checkSelfPermission("android.permission.BLUETOOTH_CONNECT") == PackageManager.PERMISSION_GRANTED;
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] res) {
        super.onRequestPermissionsResult(req, perms, res);
        if (req == 9) js("window.onBtPerm && onBtPerm(" + btAllowed() + ")");
        if (req == 10) js("window.onSmsPerm && onSmsPerm(" + (checkSelfPermission(Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED) + ")");
    }

    private void kiosk(boolean on) {
        ui.post(() -> {
            try {
                if (on) startLockTask(); else stopLockTask();
            } catch (Exception e) {
                Log.w(TAG, "lockTask: " + e);
            }
            View d = getWindow().getDecorView();
            d.setSystemUiVisibility(on ? (View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_STABLE)
                    : (Build.VERSION.SDK_INT >= 23 ? View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR : 0));
        });
    }

    // ---------- 와이파이에서 카운터 찾기 ----------

    private void startDiscovery() {
        stopDiscovery();
        try {
            nsd = (NsdManager) getSystemService(NSD_SERVICE);
            discovery = new NsdManager.DiscoveryListener() {
                @Override public void onStartDiscoveryFailed(String t, int e) { js("window.onFindFail && onFindFail()"); }
                @Override public void onStopDiscoveryFailed(String t, int e) { }
                @Override public void onDiscoveryStarted(String t) { }
                @Override public void onDiscoveryStopped(String t) { }
                @Override public void onServiceLost(NsdServiceInfo s) { }
                @Override public void onServiceFound(NsdServiceInfo s) {
                    try {
                        nsd.resolveService(s, new NsdManager.ResolveListener() {
                            @Override public void onResolveFailed(NsdServiceInfo i, int e) { }
                            @Override public void onServiceResolved(NsdServiceInfo i) {
                                InetAddress a = i.getHost();
                                if (a == null) return;
                                String host = a.getHostAddress();
                                if (host == null || host.contains(":")) return; // IPv4만
                                try {
                                    JSONObject o = new JSONObject().put("name", i.getServiceName()).put("host", host);
                                    js("window.onFound && onFound(" + o + ")");
                                } catch (Exception ignored) { }
                            }
                        });
                    } catch (Exception ignored) { }
                }
            };
            nsd.discoverServices(OrderService.NSD_TYPE, NsdManager.PROTOCOL_DNS_SD, discovery);
        } catch (Exception e) {
            js("window.onFindFail && onFindFail()");
        }
    }

    private void stopDiscovery() {
        try { if (nsd != null && discovery != null) nsd.stopServiceDiscovery(discovery); } catch (Exception ignored) { }
        discovery = null;
    }

    static String lanIp() {
        try {
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!ni.isUp() || ni.isLoopback()) continue;
                String n = ni.getName();
                for (InetAddress a : Collections.list(ni.getInetAddresses())) {
                    if (a instanceof Inet4Address && !a.isLoopbackAddress() && (n.startsWith("wlan") || n.startsWith("eth") || n.startsWith("ap") || n.startsWith("swlan")))
                        return a.getHostAddress();
                }
            }
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces()))
                for (InetAddress a : Collections.list(ni.getInetAddresses()))
                    if (a instanceof Inet4Address && !a.isLoopbackAddress()) return a.getHostAddress();
        } catch (Exception ignored) { }
        return "";
    }

    /** 아주 작은 HTTP 도우미(점검 · 연결 확인용) */
    static String http(String method, String url, String body, String key) { return http(method, url, body, key, null); }

    static String http(String method, String url, String body, String key, String owner) {
        try {
            HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(1500);
            c.setReadTimeout(4000);
            c.setRequestMethod(method);
            if (key != null) c.setRequestProperty("X-Key", key);
            if (owner != null) c.setRequestProperty("X-Owner", owner);
            if (body != null) {
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", "application/json");
                try (OutputStream o = c.getOutputStream()) { o.write(body.getBytes(StandardCharsets.UTF_8)); }
            }
            int code = c.getResponseCode();
            InputStream in = code < 400 ? c.getInputStream() : c.getErrorStream();
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            for (int n; in != null && (n = in.read(buf)) > 0; ) b.write(buf, 0, n);
            String s = b.toString("UTF-8");
            return code < 400 ? s : "ERR " + code + " " + s;
        } catch (Exception e) {
            return null;
        }
    }

    // ---------- 화면(JS)과 이어지는 다리 ----------

    final class Bridge {
        private boolean local() { return currentUrl.startsWith("http://127.0.0.1:") || currentUrl.startsWith("file:///android_asset/"); }

        @JavascriptInterface public String mode() { return MainActivity.this.mode(); }

        @JavascriptInterface public String version() {
            try { return getPackageManager().getPackageInfo(getPackageName(), 0).versionName; } catch (Exception e) { return ""; }
        }

        /** 사장님 화면 열쇠: 이 기기 안의 카운터 화면에만 줌 */
        @JavascriptInterface public String key() {
            if (currentUrl.startsWith("http://127.0.0.1:")) return OrderService.key(MainActivity.this);
            String h = prefs.getString("host", "");
            if ("sub".equals(MainActivity.this.mode()) && !h.isEmpty() && currentUrl.startsWith("http://" + h + ":")) return prefs.getString("subToken", "");
            return "";
        }

        /** 서브 기기로 연결(주방 · 계산대): 성공하면 "" , 실패하면 이유 */
        @JavascriptInterface public String pair(String host, String code, String name, String role) {
            if (!local() || host == null || !host.matches("[0-9.]{7,15}")) return "주소가 올바르지 않아요";
            try {
                String r = http("POST", "http://" + host + ":" + OrderServer.PORT + "/api/pair", new JSONObject().put("code", code).put("name", name).put("role", role).toString(), null);
                if (r == null) return "카운터에 닿지 않았어요. 같은 와이파이인지 확인해 주세요";
                if (r.startsWith("ERR")) { try { return new JSONObject(r.substring(r.indexOf('{'))).optString("error", "연결하지 못했어요"); } catch (Exception e) { return "연결하지 못했어요"; } }
                JSONObject j = new JSONObject(r);
                prefs.edit().putString("mode", "sub").putString("host", host).putString("subToken", j.getString("token"))
                        .putString("subRole", j.optString("role")).putString("subName", j.optString("name")).apply();
                ui.post(MainActivity.this::go);
                return "";
            } catch (Exception e) {
                return "연결하지 못했어요";
            }
        }

        /** 0.8.6: 카운터에 적힌 이 기기의 쓰임(메인에서 바꾼 것)을 앱에도 맞추고 그 화면으로. 바뀌면 true */
        @JavascriptInterface public boolean subRole(String r) {
            String h = prefs.getString("host", "");
            if (!"sub".equals(MainActivity.this.mode()) || h.isEmpty() || !currentUrl.startsWith("http://" + h + ":")) return false;
            if (!("kitchen".equals(r) || "counter".equals(r) || "wait".equals(r) || "point".equals(r))) return false;
            if (r.equals(prefs.getString("subRole", ""))) return false;
            boolean wasLocked = waitMode() || pointMode();
            prefs.edit().putString("subRole", r).apply();
            if (wasLocked && !waitMode() && !pointMode()) kiosk(false);
            ui.post(MainActivity.this::go);
            return true;
        }

        /** 서브 기기 연결 끊고 처음 화면으로 */
        @JavascriptInterface public void leaveSub() {
            if (!"sub".equals(MainActivity.this.mode())) return;
            if (waitMode() || pointMode()) kiosk(false);
            prefs.edit().putString("mode", "").remove("subToken").apply();
            load("file:///android_asset/web/start.html");
        }

        /** AI 열쇠 받는 곳을 브라우저로 열기(정해진 세 곳만) */
        @JavascriptInterface public void openUrl(String url) {
            if (url == null || !url.matches("https://(platform\\.openai\\.com|aistudio\\.google\\.com|console\\.anthropic\\.com|platform\\.claude\\.com)/.*")) return;
            ui.post(() -> { try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); } catch (Exception ignored) { } });
        }

        /** 복사해 둔 열쇠 붙여넣기(이 기기의 카운터 화면에서만) */
        @JavascriptInterface public String clip() {
            if (!currentUrl.startsWith("http://127.0.0.1:")) return "";
            final String[] r = {""};
            final java.util.concurrent.CountDownLatch l = new java.util.concurrent.CountDownLatch(1);
            ui.post(() -> {
                try {
                    android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                    if (cm != null && cm.hasPrimaryClip() && cm.getPrimaryClip().getItemCount() > 0) {
                        CharSequence t = cm.getPrimaryClip().getItemAt(0).coerceToText(MainActivity.this);
                        r[0] = t == null ? "" : t.toString().trim();
                    }
                } catch (Exception ignored) { }
                l.countDown();
            });
            try { l.await(2, java.util.concurrent.TimeUnit.SECONDS); } catch (InterruptedException ignored) { }
            return r[0].length() > 300 ? "" : r[0];
        }

        /** 구독 중인 ChatGPT · Gemini 앱으로 사진 설명 보내기(설명은 복사도 해 둠). 결과: sent · opened · store · none */
        @JavascriptInterface public String shareToApp(String app, String text) {
            if (!currentUrl.startsWith("http://127.0.0.1:") || text == null) return "none";
            final String t = text.length() > 2000 ? text.substring(0, 2000) : text;
            final String[] pkgs = "gemini".equals(app) ? new String[]{"com.google.android.apps.bard", "com.google.android.googlequicksearchbox"} : new String[]{"com.openai.chatgpt"};
            final String[] r = {"none"};
            final java.util.concurrent.CountDownLatch l = new java.util.concurrent.CountDownLatch(1);
            ui.post(() -> {
                try {
                    android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                    if (cm != null) cm.setPrimaryClip(android.content.ClipData.newPlainText("메뉴 사진 설명", t));
                } catch (Exception ignored) { }
                PackageManager pm = getPackageManager();
                for (String p : pkgs) {
                    Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, t).setPackage(p);
                    if (send.resolveActivity(pm) != null) { try { startActivity(send); r[0] = "sent"; break; } catch (Exception ignored) { } }
                    Intent open = pm.getLaunchIntentForPackage(p);
                    if (open != null) { try { startActivity(open); r[0] = "opened"; break; } catch (Exception ignored) { } }
                }
                if ("none".equals(r[0])) {
                    try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=" + pkgs[0]))); r[0] = "store"; } catch (Exception ignored) { }
                }
                l.countDown();
            });
            try { l.await(3, java.util.concurrent.TimeUnit.SECONDS); } catch (InterruptedException ignored) { }
            return r[0];
        }

        @JavascriptInterface public boolean isSub() { return "sub".equals(MainActivity.this.mode()); }

        @JavascriptInterface public String ip() { return lanIp(); }

        @JavascriptInterface public int table() { return prefs.getInt("table", 1); }

        @JavascriptInterface public boolean kioskOn() { return prefs.getBoolean("kiosk", false); }

        @JavascriptInterface public void useCounter() {
            if (!local()) return;
            prefs.edit().putString("mode", "counter").apply();
            ui.post(MainActivity.this::go);
        }

        @JavascriptInterface public void find() { if (local()) ui.post(MainActivity.this::startDiscovery); }

        @JavascriptInterface public void stopFind() { ui.post(MainActivity.this::stopDiscovery); }

        /** 카운터 주소가 맞는지 확인(가게 이름을 돌려줌, 못 찾으면 빈 값) */
        @JavascriptInterface public String check(String host) {
            if (host == null || !host.matches("[0-9.]{7,15}")) return "";
            String r = http("GET", "http://" + host + ":" + OrderServer.PORT + "/api/ping", null, null);
            try { return r != null && !r.startsWith("ERR") ? new JSONObject(r).optString("shop", "카운터") : ""; } catch (Exception e) { return ""; }
        }

        /** 테이블 주문기로 쓰기: 카운터 주소 · 테이블 번호 · 키오스크 · 나가기 비밀번호 */
        @JavascriptInterface public void useTable(String host, int table, boolean kiosk, String pin) {
            if (!local() || host == null || !host.matches("[0-9.]{7,15}")) return;
            prefs.edit().putString("mode", "table").putString("host", host).putInt("table", Math.max(1, Math.min(99, table)))
                    .putBoolean("kiosk", kiosk).putString("pin", pin == null || pin.length() < 4 ? "0000" : pin).apply();
            ui.post(MainActivity.this::go);
        }

        // ---------- 테이블 메뉴판의 「관리자」: 비밀번호로 열고 → 밖으로 나가기 · 비밀번호 바꾸기 · 키오스크 · 테이블 번호 · 설정 ----------

        /** 관리자 열기. 이 테이블 비밀번호, 또는 카운터의 관리자 비밀번호. 5번 틀리면 1분 잠금. "ok" · "bad" · "wait:초" */
        @JavascriptInterface public String unlock(String pin) {
            if (!"table".equals(MainActivity.this.mode())) return "bad";
            long now = System.currentTimeMillis();
            if (now < pinLockUntil) return "wait:" + ((pinLockUntil - now) / 1000 + 1);
            boolean ok = pin != null && !pin.isEmpty() && prefs.getString("pin", "0000").equals(pin);
            if (!ok && pin != null && !pin.isEmpty()) { // 카운터의 관리자 비밀번호도 통함(테이블 비밀번호를 잊었을 때)
                String host = prefs.getString("host", "");
                if (host.matches("[0-9.]{7,15}")) {
                    try {
                        String r = http("POST", "http://" + host + ":" + OrderServer.PORT + "/api/owner/login", new JSONObject().put("pw", pin).toString(), null);
                        ok = r != null && !r.startsWith("ERR") && new JSONObject(r).optBoolean("ok");
                    } catch (Exception ignored) { }
                }
            }
            if (!ok) {
                if (++pinFails >= 5) { pinFails = 0; pinLockUntil = now + 60_000; return "wait:60"; }
                return "bad";
            }
            pinFails = 0;
            adminUntil = now + 3 * 60_000;
            return "ok";
        }

        private boolean opened() { return "table".equals(MainActivity.this.mode()) && System.currentTimeMillis() < adminUntil; }

        @JavascriptInterface public void lockAdmin() { adminUntil = 0; }

        @JavascriptInterface public String tableInfo() {
            try {
                return new JSONObject().put("table", prefs.getInt("table", 1)).put("kiosk", prefs.getBoolean("kiosk", false))
                        .put("defaultPin", "0000".equals(prefs.getString("pin", "0000"))).put("version", BuildConfig.VERSION_NAME).toString();
            } catch (Exception e) { return "{}"; }
        }

        /** 밖으로 나가기: 잠금(키오스크)을 풀고 홈 화면으로. 다시 앱을 열면 메뉴판이 다시 잠김 */
        @JavascriptInterface public boolean exitOut() {
            if (!opened()) return false;
            adminUntil = 0;
            relockOnResume = prefs.getBoolean("kiosk", false);
            kiosk(false);
            ui.postDelayed(() -> moveTaskToBack(true), 250);
            return true;
        }

        @JavascriptInterface public boolean setPin(String pin) {
            if (!opened() || pin == null || !pin.matches("\\d{4,8}")) return false;
            prefs.edit().putString("pin", pin).apply();
            return true;
        }

        @JavascriptInterface public boolean setKiosk(boolean on) {
            if (!opened()) return false;
            prefs.edit().putBoolean("kiosk", on).apply();
            kiosk(on);
            return true;
        }

        @JavascriptInterface public boolean setTableNo(int n) {
            if (!opened() || n < 1 || n > 99) return false;
            prefs.edit().putInt("table", n).apply();
            adminUntil = 0;
            ui.post(MainActivity.this::go);
            return true;
        }

        /** 설정 화면으로(카운터 다시 찾기 · 쓰임 바꾸기) */
        @JavascriptInterface public boolean toSetup() {
            if (!opened()) return false;
            adminUntil = 0;
            kiosk(false);
            prefs.edit().putString("mode", "").apply();
            load("file:///android_asset/web/start.html#setup");
            return true;
        }

        /** 테이블 화면에서 설정으로 나가기(비밀번호 맞으면) */
        @JavascriptInterface public boolean leave(String pin) {
            if (!prefs.getString("pin", "0000").equals(pin)) return false;
            kiosk(false);
            prefs.edit().putString("mode", "").apply();
            load("file:///android_asset/web/start.html#setup");
            return true;
        }

        /** 카운터 그만 쓰기(서버 끔) */
        @JavascriptInterface public void stopCounter() {
            if (!currentUrl.startsWith("http://127.0.0.1:")) return;
            OrderService.stop(MainActivity.this);
            prefs.edit().putString("mode", "").apply();
            load("file:///android_asset/web/start.html");
        }

        /** 카운터를 오래 못 찾으면 다시 찾는 화면으로 */
        @JavascriptInterface public void lost() { if ("table".equals(MainActivity.this.mode()) || "sub".equals(MainActivity.this.mode())) load("file:///android_asset/web/start.html#lost"); }

        /** 저장된 카운터로 다시(연결 끊겼을 때) */
        @JavascriptInterface public String savedHost() { return prefs.getString("host", ""); }

        @JavascriptInterface public void reconnect(String host) {
            if (!local()) return;
            if (host != null && host.matches("[0-9.]{7,15}")) prefs.edit().putString("host", host).putString("mode", "sub".equals(MainActivity.this.mode()) ? "sub" : "table").apply();
            ui.post(MainActivity.this::go);
        }

        @JavascriptInterface public void beep() {
            try { new ToneGenerator(AudioManager.STREAM_NOTIFICATION, 90).startTone(ToneGenerator.TONE_PROP_BEEP2, 350); } catch (Exception ignored) { }
        }

        @JavascriptInterface public void vibrate(int ms) {
            try {
                Vibrator v = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
                if (Build.VERSION.SDK_INT >= 26) v.vibrate(VibrationEffect.createOneShot(Math.min(ms, 1000), VibrationEffect.DEFAULT_AMPLITUDE));
                else v.vibrate(Math.min(ms, 1000));
            } catch (Exception ignored) { }
        }

        @JavascriptInterface public boolean pinned() {
            ActivityManager am = (ActivityManager) getSystemService(ACTIVITY_SERVICE);
            return Build.VERSION.SDK_INT >= 23 && am.getLockTaskModeState() != ActivityManager.LOCK_TASK_MODE_NONE;
        }

        // ---------- 영수증 프린터(블루투스) · 메인 카운터 화면에서만 ----------

        private boolean mainCounter() { return currentUrl.startsWith("http://127.0.0.1:"); }

        /** 웨이팅 태블릿 화면(연결된 카운터의 wait.html) */
        private boolean waitScreen() { String h = prefs.getString("host", ""); return "sub".equals(MainActivity.this.mode()) && !h.isEmpty() && currentUrl.startsWith("http://" + h + ":" + OrderServer.PORT + "/wait.html"); }

        /** 0.8.5: 마일리지 적립 화면(연결된 카운터의 point.html) */
        private boolean pointScreen() { String h = prefs.getString("host", ""); return "sub".equals(MainActivity.this.mode()) && !h.isEmpty() && currentUrl.startsWith("http://" + h + ":" + OrderServer.PORT + "/point.html"); }

        /** 영수증 · 번호표 프린터를 쓸 수 있는 화면: 메인 카운터 · 웨이팅 태블릿 */
        private boolean printerScreen() { return mainCounter() || waitScreen(); }

        /** 웨이팅 태블릿 잠금(손님이 홈 · 뒤로 가기로 나가지 못하게). 직원 화면에서만 부름 */
        @JavascriptInterface public void waitKiosk(boolean on) {
            if (!waitScreen()) return;
            prefs.edit().putBoolean("waitKiosk", on).apply();
            kiosk(on);
        }

        @JavascriptInterface public boolean waitKioskOn() { return prefs.getBoolean("waitKiosk", true); }

        /**
         * 0.8.5: 웨이팅 태블릿에서 밖으로 나가기. 직원 화면 비밀번호(또는 카운터 관리자 비밀번호)를
         * 카운터에 한 번 더 확인한 뒤, 손님용 잠금을 풀고 홈 화면으로. 앱을 다시 열면 다시 잠김.
         * "ok" · "bad" · 그 밖의 문자열은 화면에 보일 까닭
         */
        @JavascriptInterface public String exitWait(String pin) {
            if ((!waitScreen() && !pointScreen()) || pin == null || pin.isEmpty()) return "bad";
            String host = prefs.getString("host", "");
            try {
                String r = http("POST", "http://" + host + ":" + OrderServer.PORT + "/api/admin/wait/unlock",
                        new JSONObject().put("pin", pin).toString(), prefs.getString("subToken", ""));
                if (r == null) return "카운터에 닿지 않았어요";
                if (r.startsWith("ERR")) {
                    try { return new JSONObject(r.substring(r.indexOf('{'))).optString("error", "비밀번호가 맞지 않아요"); }
                    catch (Exception e) { return "비밀번호가 맞지 않아요"; }
                }
                JSONObject j = new JSONObject(r);
                if (!j.optBoolean("ok")) return j.optString("error", "bad");
            } catch (Exception e) {
                return "카운터에 닿지 않았어요";
            }
            boolean pt = pointScreen();
            if (pt && !pointMode()) prefs.edit().putString("subRole", "point").apply(); // 0.8.7: 메인에서 쓰임을 바꾼 기기도 앱 쪽을 맞춤
            relockOnResume = pt || prefs.getBoolean("waitKiosk", true);
            kiosk(false);
            ui.postDelayed(() -> moveTaskToBack(true), 250);
            return "ok";
        }

        /** 0.8.5: 메인 카운터 · 서브 기기(주방 · 계산대)에서 밖으로 나가기(홈 화면). 주문은 계속 받음 */
        @JavascriptInterface public boolean exitApp() {
            if (!mainCounter() && !"sub".equals(MainActivity.this.mode())) return false;
            ui.post(() -> moveTaskToBack(true));
            return true;
        }

        /**
         * 0.8.5: 백업 파일 만들기(메인 카운터). 메뉴 · 가격 · 설정 · 마일리지 · 결제 기록 · 장부 · 메뉴 사진 · 알림벨을
         * zip 하나로. 저장할 곳(내 파일 · 드라이브 · USB)은 안드로이드 저장 창에서 고름. 답은 window.onBackup(문구)
         */
        @JavascriptInterface public boolean backupSave() {
            if (!mainCounter()) return false;
            String name = "덜누름테이블-백업-" + new java.text.SimpleDateFormat("yyyyMMdd-HHmm", java.util.Locale.KOREA).format(new java.util.Date()) + ".zip";
            Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/zip").putExtra(Intent.EXTRA_TITLE, name);
            ui.post(() -> { try { startActivityForResult(i, 11); } catch (Exception e) { js("window.onBackup && onBackup('저장 창을 열지 못했어요')"); } });
            return true;
        }

        /** 0.8.5: 백업 파일로 되살리기(메인 카운터 · 처음 화면). 처음 화면이면 이 기기가 메인 카운터가 됨. 답은 window.onRestore(문구, 성공) */
        @JavascriptInterface public boolean backupLoad() {
            if (!mainCounter() && !(currentUrl.startsWith("file:///android_asset/") && "".equals(MainActivity.this.mode()))) return false;
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
                    .putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"application/zip", "application/x-zip-compressed", "application/octet-stream", "application/json"});
            ui.post(() -> { try { startActivityForResult(i, 12); } catch (Exception e) { js("window.onRestore && onRestore('파일 창을 열지 못했어요', false)"); } });
            return true;
        }

        /** 웨이팅 문자 권한(메인 카운터 폰에서 바로 보내기) */
        @JavascriptInterface public boolean smsAllowed() { return checkSelfPermission(Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED; }

        /** 문자 권한 묻기. 답은 window.onSmsPerm(true|false) */
        @JavascriptInterface public void smsAsk() {
            if (!mainCounter()) return;
            if (smsAllowed()) { js("window.onSmsPerm && onSmsPerm(true)"); return; }
            ui.post(() -> requestPermissions(new String[]{Manifest.permission.SEND_SMS}, 10));
        }

        /** 시험 문자(설정 화면) */
        @JavascriptInterface public String smsTest(String phone, String text) {
            if (!mainCounter()) return "no";
            String p = Store.mobile(phone);
            if (p.isEmpty()) return "bad";
            return OrderService.sendSms(MainActivity.this, p, text == null || text.isEmpty() ? "[덜누름 테이블] 웨이팅 문자 시험이에요." : text);
        }

        /** 직접 전화 걸기 · 문자 앱 열기(메인 카운터, 번호는 카운터가 줌) */
        @JavascriptInterface public void dial(String phone, String smsText) {
            if (!mainCounter()) return;
            String p = Store.mobile(phone);
            if (p.isEmpty()) return;
            ui.post(() -> {
                try {
                    Intent i = smsText == null ? new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + p)) : new Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + p)).putExtra("sms_body", smsText);
                    startActivity(i);
                } catch (Exception ignored) { }
            });
        }

        /** 블루투스 연결 권한이 있는지(안드로이드 12부터 따로 물어봄) */
        @JavascriptInterface public boolean btAllowed() { return MainActivity.this.btAllowed(); }

        /** 블루투스 연결 권한 묻기. 답은 window.onBtPerm(true|false) */
        @JavascriptInterface public void btAsk() {
            if (!printerScreen()) return;
            if (MainActivity.this.btAllowed()) { js("window.onBtPerm && onBtPerm(true)"); return; }
            ui.post(() -> requestPermissions(new String[]{"android.permission.BLUETOOTH_CONNECT"}, 9));
        }

        /** 짝지은 블루투스 기기 목록: {"ok":true,"list":[{addr,name,printer}]} 또는 {"ok":false,"perm":true|false,"error":…} */
        @JavascriptInterface public String printers() {
            try {
                if (!printerScreen()) return "{\"ok\":false,\"error\":\"메인 카운터에서만 쓸 수 있어요\"}";
                if (!MainActivity.this.btAllowed()) return "{\"ok\":false,\"perm\":true,\"error\":\"블루투스 연결 권한이 필요해요\"}";
                return new JSONObject().put("ok", true).put("list", Printer.bonded()).toString();
            } catch (Exception e) {
                try { return new JSONObject().put("ok", false).put("error", e.getMessage() == null ? "블루투스를 읽지 못했어요" : e.getMessage()).toString(); } catch (Exception x) { return "{\"ok\":false}"; }
            }
        }

        /** 영수증 그림(PNG base64)을 프린터로. 뒤에서 찍고 끝나면 window.onPrinted(id, true|false, "이유") */
        @JavascriptInterface public void print(String id, String addr, String png, int dots, int feed) {
            if (!printerScreen()) return;
            final String jid = JSONObject.quote(id == null ? "" : id);
            if (!MainActivity.this.btAllowed()) { js("window.onPrinted && onPrinted(" + jid + ",false," + JSONObject.quote("블루투스 연결 권한이 필요해요. 설정 › 영수증 프린터에서 허용해 주세요") + ")"); return; }
            new Thread(() -> {
                String err = "";
                try { Printer.printPng(addr, png, dots, feed); }
                catch (Throwable e) { err = e.getMessage() == null ? "인쇄하지 못했어요" : e.getMessage(); Log.w(TAG, "print: " + e); }
                js("window.onPrinted && onPrinted(" + jid + "," + err.isEmpty() + "," + JSONObject.quote(err) + ")");
            }, "print").start();
        }

        // ---------- 관리자 비밀번호를 잊었을 때: 이 기기 화면 잠금(지문 · PIN · 패턴)으로 확인 ----------

        /** "ok"(확인 창을 띄움, 답은 window.onOwnerLock(허가 또는 "")) · "nolock"(화면 잠금이 없음) · "no" */
        @JavascriptInterface public String ownerResetByLock() {
            if (!mainCounter()) return "no";
            android.app.KeyguardManager km = (android.app.KeyguardManager) getSystemService(KEYGUARD_SERVICE);
            if (km == null || !km.isKeyguardSecure()) return "nolock";
            @SuppressWarnings("deprecation")
            Intent i = km.createConfirmDeviceCredentialIntent("관리자 비밀번호 다시 정하기", "이 휴대폰의 화면 잠금(지문 · PIN · 패턴)을 확인하면 관리자 비밀번호를 새로 정할 수 있어요");
            if (i == null) return "nolock";
            ui.post(() -> { try { startActivityForResult(i, 8); } catch (Exception e) { js("window.onOwnerLock && onOwnerLock('')"); } });
            return "ok";
        }
    }

    // ---------- 에뮬레이터 자동 점검 ----------

    private void st(String s) { Log.i(SELFTEST_TAG, s); }

    private void check(boolean ok, String what) { st((ok ? "PASS " : "FAIL ") + what); }

    private void runSelftest() {
        prefs.edit().putString("mode", "counter").apply();
        OrderService.start(this);
        new Thread(() -> {
            try {
                String base = "http://127.0.0.1:" + OrderServer.PORT;
                String key = OrderService.key(this);
                String ping = null;
                for (int i = 0; i < 60 && ping == null; i++) { ping = http("GET", base + "/api/ping", null, null); if (ping == null) Thread.sleep(200); }
                check(ping != null && ping.contains("deolnureum-tableorder"), "server up " + ping);
                http("POST", base + "/api/admin/reset", "{}", key);
                String st0 = http("GET", base + "/api/state?table=3", null, null);
                JSONObject s0 = new JSONObject(st0);
                check(s0.getJSONArray("items").length() >= 5, "menu for table " + s0.getJSONArray("items").length());
                http("POST", base + "/api/admin/settings", "{\"skin\":\"premium\"}", key);
                check("premium".equals(new JSONObject(http("GET", base + "/api/state?table=3", null, null)).optString("skin")), "default skin premium");

                // 가격을 속여 보내도 카운터 메뉴 값으로 계산되는지
                String r = http("POST", base + "/api/order", "{\"table\":3,\"items\":[{\"id\":\"americano\",\"qty\":2,\"price\":1},{\"id\":\"cake\",\"qty\":1}],\"note\":\"얼음 적게\"}", null);
                JSONObject od = new JSONObject(r).getJSONObject("order");
                check(od.getLong("total") == 4500 * 2 + 6500, "order total " + od.getLong("total"));
                // 같은 주문 열쇠로 두 번 보내도 한 번만
                String d1 = http("POST", base + "/api/order", "{\"table\":4,\"key\":\"t4-dup\",\"items\":[{\"id\":\"tea\",\"qty\":1}]}", null);
                String d2 = http("POST", base + "/api/order", "{\"table\":4,\"key\":\"t4-dup\",\"items\":[{\"id\":\"tea\",\"qty\":1}]}", null);
                JSONObject a0 = new JSONObject(http("GET", base + "/api/admin", null, key));
                int t4 = 0;
                for (int i = 0; i < a0.getJSONArray("orders").length(); i++) if (a0.getJSONArray("orders").getJSONObject(i).getInt("table") == 4) t4++;
                check(new JSONObject(d1).getJSONObject("order").getString("id").equals(new JSONObject(d2).getJSONObject("order").getString("id")) && t4 == 1, "duplicate order blocked");
                http("POST", base + "/api/admin/status", new JSONObject().put("id", new JSONObject(d1).getJSONObject("order").getString("id")).put("status", "canceled").toString(), key);
                http("POST", base + "/api/order", "{\"table\":5,\"items\":[{\"id\":\"latte\",\"qty\":1},{\"id\":\"croffle\",\"qty\":2}]}", null);
                http("POST", base + "/api/order", "{\"table\":1,\"items\":[{\"id\":\"ade\",\"qty\":3}]}", null);
                http("POST", base + "/api/call", "{\"table\":2,\"what\":\"물 · 물티슈\"}", null);

                String noKey = http("GET", base + "/api/admin", null, "wrong");
                check(noKey != null && noKey.startsWith("ERR 403"), "admin needs key");
                JSONObject ad = new JSONObject(http("GET", base + "/api/admin", null, key));
                check(ad.getJSONArray("orders").length() == 4 && ad.getJSONArray("calls").length() == 1, "admin sees orders");
                check(ad.getLong("todaySales") == 15500 + 15000 + 18000, "today sales " + ad.getLong("todaySales"));

                http("POST", base + "/api/admin/status", new JSONObject().put("id", od.getString("id")).put("status", "cooking").toString(), key);
                http("POST", base + "/api/admin/soldout", "{\"id\":\"cookie\",\"on\":true}", key);
                String sold = http("POST", base + "/api/order", "{\"table\":4,\"items\":[{\"id\":\"cookie\",\"qty\":1}]}", null);
                check(sold != null && sold.startsWith("ERR 400") && sold.contains("품절"), "soldout rejected");
                JSONObject s3 = new JSONObject(http("GET", base + "/api/state?table=3", null, null));
                check(s3.getJSONArray("orders").length() == 1 && "cooking".equals(s3.getJSONArray("orders").getJSONObject(0).getString("status")), "table sees status");

                // 바뀔 때 바로 깨어나는지(롱 폴링)
                long rev = ad.getLong("rev") + 2;
                long t0 = System.currentTimeMillis();
                new Thread(() -> { try { Thread.sleep(600); http("POST", base + "/api/call", "{\"table\":6,\"what\":\"직원 호출\"}", null); } catch (Exception ignored) { } }).start();
                JSONObject w = new JSONObject(http("GET", base + "/api/admin?rev=" + new JSONObject(http("GET", base + "/api/admin", null, key)).getLong("rev"), null, key));
                long dt = System.currentTimeMillis() - t0;
                check(dt >= 400 && dt < 5000 && w.getJSONArray("calls").length() == 2, "long poll wakes " + dt + "ms");

                // 사진 올리기
                byte[] jpg = tinyJpeg();
                HttpURLConnection c = (HttpURLConnection) new URL(base + "/api/admin/image").openConnection();
                c.setDoOutput(true);
                c.setRequestMethod("POST");
                c.setRequestProperty("X-Key", key);
                try (OutputStream o = c.getOutputStream()) { o.write(jpg); }
                String up = new String(OrderServer.readAll(c.getInputStream()), StandardCharsets.UTF_8);
                String img = new JSONObject(up).getString("img");
                HttpURLConnection g = (HttpURLConnection) new URL(base + img).openConnection();
                check(g.getResponseCode() == 200 && "image/jpeg".equals(g.getContentType()), "image upload " + img);

                String page = http("GET", base + "/table.html", null, null);
                check(page != null && page.contains("<html"), "table page served");
                String lan = lanIp();
                String viaLan = lan.isEmpty() ? null : http("GET", "http://" + lan + ":" + OrderServer.PORT + "/api/ping", null, null);
                check(viaLan != null, "reachable on LAN ip " + lan);

                // AI와 연동하기: 가짜 AI 서버(이 기기 안)로 OpenAI · Gemini 방식 모두 확인
                int fport = fakeAi();
                http("POST", base + "/api/admin/ai", new JSONObject().put("base", "http://127.0.0.1:" + fport).toString(), key);
                for (String pv : new String[]{"openai", "gemini"}) {
                    http("POST", base + "/api/admin/ai", new JSONObject().put("provider", pv).put("key", "test-secret-" + pv).put("imageProvider", pv).toString(), key);
                    String tr = http("POST", base + "/api/admin/ai/test", new JSONObject().put("provider", pv).toString(), key);
                    String gr = http("POST", base + "/api/admin/ai/image", "{\"prompt\":\"아메리카노 사진\"}", key);
                    String gimg = gr != null && !gr.startsWith("ERR") ? new JSONObject(gr).optString("img") : "";
                    HttpURLConnection gi = gimg.isEmpty() ? null : (HttpURLConnection) new URL(base + gimg).openConnection();
                    check(tr != null && !tr.startsWith("ERR") && gi != null && gi.getResponseCode() == 200 && "image/jpeg".equals(gi.getContentType()), "ai " + pv + " image " + gr);
                }
                // 회사 오류 안내: 결제 없음 · Gemini 무료 한도 · 모델 이름
                String e1 = AiImage.explain("https://api.openai.com/v1/images/generations", 429, "{\"error\":{\"message\":\"You exceeded your current quota, please check your plan and billing details.\",\"type\":\"insufficient_quota\",\"code\":\"insufficient_quota\"}}", null);
                String e2 = AiImage.explain("https://generativelanguage.googleapis.com/v1beta/models/x:generateContent", 429, "{\"error\":{\"code\":429,\"message\":\"Quota exceeded for metric: generate_content_free_tier_requests, limit: 0\",\"status\":\"RESOURCE_EXHAUSTED\"}}", null);
                String e3 = AiImage.explain("https://api.openai.com/v1/images/generations", 404, "{\"error\":{\"message\":\"The model does not exist\"}}", null);
                check(e1.contains("Billing") && e2.contains("유료 등급") && e3.contains("모델"), "ai errors explained");
                // Claude: 메뉴 설명 · 사진 설명 쓰기(그림은 만들지 않음)
                http("POST", base + "/api/admin/ai", "{\"provider\":\"claude\",\"key\":\"test-secret-claude\"}", key);
                String ct0 = http("POST", base + "/api/admin/ai/test", "{\"provider\":\"claude\"}", key);
                String cw = http("POST", base + "/api/admin/ai/write", "{\"kind\":\"desc\",\"name\":\"카페라떼\",\"cat\":\"커피\"}", key);
                String cp = http("POST", base + "/api/admin/ai/write", "{\"kind\":\"prompt\",\"name\":\"카페라떼\"}", key);
                check(ct0 != null && !ct0.startsWith("ERR") && cw != null && new JSONObject(cw).optString("text").contains("라떼") && cp != null && !cp.startsWith("ERR"), "ai claude writes " + cw);
                String info = http("GET", base + "/api/admin/ai", null, key);
                JSONObject ij = new JSONObject(info);
                String pub = http("GET", base + "/api/state?table=1", null, null) + http("GET", base + "/api/admin", null, key);
                check(ij.getJSONObject("providers").getJSONObject("claude").getBoolean("connected") && ij.getBoolean("imageReady") && ij.getBoolean("textReady")
                        && !info.contains("test-secret") && !pub.contains("test-secret"), "ai three providers, keys private");
                String bad = http("POST", base + "/api/admin/ai/image", "{\"prompt\":\"x\"}", key);
                check(bad != null && bad.startsWith("ERR 400"), "ai short prompt rejected");
                // Claude만 연결된 경우: 사진은 안 되고 이유를 알려 줌
                http("POST", base + "/api/admin/ai", "{\"provider\":\"openai\",\"key\":\"\"}", key);
                http("POST", base + "/api/admin/ai", "{\"provider\":\"gemini\",\"key\":\"\"}", key);
                String onlyC = http("POST", base + "/api/admin/ai/image", "{\"prompt\":\"아메리카노 사진\"}", key);
                check(onlyC != null && onlyC.startsWith("ERR 400") && onlyC.contains("Claude"), "claude-only explains no images");
                http("POST", base + "/api/admin/ai", "{\"disconnectAll\":true,\"base\":\"\"}", key);
                String off = http("POST", base + "/api/admin/ai/image", "{\"prompt\":\"아메리카노 사진\"}", key);
                check(off != null && off.startsWith("ERR 400") && off.contains("연동"), "ai off needs connect");

                // 주방 · 보조 계산대(서브 기기) 연결
                String wrong = http("POST", base + "/api/pair", "{\"code\":\"000000\",\"role\":\"kitchen\"}", null);
                check(wrong != null && wrong.startsWith("ERR 400"), "pair needs code");
                String code = new JSONObject(http("POST", base + "/api/admin/devices/code", "{}", key)).getString("code");
                JSONObject kit = new JSONObject(http("POST", base + "/api/pair", new JSONObject().put("code", code).put("name", "주방").put("role", "kitchen").toString(), null));
                String reuse = http("POST", base + "/api/pair", new JSONObject().put("code", code).put("role", "counter").toString(), null);
                String code2 = new JSONObject(http("POST", base + "/api/admin/devices/code", "{}", key)).getString("code");
                JSONObject cnt = new JSONObject(http("POST", base + "/api/pair", new JSONObject().put("code", code2).put("name", "계산대 2").put("role", "counter").toString(), null));
                String kt = kit.getString("token"), ct = cnt.getString("token");
                JSONObject kv = new JSONObject(http("GET", base + "/api/admin", null, kt));
                check("kitchen".equals(kv.getJSONObject("me").getString("role")) && kv.getJSONArray("orders").length() == new JSONObject(http("GET", base + "/api/admin", null, key)).getJSONArray("orders").length() && reuse.startsWith("ERR 400"), "kitchen sees same orders");
                String o5 = null;
                for (int i = 0; i < kv.getJSONArray("orders").length(); i++) if (kv.getJSONArray("orders").getJSONObject(i).getInt("table") == 5) o5 = kv.getJSONArray("orders").getJSONObject(i).getString("id");
                String ks = http("POST", base + "/api/admin/status", new JSONObject().put("id", o5).put("status", "cooking").toString(), kt);
                String km = http("POST", base + "/api/admin/menu", "{\"categories\":[],\"items\":[]}", kt);
                String kc = http("POST", base + "/api/admin/clear", "{\"table\":5}", kt);
                String kr = http("POST", base + "/api/admin/reset", "{}", kt);
                String kd = http("POST", base + "/api/admin/call-done", "{\"id\":\"x\"}", kt);
                check(ks.startsWith("ERR 403") && km.startsWith("ERR 403") && kc.startsWith("ERR 403") && kr.startsWith("ERR 403") && kd.startsWith("ERR 403"), "kitchen view only");
                String cc = http("POST", base + "/api/admin/clear", "{\"table\":1}", ct);
                String cs = http("POST", base + "/api/admin/settings", "{\"shop\":\"x\"}", ct);
                String cst = http("POST", base + "/api/admin/status", new JSONObject().put("id", o5).put("status", "done").toString(), ct);
                check(cc.startsWith("ERR 403") && cs.startsWith("ERR 403") && cst.startsWith("ERR 403") && new JSONObject(http("GET", base + "/api/admin", null, ct)).getJSONArray("orders").length() > 0, "counter2 view only");
                JSONArray devs = new JSONObject(http("GET", base + "/api/admin/devices", null, key)).getJSONArray("devices");
                check(devs.length() >= 2 && !devs.toString().contains(kt), "device list hides tokens");
                for (int i = 0; i < devs.length(); i++) if ("계산대 2".equals(devs.getJSONObject(i).optString("name")))
                    http("POST", base + "/api/admin/devices/remove", new JSONObject().put("id", devs.getJSONObject(i).getString("id")).toString(), key);
                String gone = http("GET", base + "/api/admin", null, ct);
                check(gone != null && gone.startsWith("ERR 403"), "removed device blocked");

                // 장부: 관리자 비밀번호 없이는 못 봄 → 정하기 → 메인 · 서브 모두 비밀번호로 열림, 틀리면 막힘
                String noOwn = http("GET", base + "/api/admin/sales", null, key);
                check(noOwn != null && noOwn.startsWith("ERR 401") && !new JSONObject(http("GET", base + "/api/admin", null, key)).getBoolean("ownerSet"), "books need owner pw " + (noOwn == null ? "null" : noOwn.substring(0, Math.min(40, noOwn.length()))));
                String subSet = http("POST", base + "/api/admin/owner", new JSONObject().put("pw", "4321").toString(), kt);
                JSONObject ownSet = new JSONObject(http("POST", base + "/api/admin/owner", new JSONObject().put("pw", "4321").toString(), key));
                String own = ownSet.getString("owner");
                String rcode = ownSet.optString("code"); // 처음 정할 때 복구 코드(한 번만)
                String badLogin = http("POST", base + "/api/owner/login", new JSONObject().put("pw", "1111").toString(), null);
                String subOwn = new JSONObject(http("POST", base + "/api/owner/login", new JSONObject().put("pw", "4321").toString(), null)).getString("owner");
                String changeBad = http("POST", base + "/api/admin/owner", new JSONObject().put("old", "0000").put("pw", "5678").toString(), key);
                check(subSet != null && subSet.startsWith("ERR 403") && badLogin != null && badLogin.startsWith("ERR 400") && changeBad != null && changeBad.startsWith("ERR 400")
                        && !http("GET", base + "/api/admin", null, key).contains("\"owner\":{") && !own.isEmpty() && !subOwn.isEmpty(), "owner pw set · login · sub cannot set");
                // 매입 넣기(서브 기기 · 관리자 비밀번호) → 장부의 이윤 = 매출 − 매입
                String td = Store.today();
                String pAdd = http("POST", base + "/api/admin/purchase", new JSONObject().put("day", td).put("cat", "재료").put("item", "원두 1kg").put("amount", 12000).put("vendor", "○○상회").toString(), kt, subOwn);
                String pid = new JSONObject(pAdd).getJSONObject("purchase").getString("id");
                http("POST", base + "/api/admin/purchase", new JSONObject().put("day", td).put("cat", "포장재").put("item", "컵").put("amount", 3000).toString(), key, own);
                String pNo = http("POST", base + "/api/admin/purchase", new JSONObject().put("day", td).put("item", "x").put("amount", 1).toString(), kt);
                JSONObject bk = new JSONObject(http("GET", base + "/api/admin/books", null, kt, subOwn));
                JSONObject bt = null;
                for (int i = 0; i < bk.getJSONArray("days").length(); i++) if (td.equals(bk.getJSONArray("days").getJSONObject(i).getString("day"))) bt = bk.getJSONArray("days").getJSONObject(i);
                check(pNo != null && pNo.startsWith("ERR 401") && bk.getLong("purchases") == 15000 && bk.getLong("profit") == bk.getLong("sales") - 15000 && bt != null && bt.getLong("purchases") == 15000
                        && bk.getJSONObject("cats").getLong("재료") == 12000 && bk.getJSONArray("list").length() == 2, "books profit " + bk.getLong("sales") + "-" + bk.getLong("purchases") + "=" + bk.getLong("profit"));
                http("POST", base + "/api/admin/purchase", new JSONObject().put("id", pid).put("day", td).put("cat", "재료").put("item", "원두 2kg").put("amount", 20000).toString(), key, own);
                http("POST", base + "/api/admin/purchase/delete", new JSONObject().put("id", pid).toString(), key, own);
                JSONObject bk2 = new JSONObject(http("GET", base + "/api/admin/books", null, key, own));
                check(bk2.getLong("purchases") == 3000 && !new JSONObject(http("GET", base + "/api/admin", null, key)).has("purchases"), "purchase edit · delete");
                // 비밀번호를 바꾸면 예전 열쇠는 막힘
                String own2 = new JSONObject(http("POST", base + "/api/admin/owner", new JSONObject().put("old", "4321").put("pw", "246810").toString(), key)).getString("owner");
                String oldTok = http("GET", base + "/api/admin/books", null, kt, subOwn);
                check(oldTok != null && oldTok.startsWith("ERR 401") && http("GET", base + "/api/admin/books", null, key, own2).contains("\"ok\":true"), "owner pw change revokes");

                // 매출: 오늘 · 이달 합계가 주문판과 같은지(관리자 비밀번호로)
                JSONObject sa = new JSONObject(http("GET", base + "/api/admin/sales", null, key, own2));
                JSONObject adm = new JSONObject(http("GET", base + "/api/admin", null, key));
                long hs = 0;
                for (int i = 0; i < 24; i++) hs += sa.getJSONObject("daySummary").getJSONArray("hours").getLong(i);
                check(sa.getJSONObject("daySummary").getLong("total") == adm.getLong("todaySales") && sa.getLong("monthTotal") >= adm.getLong("todaySales") && hs == adm.getLong("todaySales")
                        && sa.getJSONArray("days").length() >= 28, "sales today " + sa.getJSONObject("daySummary").getLong("total") + " month " + sa.getLong("monthTotal"));
                // 비밀번호를 잊었을 때: 복구 코드(서브 기기에서도) → 새 비밀번호, 쓴 코드는 버려짐 · 틀린 코드 · 화면 잠금 허가 없이 다시 정하기는 막힘
                String rcBad = http("POST", base + "/api/admin/owner/recover", new JSONObject().put("code", "ZZZZ-ZZZZ").put("pw", "9999").toString(), kt);
                String rcOk = http("POST", base + "/api/admin/owner/recover", new JSONObject().put("code", rcode.toLowerCase(java.util.Locale.ROOT)).put("pw", "13579").toString(), kt);
                String rcAgain = http("POST", base + "/api/admin/owner/recover", new JSONObject().put("code", rcode).put("pw", "24680").toString(), kt);
                String rsNo = http("POST", base + "/api/admin/owner/reset", new JSONObject().put("grant", "x").put("pw", "11223").toString(), key);
                String rsSub = http("POST", base + "/api/admin/owner/reset", new JSONObject().put("grant", OrderServer.newResetGrant()).put("pw", "11223").toString(), kt);
                String rsMain = http("POST", base + "/api/admin/owner/reset", new JSONObject().put("grant", OrderServer.newResetGrant()).put("pw", "11223").toString(), key);
                String nl = http("POST", base + "/api/owner/login", new JSONObject().put("pw", "11223").toString(), null);
                boolean newLogin = nl != null && nl.contains("\"owner\"");
                check(rcode.matches("[2-9A-Z]{4}-[2-9A-Z]{4}") && rcBad != null && rcBad.startsWith("ERR 400") && rcOk != null && rcOk.contains("\"owner\"") && rcOk.contains("\"code\"")
                        && rcAgain != null && rcAgain.startsWith("ERR 400") && rsNo != null && rsNo.startsWith("ERR 400") && rsSub != null && rsSub.startsWith("ERR 403")
                        && rsMain != null && rsMain.contains("\"owner\"") && newLogin, "owner pw recover · reset " + rcode.length());
                String subSales = http("GET", base + "/api/admin/sales", null, kt);
                check(subSales != null && subSales.startsWith("ERR 401"), "sales need owner pw on sub too");
                // 날이 바뀌면 지난 주문이 지워져도 매출 기록은 남는지(따로 만든 가게 파일로)
                File sd = new File(getCacheDir(), "salestest");
                sd.mkdirs();
                String yday = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.KOREA).format(new java.util.Date(System.currentTimeMillis() - 24L * 3600 * 1000));
                JSONObject old = new JSONObject().put("settings", new JSONObject().put("shop", "t").put("tables", 8))
                        .put("categories", new JSONArray()).put("items", new JSONArray().put(new JSONObject().put("id", "a").put("cat", "c").put("name", "아메리카노").put("price", 4500)))
                        .put("orders", new JSONArray().put(new JSONObject().put("id", "o1").put("no", 1).put("table", 1).put("total", 9000).put("status", "done").put("paid", true)
                                .put("time", System.currentTimeMillis() - 24L * 3600 * 1000).put("day", yday)
                                .put("items", new JSONArray().put(new JSONObject().put("name", "아메리카노").put("price", 4500).put("qty", 2)))))
                        .put("calls", new JSONArray()).put("seq", new JSONObject().put("day", yday).put("no", 1));
                java.nio.file.Files.write(new File(sd, "state.json").toPath(), old.toString().getBytes(StandardCharsets.UTF_8));
                Store ts = new Store(sd);
                ts.placeOrder(new JSONObject().put("table", 2).put("items", new JSONArray().put(new JSONObject().put("id", "a").put("qty", 1))));
                JSONObject ys = ts.sales(yday.substring(0, 7), yday);
                boolean ydGone = true;
                JSONArray tos = ts.adminView().getJSONArray("orders");
                for (int i = 0; i < tos.length(); i++) if (yday.equals(tos.getJSONObject(i).optString("day"))) ydGone = false;
                check(ydGone && ys.getJSONObject("daySummary").getLong("total") == 9000 && ys.getJSONObject("daySummary").getJSONObject("items").getJSONObject("아메리카노").getInt("qty") == 2
                        && !ts.adminView().has("sales"), "sales kept after day change");

                // QR 결제: 결제 수단 등록 → 손님 화면에 보임 → 「보냈어요」 → 카운터 확인 → 결제 완료로 끝
                String badPay = http("POST", base + "/api/admin/settings", "{\"pay\":[{\"type\":\"kakao\",\"link\":\"javascript:alert(1)\"}]}", key);
                http("POST", base + "/api/admin/settings", new JSONObject().put("pay", new JSONArray()
                        .put(new JSONObject().put("type", "kakao").put("name", "카카오페이").put("link", "https://qr.kakaopay.com/Ej7test000").put("holder", "덜누름"))
                        .put(new JSONObject().put("type", "bank").put("bank", "국민은행").put("account", "123-45-6789").put("holder", "덜누름").put("on", true))
                        .put(new JSONObject().put("type", "toss").put("link", "https://toss.me/test").put("on", false))).toString(), key);
                JSONObject t3 = new JSONObject(http("GET", base + "/api/state?table=3", null, null));
                long due3 = 0;
                for (int i = 0; i < t3.getJSONArray("orders").length(); i++) due3 += t3.getJSONArray("orders").getJSONObject(i).getLong("total");
                check(badPay != null && badPay.startsWith("ERR 400") && t3.getJSONArray("pay").length() == 2 && t3.optBoolean("payCounter") && !t3.has("payReq"), "pay methods shown to table");
                String pr = http("POST", base + "/api/pay", "{\"table\":3,\"method\":\"카카오페이\"}", null);
                JSONObject t3b = new JSONObject(http("GET", base + "/api/state?table=3", null, null));
                JSONObject adp = new JSONObject(http("GET", base + "/api/admin", null, key));
                boolean payCall = false;
                for (int i = 0; i < adp.getJSONArray("calls").length(); i++) if (adp.getJSONArray("calls").getJSONObject(i).optBoolean("pay") && adp.getJSONArray("calls").getJSONObject(i).getInt("table") == 3) payCall = true;
                check(pr != null && !pr.startsWith("ERR") && t3b.getJSONObject("payReq").getLong("amount") == due3 && due3 > 0 && payCall && adp.getJSONObject("payReq").has("3"), "pay request reaches counter " + due3);
                String emptyPay = http("POST", base + "/api/pay", "{\"table\":8}", null);
                http("POST", base + "/api/admin/clear", "{\"table\":3}", key);
                JSONObject t3c = new JSONObject(http("GET", base + "/api/state?table=3", null, null));
                check(emptyPay.startsWith("ERR 400") && !t3c.has("payReq") && t3c.getJSONArray("orders").length() == 0, "pay done clears table");
                // 계산하기: 결제 방식 기록(나눠 내기 · 할인 · 현금영수증 · 받은 돈) → 결제 기록 · 결제 방식별 합계 · 할인은 매출에서 빠짐
                long beforeSales = new JSONObject(http("GET", base + "/api/admin", null, key)).getLong("todaySales");
                http("POST", base + "/api/order", "{\"table\":6,\"items\":[{\"id\":\"americano\",\"qty\":2},{\"id\":\"cake\",\"qty\":1}]}", null);
                http("POST", base + "/api/order", "{\"table\":6,\"items\":[{\"id\":\"americano\",\"qty\":1}]}", null);
                String wrongSum = http("POST", base + "/api/admin/clear", new JSONObject().put("table", 6).put("pay", new JSONObject().put("discount", 1000)
                        .put("parts", new JSONArray().put(new JSONObject().put("m", "card").put("amount", 5000)))).toString(), key);
                JSONObject still6 = new JSONObject(http("GET", base + "/api/state?table=6", null, null));
                String co = http("POST", base + "/api/admin/clear", new JSONObject().put("table", 6).put("pay", new JSONObject().put("discount", 1000)
                        .put("parts", new JSONArray().put(new JSONObject().put("m", "card").put("amount", 12000)).put(new JSONObject().put("m", "cash").put("amount", 7000)))
                        .put("inst", 3).put("received", 10000).put("cashReceipt", new JSONObject().put("kind", "income").put("no", "010-1234-5678")).put("memo", "단체").put("car", "12가3456")).toString(), key);
                JSONObject payRec = new JSONObject(co).getJSONObject("payment");
                JSONObject afterAd = new JSONObject(http("GET", base + "/api/admin", null, key));
                JSONObject plist = new JSONObject(http("GET", base + "/api/admin/payments", null, key));
                int qty6 = 0;
                for (int i = 0; i < payRec.getJSONArray("items").length(); i++) qty6 += payRec.getJSONArray("items").getJSONObject(i).getInt("qty");
                check(wrongSum != null && wrongSum.startsWith("ERR 400") && still6.getJSONArray("orders").length() == 2
                        && payRec.getLong("total") == 20000 && payRec.getLong("paid") == 19000 && payRec.getLong("change") == 3000 && payRec.getInt("inst") == 3 && qty6 == 4 && payRec.getJSONArray("items").length() == 2
                        && "income".equals(payRec.getJSONObject("cashReceipt").getString("kind")) && payRec.getJSONArray("orders").length() == 2
                        && afterAd.getLong("todaySales") == beforeSales + 19000 && !afterAd.has("payments")
                        && plist.getJSONObject("methods").getLong("카드") == 12000 && plist.getJSONObject("methods").getLong("현금") == 7000, "checkout split · discount · change " + payRec.getLong("paid"));
                // 외상: 이름 없으면 막힘 → 외상 장부 → 받음 처리 · 서브 기기는 결제 기록을 못 봄
                http("POST", base + "/api/order", "{\"table\":7,\"items\":[{\"id\":\"cake\",\"qty\":2}]}", null);
                String noName = http("POST", base + "/api/admin/clear", new JSONObject().put("table", 7).put("pay", new JSONObject().put("parts", new JSONArray().put(new JSONObject().put("m", "credit").put("amount", 13000)))).toString(), key);
                String cr = http("POST", base + "/api/admin/clear", new JSONObject().put("table", 7).put("pay", new JSONObject().put("parts", new JSONArray().put(new JSONObject().put("m", "credit").put("amount", 13000)))
                        .put("credit", new JSONObject().put("name", "김단골").put("phone", "010-2222-3333"))).toString(), key);
                String crId = new JSONObject(cr).getJSONObject("payment").getString("id");
                JSONObject ad7 = new JSONObject(http("GET", base + "/api/admin", null, key));
                String subPay = http("GET", base + "/api/admin/payments", null, kt);
                String settle = http("POST", base + "/api/admin/credit/settle", new JSONObject().put("id", crId).put("m", "transfer").toString(), key);
                String settle2 = http("POST", base + "/api/admin/credit/settle", new JSONObject().put("id", crId).put("m", "cash").toString(), key);
                JSONObject pl2 = new JSONObject(http("GET", base + "/api/admin/payments", null, key));
                check(noName != null && noName.startsWith("ERR 400") && ad7.getLong("creditSum") == 13000 && ad7.getInt("creditCount") == 1 && subPay != null && subPay.startsWith("ERR 403")
                        && settle != null && settle.contains("계좌이체") && settle2 != null && settle2.startsWith("ERR 400") && pl2.getLong("creditSum") == 0 && pl2.getJSONArray("list").length() == 2, "credit book · settle");
                // 웨이팅: 꺼져 있으면 막힘 → 켜고 접수 2팀(번호 · 없이) → 입구 화면엔 번호 순서만(전화번호 없음) · 카운터엔 뒷자리만 → 부르기 · 입장하면 번호 지움
                String wq0 = http("POST", base + "/api/admin/wait/add", "{\"people\":2}", key);
                http("POST", base + "/api/admin/settings", "{\"waitOn\":true,\"pointOn\":true,\"pointRate\":5}", key);
                JSONObject wq1 = new JSONObject(http("POST", base + "/api/admin/wait/add", "{\"people\":2,\"phone\":\"010-1234-5678\",\"agree\":true}", key)).getJSONObject("waiting");
                JSONObject wq2 = new JSONObject(http("POST", base + "/api/admin/wait/add", "{\"people\":4}", key)).getJSONObject("waiting");
                String wqDup = http("POST", base + "/api/admin/wait/add", "{\"people\":1,\"phone\":\"01012345678\",\"agree\":true}", key);
                String wqBoardS = http("GET", base + "/api/wait", null, null);
                JSONObject wqBoard = new JSONObject(wqBoardS);
                String wqAdmS = http("GET", base + "/api/admin", null, key);
                String wqSubTel = http("POST", base + "/api/admin/wait/tel", new JSONObject().put("id", wq1.getString("id")).toString(), kt);
                String wqSubAdd = http("POST", base + "/api/admin/wait/add", "{\"people\":2}", kt); // 보조 계산대는 웨이팅 처리 못 함
                http("POST", base + "/api/admin/wait/set", new JSONObject().put("id", wq1.getString("id")).put("status", "called").toString(), key);
                JSONObject wqB2 = new JSONObject(http("GET", base + "/api/wait", null, null));
                String wqTel = new JSONObject(http("POST", base + "/api/admin/wait/tel", new JSONObject().put("id", wq1.getString("id")).toString(), key)).optString("phone");
                http("POST", base + "/api/admin/wait/set", new JSONObject().put("id", wq1.getString("id")).put("status", "seated").toString(), key);
                String wqTel2 = new JSONObject(http("POST", base + "/api/admin/wait/tel", new JSONObject().put("id", wq1.getString("id")).toString(), key)).optString("phone");
                String wqUnlock = http("POST", base + "/api/admin/wait/unlock", "{\"pin\":\"0000\"}", key);
                String wqUnlockBad = http("POST", base + "/api/admin/wait/unlock", "{\"pin\":\"9999\"}", key);
                check(wq0 != null && wq0.startsWith("ERR 400") && wq1.getInt("no") == 1 && wq1.getInt("ahead") == 0 && wq2.getInt("no") == 2 && wq2.getInt("ahead") == 1
                        && wqDup != null && wqDup.startsWith("ERR 400") && wqBoard.getInt("teams") == 2 && wqBoard.getJSONArray("queue").length() == 2 && !wqBoardS.contains("5678")
                        && wqAdmS.contains("\"tail\":\"5678\"") && !wqAdmS.contains("01012345678") && wqSubTel != null && wqSubTel.startsWith("ERR 403") && wqSubAdd != null && wqSubAdd.startsWith("ERR 403")
                        && wqB2.getJSONArray("called").length() == 1 && wqB2.getJSONArray("called").getJSONObject(0).getInt("no") == 1 && wqB2.getInt("teams") == 1
                        && "01012345678".equals(wqTel) && wqTel2.isEmpty() && wqUnlock != null && wqUnlock.contains("\"ok\":true") && wqUnlockBad != null && wqUnlockBad.startsWith("ERR 400"), "waiting add · board · call · seat · privacy");
                // 마일리지: 처음 손님은 동의 없으면 막힘 → 동의하고 적립(5%) → 다음에 쓰고 남은 금액에서 다시 적립 · 모자라면 막힘 · 보조 계산대는 못 봄 · 지우면 사라짐
                http("POST", base + "/api/order", "{\"table\":8,\"items\":[{\"id\":\"cake\",\"qty\":2}]}", null);
                JSONObject ptCash = new JSONObject().put("parts", new JSONArray().put(new JSONObject().put("m", "card").put("amount", 13000)));
                String ptNoAgree = http("POST", base + "/api/admin/clear", new JSONObject().put("table", 8).put("pay", new JSONObject(ptCash.toString()).put("point", new JSONObject().put("phone", "010-9876-5432"))).toString(), key);
                JSONObject ptRec1 = new JSONObject(http("POST", base + "/api/admin/clear", new JSONObject().put("table", 8).put("pay", new JSONObject(ptCash.toString()).put("point", new JSONObject().put("phone", "010-9876-5432").put("agree", true))).toString(), key)).getJSONObject("payment");
                http("POST", base + "/api/order", "{\"table\":8,\"items\":[{\"id\":\"cake\",\"qty\":2}]}", null);
                String ptTooMuch = http("POST", base + "/api/admin/clear", new JSONObject().put("table", 8).put("pay", new JSONObject().put("parts", new JSONArray().put(new JSONObject().put("m", "card").put("amount", 12000)))
                        .put("point", new JSONObject().put("phone", "01098765432").put("use", 1000))).toString(), key);
                JSONObject ptRec2 = new JSONObject(http("POST", base + "/api/admin/clear", new JSONObject().put("table", 8).put("pay", new JSONObject().put("parts", new JSONArray().put(new JSONObject().put("m", "card").put("amount", 12850)))
                        .put("point", new JSONObject().put("phone", "01098765432").put("use", 150))).toString(), key)).getJSONObject("payment");
                JSONObject ptLook = new JSONObject(http("GET", base + "/api/admin/member?phone=010-9876-5432", null, key));
                String ptSub = http("GET", base + "/api/admin/members", null, kt);
                String ptAdmS = http("GET", base + "/api/admin", null, key);
                JSONObject ptList = new JSONObject(http("GET", base + "/api/admin/members?q=5432", null, key));
                http("POST", base + "/api/admin/member/delete", new JSONObject().put("id", ptLook.getString("id")).toString(), key);
                JSONObject ptGone = new JSONObject(http("GET", base + "/api/admin/member?phone=01098765432", null, key));
                // 1회: 13,000원의 5% = 650P · 2회: 650P 중 150P 사용 → 12,850원의 5% = 642P → 650 - 150 + 642 = 1,142P
                check(ptNoAgree != null && ptNoAgree.startsWith("ERR 400") && ptRec1.getJSONObject("point").getLong("earn") == 650 && ptTooMuch != null && ptTooMuch.startsWith("ERR 400")
                        && ptRec2.getLong("paid") == 12850 && ptRec2.getJSONObject("point").getLong("use") == 150 && ptRec2.getJSONObject("point").getLong("earn") == 642
                        && ptLook.getLong("points") == 1142 && ptLook.getInt("visits") == 2 && ptSub != null && ptSub.startsWith("ERR 403") && !ptAdmS.contains("9876")
                        && ptList.getJSONArray("list").length() == 1 && !ptGone.getBoolean("found"), "mileage earn · use · privacy · delete " + ptLook.optLong("points"));
                // 0.8.5: 마일리지 적립 전용 화면(point) — 메인이 결제를 띄우면 적립 태블릿이 번호를 받아 적립 · 번호는 가려서만 · 다른 일은 못 함
                // 0.8.6: 메인이 「기기 추가」에서 고른 쓰임이 먼저(서브 기기가 기본값 주방으로 보내도 적립 화면으로)
                String pcode = new JSONObject(http("POST", base + "/api/admin/devices/code", "{\"role\":\"point\"}", key)).getString("code");
                JSONObject pPair = new JSONObject(http("POST", base + "/api/pair", new JSONObject().put("code", pcode).put("role", "kitchen").toString(), null));
                String pk = pPair.getString("token");
                check("point".equals(pPair.getString("role")) && "point".equals(new JSONObject(http("GET", base + "/api/admin", null, pk)).getJSONObject("me").getString("role")), "device role chosen on main wins");
                http("POST", base + "/api/order", "{\"table\":8,\"items\":[{\"id\":\"cake\",\"qty\":2}]}", null);
                String pPay = new JSONObject(http("POST", base + "/api/admin/clear", new JSONObject().put("table", 8).put("pay", new JSONObject(ptCash.toString())).toString(), key)).getJSONObject("payment").getString("id");
                String pReqSub = http("POST", base + "/api/admin/point/request", new JSONObject().put("pay", pPay).toString(), pk);
                JSONObject pReq = new JSONObject(http("POST", base + "/api/admin/point/request", new JSONObject().put("pay", pPay).toString(), key));
                JSONObject pPend = new JSONObject(http("GET", base + "/api/admin/point/pending", null, pk));
                String pNoAg = http("POST", base + "/api/admin/point/claim", new JSONObject().put("id", pReq.getString("id")).put("phone", "010-2222-3333").toString(), pk);
                JSONObject pOk = new JSONObject(http("POST", base + "/api/admin/point/claim", new JSONObject().put("id", pReq.getString("id")).put("phone", "010-2222-3333").put("agree", true).toString(), pk));
                String pTwice = http("POST", base + "/api/admin/point/request", new JSONObject().put("pay", pPay).toString(), key);
                String pMem = http("GET", base + "/api/admin/members", null, pk);
                String pSet = http("POST", base + "/api/admin/settings", "{\"shop\":\"x\"}", pk);
                String pUnl = http("POST", base + "/api/admin/wait/unlock", "{\"pin\":\"0000\"}", pk);
                JSONObject pLook = new JSONObject(http("GET", base + "/api/admin/member?phone=01022223333", null, key));
                check(pReqSub != null && pReqSub.startsWith("ERR 403") && pReq.getLong("earn") == 650 && "wait".equals(pPend.getJSONObject("req").getString("state"))
                        && !pPend.toString().contains("2222") && pNoAg != null && pNoAg.startsWith("ERR 400") && pOk.getLong("earn") == 650 && pOk.getLong("balance") == 650
                        && !pOk.toString().contains("22223333") && pTwice != null && pTwice.startsWith("ERR 400") && pMem != null && pMem.startsWith("ERR 403")
                        && pSet != null && pSet.startsWith("ERR 403") && pUnl != null && pUnl.contains("\"ok\":true") && pLook.getLong("points") == 650, "point tablet earn · privacy · view only");
                // 0.8.6: 연결된 기기 쓰임 바꾸기(메인만)
                String pdid = null;
                JSONArray pds = new JSONObject(http("GET", base + "/api/admin/devices", null, key)).getJSONArray("devices");
                for (int i = 0; i < pds.length(); i++) if ("point".equals(pds.getJSONObject(i).optString("role"))) pdid = pds.getJSONObject(i).getString("id");
                String roleSub = http("POST", base + "/api/admin/devices/role", new JSONObject().put("id", pdid).put("role", "kitchen").toString(), pk);
                http("POST", base + "/api/admin/devices/role", new JSONObject().put("id", pdid).put("role", "counter").toString(), key);
                String roleNow = new JSONObject(http("GET", base + "/api/admin", null, pk)).getJSONObject("me").getString("role");
                http("POST", base + "/api/admin/devices/role", new JSONObject().put("id", pdid).put("role", "point").toString(), key);
                check(pdid != null && roleSub != null && roleSub.startsWith("ERR 403") && "counter".equals(roleNow), "change device role on main");
                // 0.8.5: 백업 zip 만들기 → 되살리기(같은 내용) · 엉뚱한 파일은 막고 지금 상태 그대로
                Store live = OrderService.store(this);
                int itemsBefore = new JSONObject(live.snapshot()).getJSONArray("items").length();
                ByteArrayOutputStream bz = new ByteArrayOutputStream();
                Backup.write(this, bz);
                Backup.read(this, new java.io.ByteArrayInputStream(bz.toByteArray()));
                boolean badBlocked = false;
                try { Backup.read(this, new java.io.ByteArrayInputStream("{\"x\":1}".getBytes(StandardCharsets.UTF_8))); } catch (IllegalArgumentException e) { badBlocked = true; }
                JSONObject afterRestore = new JSONObject(live.snapshot());
                check(bz.size() > 200 && afterRestore.getJSONArray("items").length() == itemsBefore && itemsBefore > 0 && badBlocked
                        && afterRestore.getJSONArray("members").length() >= 1 && new JSONObject(http("GET", base + "/api/admin/member?phone=01022223333", null, key)).getLong("points") == 650, "backup zip · restore · bad file blocked");
                // 장부의 결제 방식별 · 할인(계산하기 할인 1,000원 + 위 마일리지 사용 150P도 할인으로 남음)
                JSONObject sa2 = new JSONObject(http("GET", base + "/api/admin/sales", null, key, new JSONObject(http("POST", base + "/api/owner/login", "{\"pw\":\"11223\"}", null)).getString("owner")));
                check(sa2.getJSONObject("dayMethods").getLong("외상") == 13000 && sa2.getJSONObject("daySummary").getLong("discount") == 1000 + 150
                        && sa2.getJSONObject("daySummary").getLong("total") == new JSONObject(http("GET", base + "/api/admin", null, key)).getLong("todaySales"), "sales by method · discount");
                http("POST", base + "/api/admin/settings", "{\"parkHours\":1.5,\"parkNote\":\"지하 1층\",\"bizNo\":\"123-45-67890 x\"}", key);
                JSONObject ps = new JSONObject(http("GET", base + "/api/admin", null, key)).getJSONObject("settings");
                check(ps.getDouble("parkHours") == 1.5 && "지하 1층".equals(ps.getString("parkNote")) && "123-45-67890".equals(ps.getString("bizNo")), "parking · receipt settings");
                HttpURLConnection ql = (HttpURLConnection) new URL(base + "/lib/qrcode.js").openConnection();
                check(ql.getResponseCode() == 200 && ql.getContentLength() > 20000, "qr library served");

                // 알림벨: 기본 소리 · 내 소리 올리기
                HttpURLConnection sw = (HttpURLConnection) new URL(base + "/snd/chime.wav").openConnection();
                check(sw.getResponseCode() == 200 && "audio/wav".equals(sw.getContentType()) && sw.getContentLength() > 10000, "bell sound served");
                byte[] fake = new byte[4000];
                fake[0] = 'R'; fake[1] = 'I'; fake[2] = 'F'; fake[3] = 'F';
                HttpURLConnection up2 = (HttpURLConnection) new URL(base + "/api/admin/sound").openConnection();
                up2.setDoOutput(true); up2.setRequestMethod("POST"); up2.setRequestProperty("X-Key", key); up2.setRequestProperty("X-Ext", "wav");
                try (OutputStream o = up2.getOutputStream()) { o.write(fake); }
                String sf = new JSONObject(new String(OrderServer.readAll(up2.getInputStream()), StandardCharsets.UTF_8)).getString("file");
                http("POST", base + "/api/admin/settings", new JSONObject().put("bell", "custom").put("bellCustom", sf).put("bellRepeat", 3).toString(), key);
                JSONObject bs = new JSONObject(http("GET", base + "/api/admin", null, kt)).getJSONObject("settings");
                HttpURLConnection sg = (HttpURLConnection) new URL(base + sf).openConnection();
                check("custom".equals(bs.optString("bell")) && sf.equals(bs.optString("bellCustom")) && bs.optInt("bellRepeat") == 3 && sg.getResponseCode() == 200, "custom bell saved and shared");
                String badSnd = http("POST", base + "/api/admin/sound", "{}", kt);
                check(badSnd != null && badSnd.startsWith("ERR 403"), "only main uploads bell");
                http("POST", base + "/api/admin/settings", "{\"bell\":\"dingdong\",\"bellRepeat\":2}", key);
                kitchenToken = kt;

                // 와이파이 찾기(에뮬레이터에서는 안 될 수 있어 기록만)
                final String[] found = {null};
                ui.post(() -> {
                    try {
                        NsdManager m = (NsdManager) getSystemService(NSD_SERVICE);
                        m.discoverServices(OrderService.NSD_TYPE, NsdManager.PROTOCOL_DNS_SD, new NsdManager.DiscoveryListener() {
                            @Override public void onStartDiscoveryFailed(String t, int e) { found[0] = "start-failed " + e; }
                            @Override public void onStopDiscoveryFailed(String t, int e) { }
                            @Override public void onDiscoveryStarted(String t) { }
                            @Override public void onDiscoveryStopped(String t) { }
                            @Override public void onServiceFound(NsdServiceInfo s) { found[0] = "found " + s.getServiceName(); }
                            @Override public void onServiceLost(NsdServiceInfo s) { }
                        });
                    } catch (Exception e) { found[0] = "error " + e; }
                });
                for (int i = 0; i < 40 && found[0] == null; i++) Thread.sleep(250);
                st("INFO nsd " + found[0]);

                // 화면 기록: 카운터 화면 → (스크립트가 찍음) → 테이블 화면
                load(base + "/admin.html");
                Thread.sleep(5000);
                probe("admin", "JSON.stringify({url:location.href,key:(typeof KEY=='string'?KEY.length:-1),rev:(typeof REV=='number'?REV:-1),loaded:!!(typeof D!='undefined'&&D)&&document.querySelectorAll('.od').length>0,orders:document.querySelectorAll('.od').length,qr:typeof qrcode,errs:(window.__errs||[]).slice(0,5)})");
                Thread.sleep(1000);
                st("SHOT admin");
                Thread.sleep(7000);
                // 계산하기 화면(따로 열리는 화면): 테이블 탭 → 계산하기
                http("POST", base + "/api/order", "{\"table\":2,\"items\":[{\"id\":\"latte\",\"qty\":2},{\"id\":\"croffle\",\"qty\":1}],\"note\":\"포장\"}", null);
                Thread.sleep(2500);
                js("go('tables');setTimeout(function(){openCheckout(2)},800)");
                Thread.sleep(2500);
                probe("checkout", "JSON.stringify({loaded:!!document.querySelector('.co .co-ln')&&!!document.getElementById('coPay')&&document.querySelectorAll('#coM [data-m]').length===7,errs:(window.__errs||[]).slice(0,3)})");
                Thread.sleep(1000);
                st("SHOT checkout");
                Thread.sleep(6000);
                js("closeCheckout()");
                load(base + "/table.html?t=3");
                Thread.sleep(5000);
                probe("table", "JSON.stringify({loaded:document.querySelectorAll('.card').length>0})");
                Thread.sleep(1000);
                st("SHOT table");
                Thread.sleep(7000);
                js("document.querySelector('[data-add=americano]') && document.querySelector('[data-add=americano]').click();" +
                   "document.querySelector('[data-add=cake]') && document.querySelector('[data-add=cake]').click();");
                Thread.sleep(3000);
                probe("cart", "JSON.stringify({loaded:document.getElementById('barCnt').textContent==='2'})");
                Thread.sleep(1000);
                st("SHOT cart");
                Thread.sleep(7000);
                // 스킨 바꾸기: 저장되고(다시 읽어도 그대로) 손님 화면에 바로 적용되는지
                for (String sk : new String[]{"cafe", "korean"}) {
                    http("POST", base + "/api/admin/settings", "{\"skin\":\"" + sk + "\"}", key);
                    Thread.sleep(2500);
                    probe("skin-" + sk, "JSON.stringify({loaded:document.documentElement.getAttribute('data-skin')==='" + sk + "'})");
                    Thread.sleep(1000);
                    st("SHOT " + sk);
                    Thread.sleep(7000);
                }
                check("korean".equals(new Store(getFilesDir()).tableView(0).optString("skin")), "skin saved to file");
                check(new Store(getFilesDir()).tableView(0).getJSONArray("items").length() >= 5, "menu kept after skin change");
                js("document.querySelector('.card[data-id=americano] .nm') && document.querySelector('.card[data-id=americano] .nm').click();");
                Thread.sleep(2500);
                probe("detail", "JSON.stringify({loaded:!!document.querySelector('.box.detail')})");
                Thread.sleep(1000);
                st("SHOT detail");
                Thread.sleep(7000);
                http("POST", base + "/api/admin/settings", "{\"skin\":\"premium\"}", key);
                String lan2 = lanIp();
                if (!lan2.isEmpty() && !kitchenToken.isEmpty()) { // 주방 화면(LAN 주소로 열어 사장님 열쇠 대신 주방 열쇠를 씀)
                    load("http://" + lan2 + ":" + OrderServer.PORT + "/admin.html#key=" + kitchenToken);
                    Thread.sleep(5000);
                    probe("kitchen", "JSON.stringify({loaded:document.body.classList.contains('kitchen')&&document.querySelectorAll('.od').length>0})");
                    Thread.sleep(1000);
                    st("SHOT kitchen");
                    Thread.sleep(7000);
                }
                load("file:///android_asset/web/start.html");
                Thread.sleep(4000);
                st("SHOT start");
                Thread.sleep(7000);
                st("DONE");
            } catch (Throwable e) {
                st("FAIL exception " + e);
                st("DONE");
            }
        }).start();
    }

    /** 화면 확인: 느린 에뮬레이터를 위해 최대 4번(약 8초) 다시 봄 */
    private void probe(String what, String expr) {
        new Thread(() -> {
            for (int tries = 0; tries < 4; tries++) {
                final String[] res = {null};
                final java.util.concurrent.CountDownLatch l = new java.util.concurrent.CountDownLatch(1);
                ui.post(() -> web.evaluateJavascript(expr, v -> { res[0] = v; l.countDown(); }));
                try { l.await(3, java.util.concurrent.TimeUnit.SECONDS); } catch (InterruptedException ignored) { }
                boolean ok = res[0] != null && res[0].contains("\\\"loaded\\\":true");
                if (ok || tries == 3) { st("INFO probe " + what + " " + res[0]); check(ok, what + " screen loaded"); return; }
                try { Thread.sleep(2000); } catch (InterruptedException ignored) { }
            }
        }).start();
    }

    /** 점검용 가짜 AI 서버: OpenAI(/v1/...) · Gemini(/v1beta/...) 모양으로 PNG를 돌려줌 */
    private int fakeAi() throws Exception {
        final java.net.ServerSocket ss = new java.net.ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"));
        android.graphics.Bitmap bm = android.graphics.Bitmap.createBitmap(64, 64, android.graphics.Bitmap.Config.ARGB_8888);
        bm.eraseColor(Color.rgb(200, 150, 90));
        ByteArrayOutputStream pb = new ByteArrayOutputStream();
        bm.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, pb);
        final String png = android.util.Base64.encodeToString(pb.toByteArray(), android.util.Base64.NO_WRAP);
        Thread t = new Thread(() -> {
            while (true) {
                try (java.net.Socket so = ss.accept()) {
                    InputStream in = so.getInputStream();
                    StringBuilder head = new StringBuilder();
                    int c, len = 0;
                    while ((c = in.read()) >= 0) { head.append((char) c); if (head.toString().endsWith("\r\n\r\n")) break; }
                    String hs = head.toString();
                    for (String l : hs.split("\r\n")) if (l.toLowerCase().startsWith("content-length:")) len = Integer.parseInt(l.substring(15).trim());
                    for (int i = 0; i < len; i++) in.read();
                    boolean auth = hs.contains("Bearer test-secret-openai") || hs.toLowerCase().contains("x-goog-api-key: test-secret-gemini")
                            || (hs.toLowerCase().contains("x-api-key: test-secret-claude") && hs.toLowerCase().contains("anthropic-version:"));
                    String path = hs.split(" ")[1];
                    String body = !auth ? "{\"error\":{\"message\":\"bad key\"}}"
                            : path.startsWith("/v1/images") ? "{\"data\":[{\"b64_json\":\"" + png + "\"}]}"
                            : path.startsWith("/v1/messages") ? "{\"content\":[{\"type\":\"text\",\"text\":\"부드러운 우유 거품을 올린 고소한 라떼\"}]}"
                            : path.contains(":generateContent") ? "{\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"ok\"},{\"inlineData\":{\"mimeType\":\"image/png\",\"data\":\"" + png + "\"}}]}}]}"
                            : "{\"data\":[],\"models\":[]}";
                    byte[] bb = body.getBytes(StandardCharsets.UTF_8);
                    OutputStream o = so.getOutputStream();
                    o.write(("HTTP/1.1 " + (auth ? "200 OK" : "401 Unauthorized") + "\r\nContent-Type: application/json\r\nContent-Length: " + bb.length + "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.UTF_8));
                    o.write(bb);
                    o.flush();
                } catch (Exception e) {
                    if (ss.isClosed()) return;
                }
            }
        }, "fake-ai");
        t.setDaemon(true);
        t.start();
        return ss.getLocalPort();
    }

    /** 점검용 아주 작은 JPEG(흰 점 하나) */
    private static byte[] tinyJpeg() {
        android.graphics.Bitmap bm = android.graphics.Bitmap.createBitmap(16, 16, android.graphics.Bitmap.Config.ARGB_8888);
        bm.eraseColor(Color.WHITE);
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        bm.compress(android.graphics.Bitmap.CompressFormat.JPEG, 80, b);
        return b.toByteArray();
    }
}

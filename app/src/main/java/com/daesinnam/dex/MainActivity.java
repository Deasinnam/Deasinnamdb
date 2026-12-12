package com.daesinnam.dex;

import android.app.Activity;
import android.app.ActivityOptions;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.LauncherApps;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.view.WindowManager;
import java.util.regex.Pattern;
import java.util.regex.Matcher;
import android.graphics.Canvas;
import android.graphics.Point;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.hardware.display.DisplayManager;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.util.Log;
import android.util.LruCache;
import android.view.Display;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.webkit.ConsoleMessage;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.text.Collator;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 덜누름 PC 런처 — 삼성 DeX가 없는 일반 안드로이드 태블릿을 데스크톱처럼.
 *
 *  · 태블릿 화면: 홈 앱(런처)으로 작업 표시줄 · 앱 서랍 · 바탕화면 아이콘 · 창으로 열기
 *  · 외부 모니터: "보조 디스플레이에서 데스크톱 모드"를 켜 두면 모니터마다 DisplayHomeActivity가 따로 뜨고,
 *    그 모니터에서 연 앱은 모니터에 창으로 열림 (태블릿 화면은 그대로 따로 씀)
 *  · 런처 설정: 숨어 있는 자유 창 · 외부 모니터 데스크톱 모드를 Shizuku로 켜거나, 개발자 옵션에서 켜는 방법 안내
 *
 * 화면은 assets/ui/ (WebView), 이 파일은 앱 목록 · 아이콘 · 앱 띄우기 · 창 목록 · 설정을 맡습니다.
 * 인터넷 권한 없음. 앱 목록과 설정은 기기 안에만 둡니다.
 */
@SuppressWarnings("deprecation")
public class MainActivity extends Activity {
    static final String TAG = "Dex";
    static final String SELFTEST_TAG = "DEX_SELFTEST";
    /** ActivityOptions 번들의 창 방식 키 (WindowConfiguration: 1 = 전체 화면, 5 = 자유 창) */
    private static final String KEY_WINDOWING_MODE = "android.activity.windowingMode";
    private static final String ICON_HOST = "dex.local";
    private static final int REQ_SHIZUKU = 7;
    private static final int REQ_WALL = 9;

    /** 런처 설정에서 켜고 끌 수 있는 시스템 설정(전역). 이 밖의 값은 건드리지 않습니다. */
    private static final String[] SETTING_KEYS = {
            "enable_freeform_support",                      // 자유 형식 창 사용
            "force_resizable_activities",                   // 앱 크기 조정 강제 허용 (창으로 안 열리는 앱도)
            "force_desktop_mode_on_external_displays",      // 보조 디스플레이에서 데스크톱 모드 강제 사용
            "enable_non_resizable_multi_window",            // 크기 고정 앱도 여러 창에 (안드로이드 12+)
    };

    protected WebView web;
    private SharedPreferences prefs;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final LruCache<String, byte[]> icons = new LruCache<>(4 * 1024 * 1024) {
        @Override protected int sizeOf(String k, byte[] v) { return v.length; }
    };
    private boolean selftest;
    private DisplayManager.DisplayListener displayListener;
    private BroadcastReceiver pkgReceiver;

    private int lastDpi;
    private volatile double lastTbCss = 52;

    /** 창 조절 막대(WindowBarService)가 쓸 '창을 놓을 수 있는 자리'를 저장 */
    private void saveWork() {
        if (web == null || displayId() != Display.DEFAULT_DISPLAY || prefs == null) return;
        int tb = (int) Math.round(lastTbCss * getResources().getDisplayMetrics().density);
        int[] at = new int[2];
        web.getLocationOnScreen(at);
        Rect r = new Rect(at[0], at[1], at[0] + web.getWidth(), at[1] + web.getHeight() - tb);
        if (r.width() > 0 && r.height() > 0) prefs.edit().putString("work", r.flattenToString()).apply();
    }
    private volatile int insTop, insBottom, insLeft, insRight;   // 상태 표시줄 · 내비게이션 막대 자리

    @Override
    public void onConfigurationChanged(android.content.res.Configuration c) {
        super.onConfigurationChanged(c);
        boolean dexNow = SamsungDex.on(this);
        if (dexNow != lastDex) { lastDex = dexNow; WindowBarService.sync(this); push("setup"); } // 덱스를 켜고 끔: 창 막대 쉬기 · 화면 안내 바꾸기
        // 해상도(밀도)가 바뀌면 화면을 새로 그려 선명하게
        if (lastDpi != 0 && c.densityDpi != lastDpi) { lastDpi = c.densityDpi; recreate(); return; }
        lastDpi = c.densityDpi;
        push("displays");
        push("kbd");
        if (!selftest) worker.submit(() -> Kbd.apply(this));
    }

    private boolean lastDex;

    /** 자동 점검(시험판): --ez dex.fakeDex true/false 로 덱스 켜짐 흉내 */
    private void fakeDexFrom(Intent i) {
        if (!BuildConfig.DEBUG || i == null || !i.hasExtra("dex.fakeDex")) return;
        boolean on = i.getBooleanExtra("dex.fakeDex", false);
        getSharedPreferences("dex", MODE_PRIVATE).edit().putBoolean("fakeDex", on).apply();
        lastDex = on;
        WindowBarService.sync(this);
        Log.i("DEX_SELFTEST", "FAKEDEX on=" + SamsungDex.on(this) + " freeform=" + freeformOn());
    }

    /** 실물 키보드(블루투스 · USB · 키보드 덮개)가 연결돼 있나 */
    boolean hasHardKeyboard() { return Kbd.hasKeyboard(this); }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        lastDpi = getResources().getConfiguration().densityDpi;
        prefs = getSharedPreferences("dex", MODE_PRIVATE);
        selftest = getIntent().getBooleanExtra("dex.selftest", false);
        getSharedPreferences("dex", MODE_PRIVATE).edit().putBoolean("selftestLog", selftest).apply();
        fakeDexFrom(getIntent());
        DexA11yService.onWindows = () -> push("windows");
        DexNotiService.onChange = () -> push("notis");
        if (Build.VERSION.SDK_INT >= 30) getWindow().setDecorFitsSystemWindows(false);
        web = new WebView(this);
        WebSettings ws = web.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setAllowFileAccess(true);
        web.setBackgroundColor(0xFF0E1222);
        web.setOverScrollMode(View.OVER_SCROLL_NEVER);
        web.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onConsoleMessage(ConsoleMessage m) {
                Log.i("DexConsole", m.message() + " (" + m.sourceId() + ":" + m.lineNumber() + ")");
                return true;
            }
        });
        web.setWebViewClient(new WebViewClient() {
            @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                Uri u = r.getUrl();
                if (ICON_HOST.equals(u.getHost()) && "/wall".equals(u.getPath())) return wallResponse();
                if (ICON_HOST.equals(u.getHost())) return iconResponse(u.getQueryParameter("p"), u.getQueryParameter("c"));
                return null;
            }
        });
        web.addJavascriptInterface(new Bridge(), "Android");
        setContentView(web);
        // 런처 화면이 실제로 차지한 자리 = 창이 쓸 수 있는 자리 (상태 표시줄 · 내비게이션 막대 제외)
        web.addOnLayoutChangeListener((v, l, t, r, b2, ol, ot, or, ob) -> {
            int[] at = new int[2];
            v.getLocationOnScreen(at);
            Point real = new Point();
            getWindowManager().getDefaultDisplay().getRealSize(real);
            Display dd = v.getDisplay();
            if (dd != null) dd.getRealSize(real);
            insLeft = Math.max(0, at[0]); insTop = Math.max(0, at[1]);
            insRight = Math.max(0, real.x - at[0] - v.getWidth()); insBottom = Math.max(0, real.y - at[1] - v.getHeight());
            saveWork();
        });
        immersive();
        web.loadUrl("file:///android_asset/ui/index.html?d=" + displayId() + (selftest ? "&selftest=1" : ""));

        displayListener = new DisplayManager.DisplayListener() {
            @Override public void onDisplayAdded(int id) { push("displays"); }
            @Override public void onDisplayRemoved(int id) { push("displays"); }
            @Override public void onDisplayChanged(int id) { }
        };
        getSystemService(DisplayManager.class).registerDisplayListener(displayListener, main);
        pkgReceiver = new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent i) { icons.evictAll(); push("apps"); }
        };
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_PACKAGE_ADDED); f.addAction(Intent.ACTION_PACKAGE_REMOVED); f.addAction(Intent.ACTION_PACKAGE_CHANGED);
        f.addDataScheme("package");
        registerReceiver(pkgReceiver, f);
    }

    @Override
    protected void onResume() {
        super.onResume();
        immersive();
        push("resume");
        if (prefs != null) prefs.edit().putBoolean("dexFront", true).apply();
        if (!selftest) WindowBarService.sync(this);
        if (!selftest) worker.submit(() -> Kbd.apply(this)); // 키보드 덮개가 붙어 있으면 화면 자판 숨기기
        if (!selftest) comeBack();
        if (!selftest) ensureHome(false);
    }

    static boolean selftestOn(Context c) { return c.getSharedPreferences("dex", MODE_PRIVATE).getBoolean("selftestLog", false); }

    // ───────── 나가기 전까지 PC 런처 유지: 기본 홈 앱으로 ─────────
    private static boolean askedHomeOnce;
    private static final int REQ_HOME = 11;

    /** 나가지 않았는데 기본 홈 앱이 아니면: Shizuku가 있으면 조용히 바꾸고, 없으면 안드로이드의 "기본 홈 앱" 창을 (앱을 켤 때 한 번) 띄움 */
    void ensureHome(boolean force) {
        if (prefs == null || prefs.getBoolean(PREF_EXITED, false) || displayId() != Display.DEFAULT_DISPLAY) return;
        if (SamsungDex.on(this)) return; // 덱스에서는 덱스가 홈을 맡음 → 기본 홈 앱을 묻지 않음
        if (!force && !prefs.getBoolean("stayInLauncher", true)) return;
        if (isDefaultHome()) return;
        if (Shizu.granted() && !force) {
            worker.submit(() -> Shizu.run("cmd package set-home-activity " + getPackageName() + "/" + getPackageName() + ".Home", 3000));
            return;
        }
        if (askedHomeOnce && !force) return;
        askedHomeOnce = true;
        try {
            android.app.role.RoleManager rm = getSystemService(android.app.role.RoleManager.class);
            if (rm != null && rm.isRoleAvailable(android.app.role.RoleManager.ROLE_HOME) && !rm.isRoleHeld(android.app.role.RoleManager.ROLE_HOME)) {
                startActivityForResult(rm.createRequestRoleIntent(android.app.role.RoleManager.ROLE_HOME), REQ_HOME);
                return;
            }
        } catch (Exception e) {
            Log.w(TAG, "role home", e);
        }
        if (force) open(new Intent(Settings.ACTION_HOME_SETTINGS));
    }

    // ───────── PC 런처에서 나가기 · 다시 들어오기 ─────────
    static final String PREF_EXITED = "exited";

    private ComponentName homeAlias() { return new ComponentName(getPackageName(), getPackageName() + ".Home"); }

    /** 홈 앱 등록을 끄고 원래 홈(삼성 One UI 홈 등)으로 돌아감. 창 막대 · ⊞ 단축키도 멈춤 */
    void exitLauncher() {
        prefs.edit().putBoolean(PREF_EXITED, true).apply();
        PackageManager pm = getPackageManager();
        ResolveInfo other = null;
        for (ResolveInfo r : pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)) {
            String p = r.activityInfo.packageName;
            if (p.equals(getPackageName()) || p.equals("com.android.settings")) continue;
            if (other == null || p.equals("com.sec.android.app.launcher")) other = r;
        }
        pm.setComponentEnabledSetting(homeAlias(), PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP);
        WindowBarService.sync(this);
        final ResolveInfo to = other;
        if (to != null && Shizu.granted()) worker.submit(() -> Shizu.run("cmd package set-home-activity " + to.activityInfo.packageName + "/" + to.activityInfo.name, 3000));
        Intent go = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (to != null) go.setClassName(to.activityInfo.packageName, to.activityInfo.name);
        try { startActivity(go); } catch (Exception e) { Log.w(TAG, "exit home", e); }
        main.postDelayed(this::finishAndRemoveTask, 400);
    }

    /** 나갔다가 앱 서랍에서 다시 열면: 홈 앱 등록을 되살리고, 홈 단추로도 뜨게 할지 물음 */
    private void comeBack() {
        if (prefs == null || !prefs.getBoolean(PREF_EXITED, false)) return;
        prefs.edit().putBoolean(PREF_EXITED, false).apply();
        getPackageManager().setComponentEnabledSetting(homeAlias(), PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP);
        WindowBarService.sync(this);
        if (Shizu.granted()) {
            worker.submit(() -> Shizu.run("cmd package set-home-activity " + getPackageName() + "/" + getPackageName() + ".Home", 3000));
            push("home:back");
        } else askedHomeOnce = false; // 이어서 ensureHome이 "기본 홈 앱" 창을 띄움
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        fakeDexFrom(intent);
        String cmd = intent == null ? null : intent.getStringExtra("dex.cmd");
        if (cmd != null) { push("cmd:" + cmd); return; }
        // 홈 단추를 누르면: 열려 있는 서랍 · 메뉴 닫기
        push("home");
    }

    @Override
    protected void onDestroy() {
        try { getSystemService(DisplayManager.class).unregisterDisplayListener(displayListener); } catch (Exception ignored) { }
        try { unregisterReceiver(pkgReceiver); } catch (Exception ignored) { }
        worker.shutdownNow();
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        // 홈 화면은 뒤로 가기로 닫지 않음: 열린 서랍 · 메뉴만 닫기
        web.evaluateJavascript("window.Dex && Dex.back && Dex.back()", null);
    }

    /** 윈도우 키(메타) 하나만 눌렀다 떼면 앱 서랍, Esc는 닫기 */
    private boolean metaAlone;
    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        int k = e.getKeyCode();
        if (k == KeyEvent.KEYCODE_META_LEFT || k == KeyEvent.KEYCODE_META_RIGHT) {
            if (e.getAction() == KeyEvent.ACTION_DOWN) metaAlone = true;
            else if (e.getAction() == KeyEvent.ACTION_UP && metaAlone) { push("key:meta"); metaAlone = false; }
            return true;
        }
        if (e.getAction() == KeyEvent.ACTION_DOWN) metaAlone = false;
        return super.dispatchKeyEvent(e);
    }

    private void immersive() {
        // 태블릿 화면에서는 상태 표시줄 · 내비게이션 막대를 숨겨 작업 표시줄만 (가장자리를 밀면 잠깐 나옴)
        if (displayId() != Display.DEFAULT_DISPLAY && !selftest) return;
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController c = getWindow().getInsetsController();
            if (c == null) return;
            c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            c.hide(WindowInsets.Type.systemBars());
        } else {
            getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        }
    }

    void push(String what) {
        main.post(() -> { if (web != null) web.evaluateJavascript("window.Dex && Dex.event && Dex.event(" + JSONObject.quote(what) + ")", null); });
    }

    int displayId() {
        try {
            Display d = Build.VERSION.SDK_INT >= 30 ? getDisplay() : getWindowManager().getDefaultDisplay();
            return d != null ? d.getDisplayId() : Display.DEFAULT_DISPLAY;
        }
        catch (RuntimeException e) { return Display.DEFAULT_DISPLAY; }
    }

    // ───────── 앱 목록 · 아이콘 ─────────
    private JSONArray apps() throws JSONException {
        LauncherApps la = getSystemService(LauncherApps.class);
        List<android.content.pm.LauncherActivityInfo> list = la.getActivityList(null, android.os.Process.myUserHandle());
        List<JSONObject> out = new ArrayList<>();
        for (android.content.pm.LauncherActivityInfo a : list) {
            // PC 런처 자신은 빼고, 안에 넣은 "내 컴퓨터"는 보여 줌
            if (a.getComponentName().getPackageName().equals(getPackageName()) && !a.getComponentName().getClassName().equals(MyPcActivity.class.getName())) continue;
            JSONObject o = new JSONObject();
            o.put("label", String.valueOf(a.getLabel()));
            o.put("pkg", a.getComponentName().getPackageName());
            o.put("cls", a.getComponentName().getClassName());
            o.put("sys", (a.getApplicationInfo().flags & android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0);
            out.add(o);
        }
        Collator col = Collator.getInstance(Locale.KOREAN);
        out.sort((x, y) -> col.compare(x.optString("label"), y.optString("label")));
        JSONArray a = new JSONArray();
        for (JSONObject o : out) a.put(o);
        return a;
    }

    // ───────── 바탕화면 사진 ─────────
    private java.io.File wallFile() { return new java.io.File(getFilesDir(), "wall.jpg"); }

    private WebResourceResponse wallResponse() {
        try {
            WebResourceResponse r = new WebResourceResponse("image/jpeg", null, new java.io.FileInputStream(wallFile()));
            java.util.Map<String, String> h = new java.util.HashMap<>();
            h.put("Cache-Control", "no-store");
            r.setResponseHeaders(h);
            return r;
        } catch (Exception e) {
            return new WebResourceResponse("text/plain", "utf-8", 404, "Not Found", null, new ByteArrayInputStream(new byte[0]));
        }
    }

    /** 고른 사진을 화면 크기에 맞게 줄여 앱 안에 저장 (원본 사진은 건드리지 않음) */
    private void saveWall(Uri uri) {
        worker.submit(() -> {
            boolean ok = false;
            try {
                Point real = new Point();
                getWindowManager().getDefaultDisplay().getRealSize(real);
                int max = Math.max(2560, Math.max(real.x, real.y));
                Bitmap b = android.graphics.ImageDecoder.decodeBitmap(android.graphics.ImageDecoder.createSource(getContentResolver(), uri), (dec, info, src) -> {
                    int w = info.getSize().getWidth(), h = info.getSize().getHeight();
                    float sc = Math.min(1f, (float) max / Math.max(w, h));
                    dec.setTargetSize(Math.max(1, Math.round(w * sc)), Math.max(1, Math.round(h * sc)));
                    dec.setAllocator(android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE);
                });
                try (java.io.FileOutputStream fo = new java.io.FileOutputStream(wallFile())) { b.compress(Bitmap.CompressFormat.JPEG, 92, fo); }
                b.recycle();
                ok = true;
            } catch (Throwable t) {
                Log.w("Dex", "wall", t);
            }
            boolean fOk = ok;
            main.post(() -> push(fOk ? "wall:ok" : "wall:fail"));
        });
    }

    private void showSystemWallpaper(boolean on) {
        if (on) getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER);
        web.setBackgroundColor(on ? 0x00000000 : 0xFF0E1222);
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_HOME) { // 기본 홈 앱 창에서 돌아옴
            push(isDefaultHome() ? "home:set" : "home:notset");
            return;
        }
        if (req == REQ_WALL) {
            if (res == RESULT_OK && data != null && data.getData() != null) saveWall(data.getData());
            else push("wall:cancel");
        }
    }

    private WebResourceResponse iconResponse(String pkg, String cls) {
        String key = pkg + "/" + cls;
        byte[] png = icons.get(key);
        if (png == null) {
            try {
                Drawable d = null;
                PackageManager pm = getPackageManager();
                if (cls != null && !cls.isEmpty()) {
                    try { d = pm.getActivityIcon(new ComponentName(pkg, cls)); } catch (Exception ignored) { }
                }
                if (d == null) d = pm.getApplicationIcon(pkg);
                int s = 192;
                Bitmap b = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
                Canvas c = new Canvas(b);
                d.setBounds(0, 0, s, s);
                d.draw(c);
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                b.compress(Bitmap.CompressFormat.PNG, 100, bo);
                b.recycle();
                png = bo.toByteArray();
                icons.put(key, png);
            } catch (Exception e) {
                return new WebResourceResponse("text/plain", "utf-8", 404, "Not Found", null, new ByteArrayInputStream(new byte[0]));
            }
        }
        java.util.Map<String, String> h = new java.util.HashMap<>();
        h.put("Cache-Control", "max-age=86400");
        h.put("Access-Control-Allow-Origin", "*");
        return new WebResourceResponse("image/png", null, 200, "OK", h, new ByteArrayInputStream(png));
    }

    // ───────── 화면(디스플레이) ─────────
    private JSONArray displays() throws JSONException {
        JSONArray a = new JSONArray();
        for (Display d : realDisplays()) {
            Point p = new Point();
            d.getRealSize(p);
            JSONObject o = new JSONObject().put("id", d.getDisplayId()).put("name", d.getName()).put("w", p.x).put("h", p.y).put("tv", displayType(d) == 3)
                    .put("main", d.getDisplayId() == Display.DEFAULT_DISPLAY).put("here", d.getDisplayId() == displayId());
            a.put(o);
        }
        return a;
    }

    /** Display.getType(): 1 내장 · 2 유선(HDMI/USB-C) · 3 무선(Wi-Fi 디스플레이) · 4 오버레이 · 5 가상 */
    private static int displayType(Display d) {
        try { return (int) Display.class.getMethod("getType").invoke(d); } catch (Throwable t) { return d.getName() != null && d.getName().toLowerCase(Locale.ROOT).contains("wifi") ? 3 : 0; }
    }

    /** 태블릿 화면 + 실제 연결된 모니터만 (화면 녹화 · 캐스트용 가상 화면은 뺌) */
    private List<Display> realDisplays() {
        DisplayManager dm = getSystemService(DisplayManager.class);
        List<Display> out = new java.util.ArrayList<>();
        Display main0 = dm.getDisplay(Display.DEFAULT_DISPLAY);
        if (main0 != null) out.add(main0);
        for (Display d : dm.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION))
            if (d.getDisplayId() != Display.DEFAULT_DISPLAY && (d.getFlags() & Display.FLAG_PRIVATE) == 0 && displayType(d) != 5) out.add(d); // 5 = 앱이 만든 가상 화면(녹화 · 투사)은 모니터가 아님
        Display here = dm.getDisplay(displayId());
        if (here != null && !out.contains(here)) out.add(here);
        return out;
    }

    /** 이 화면 말고 다른 화면(외부 모니터) 하나. 없으면 -1 */
    private int otherDisplay() {
        for (Display d : realDisplays())
            if (d.getDisplayId() != displayId()) return d.getDisplayId();
        return -1;
    }

    private boolean freeformOn() {
        return getPackageManager().hasSystemFeature(PackageManager.FEATURE_FREEFORM_WINDOW_MANAGEMENT)
                || Settings.Global.getInt(getContentResolver(), "enable_freeform_support", 0) == 1
                || SamsungDex.on(this); // 덱스는 원래 창으로 띄움
    }

    private int global(String k) {
        try { return Settings.Global.getInt(getContentResolver(), k, 0); } catch (Exception e) { return 0; }
    }

    private boolean isDefaultHome() {
        Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
        ResolveInfo r = getPackageManager().resolveActivity(i, PackageManager.MATCH_DEFAULT_ONLY);
        return r != null && r.activityInfo != null && getPackageName().equals(r.activityInfo.packageName);
    }

    private JSONObject info() throws JSONException {
        JSONObject o = new JSONObject();
        o.put("version", BuildConfig.VERSION_NAME).put("sdk", Build.VERSION.SDK_INT).put("android", Build.VERSION.RELEASE)
                .put("model", Build.MANUFACTURER + " " + Build.MODEL)
                .put("display", displayId()).put("monitor", displayId() != Display.DEFAULT_DISPLAY)
                .put("displays", displays())
                .put("freeform", freeformOn())
                .put("samsungDex", SamsungDex.on(MainActivity.this))
                .put("freeformFeature", getPackageManager().hasSystemFeature(PackageManager.FEATURE_FREEFORM_WINDOW_MANAGEMENT))
                .put("devOptions", global(Settings.Global.DEVELOPMENT_SETTINGS_ENABLED) == 1)
                .put("defaultHome", isDefaultHome())
                .put("kbd", hasHardKeyboard())
                .put("imeHard", Kbd.imeShownNow(this))
                .put("imeShow", prefs.getBoolean(Kbd.PREF_SHOW, false))
                .put("altHan", prefs.getBoolean(Kbd.PREF_ALT, true))
                .put("enterSend", prefs.getBoolean(Kbd.PREF_ENTER, true))
                .put("secureOk", Kbd.canWriteSecure(this))
                .put("overlay", Settings.canDrawOverlays(this))
                .put("usage", WindowBarService.usageOk(this))
                .put("windowBars", prefs.getBoolean(WindowBarService.PREF_ON, true))
                .put("a11y", DexA11yService.instance != null)
                .put("sysCaption", prefs.getBoolean("sysCaption", false))
                .put("selftest", selftest)
                .put("dpi", getResources().getDisplayMetrics().densityDpi)
                .put("dpiBase", displayId() == Display.DEFAULT_DISPLAY ? DisplayMetrics.DENSITY_DEVICE_STABLE : 0);
        JSONObject s = new JSONObject();
        for (String k : SETTING_KEYS) s.put(k, global(k));
        o.put("settings", s);
        o.put("shizuku", new JSONObject().put("installed", Shizu.installed(this)).put("running", Shizu.running()).put("granted", Shizu.granted()));
        return o;
    }

    // ───────── 앱 띄우기 ─────────
    /**
     * mode: window(창) · left · right(반쪽) · max(작업 표시줄 위 꽉) · full(전체 화면)
     * where: "here"(이 화면) · "other"(다른 화면 = 외부 모니터 또는 태블릿)
     */
    private JSONObject launch(String pkg, String cls, String mode, String where, double taskbarCss) throws JSONException {
        return launch(pkg, cls, mode, where, taskbarCss, null);
    }

    /** extraPath: 내 컴퓨터를 이 폴더로 열기 ("down" · "recent" · /storage/… 경로) */
    private JSONObject launch(String pkg, String cls, String mode, String where, double taskbarCss, String extraPath) throws JSONException {
        int target = "other".equals(where) ? otherDisplay() : displayId();
        if (target < 0) target = displayId();
        Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                .setComponent(new ComponentName(pkg, cls))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        if (extraPath != null && !extraPath.isEmpty()) i.putExtra("mypc.path", extraPath);
        if (target != displayId()) i.addFlags(Intent.FLAG_ACTIVITY_MULTIPLE_TASK); // 다른 화면에 새 창으로
        JSONObject r = new JSONObject().put("mode", mode).put("display", target).put("freeform", freeformOn());
        Bundle opts = null;
        try {
            ActivityOptions o = ActivityOptions.makeBasic();
            o.setLaunchDisplayId(target);
            if ("full".equals(mode) || !freeformOn()) {
                opts = o.toBundle();
                if ("full".equals(mode)) opts.putInt(KEY_WINDOWING_MODE, 1);
            } else {
                Rect b = boundsFor(mode, target, taskbarCss);
                o.setLaunchBounds(b);
                opts = o.toBundle();
                opts.putInt(KEY_WINDOWING_MODE, 5);
                r.put("bounds", b.flattenToString());
            }
        } catch (RuntimeException e) {
            opts = null;
        }
        try {
            startActivity(i, opts);
        } catch (RuntimeException e) {
            Log.w(TAG, "창으로 열지 못해 보통 방식으로 엽니다: " + e);
            try { startActivity(i); r.put("fallback", true); }
            catch (RuntimeException e2) { return r.put("ok", false).put("error", String.valueOf(e2.getMessage())); }
        }
        // 이미 떠 있던 앱은 새 자리(bounds)를 무시하므로, Shizuku가 있으면 직접 옮겨 줌
        if (mode.startsWith("frac:") && Shizu.granted() && freeformOn()) {
            Rect want = boundsFor(mode, target, taskbarCss);
            worker.submit(() -> {
                try { Thread.sleep(900); } catch (InterruptedException ignored) { }
                int task = WindowBar.taskOf(pkg);
                if (task >= 0) Shizu.run("am task resize " + task + " " + want.left + " " + want.top + " " + want.right + " " + want.bottom, 2500);
            });
        }
        return r.put("ok", true);
    }

    /** 대상 화면 크기에서 창 자리 (작업 표시줄 높이만큼 아래를 비움) */
    private Rect boundsFor(String mode, int displayId, double taskbarCss) {
        Display d = getSystemService(DisplayManager.class).getDisplay(displayId);
        if (d == null) d = getWindowManager().getDefaultDisplay();
        Point p = new Point();
        d.getRealSize(p);
        DisplayMetrics dm = new DisplayMetrics();
        d.getRealMetrics(dm);
        int tb = (int) Math.round(taskbarCss * dm.density);
        // 쓸 수 있는 자리: 위 상태 표시줄 아래 ~ 아래 (내비게이션 막대 + 작업 표시줄) 위
        boolean mine = displayId == displayId();
        int top = mine ? insTop : 0, bottom = (mine ? insBottom : 0) + tb, left = mine ? insLeft : 0, right = mine ? insRight : 0;
        int w = p.x - left - right, h = p.y - top - bottom;
        Rect r = area(mode, w, h, dm);
        r.offset(left, top);
        return r;
    }

    private Rect area(String mode, int w, int h, DisplayMetrics dm) {
        // 화면 분할: "frac:x0,y0,x1,y1" (작업 영역 비율 0~1)
        if (mode.startsWith("frac:")) {
            try {
                String[] f = mode.substring(5).split(",");
                int gap = Math.round(3 * dm.density);
                return new Rect(Math.round(Float.parseFloat(f[0]) * w) + (Float.parseFloat(f[0]) > 0 ? gap : 0), Math.round(Float.parseFloat(f[1]) * h) + (Float.parseFloat(f[1]) > 0 ? gap : 0),
                        Math.round(Float.parseFloat(f[2]) * w) - (Float.parseFloat(f[2]) < 1 ? gap : 0), Math.round(Float.parseFloat(f[3]) * h) - (Float.parseFloat(f[3]) < 1 ? gap : 0));
            } catch (Exception e) { return new Rect(0, 0, w, h); }
        }
        switch (mode) {
            case "left": return new Rect(0, 0, w / 2, h);
            case "right": return new Rect(w / 2, 0, w, h);
            case "max": return new Rect(0, 0, w, h);
            case "small": { int cw = (int) (w * 0.42), ch = (int) (h * 0.55); return new Rect((w - cw) / 2, (h - ch) / 2, (w + cw) / 2, (h + ch) / 2); }
            case "big": { int cw = (int) (w * 0.82), ch = (int) (h * 0.88); return new Rect((w - cw) / 2, (h - ch) / 2, (w + cw) / 2, (h + ch) / 2); }
            case "center": { int cw = (int) (w * 0.6), ch = (int) (h * 0.72); return new Rect((w - cw) / 2, (h - ch) / 2, (w + cw) / 2, (h + ch) / 2); }
            default: {
                int cw = (int) (w * 0.6), ch = (int) (h * 0.72);
                int n = prefs.getInt("cascade", 0);
                prefs.edit().putInt("cascade", (n + 1) % 6).apply();
                int off = (int) (28 * dm.density) * n;
                int l = Math.max(0, (w - cw) / 2 - (int) (70 * dm.density) + off), t = Math.max(0, (h - ch) / 2 - (int) (40 * dm.density) + off);
                return new Rect(l, t, Math.min(w, l + cw), Math.min(h, t + ch));
            }
        }
    }

    // ───────── 열린 창 (Shizuku) ─────────
    private JSONArray tasks() throws JSONException {
        JSONArray a = new JSONArray();
        if (!Shizu.granted()) return a;
        List<TaskParser.T> all = TaskParser.stackList(Shizu.run("am stack list", 2500));
        if (all.isEmpty()) all = TaskParser.dumpsys(Shizu.run("dumpsys activity activities", 3000));
        Set<String> homes = new HashSet<>();
        for (ResolveInfo r : getPackageManager().queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0))
            homes.add(r.activityInfo.packageName);
        PackageManager pm = getPackageManager();
        for (TaskParser.T t : all) {
            boolean myPc = getPackageName().equals(t.pkg) && t.cls != null && t.cls.endsWith(".MyPcActivity");
            if (t.pkg == null || (!myPc && (t.pkg.equals(getPackageName()) || homes.contains(t.pkg))) || t.pkg.equals("com.android.systemui")) continue;
            if (t.display >= 0 && t.display != displayId()) continue;
            String label = t.pkg;
            try { label = myPc ? getString(R.string.mypc_name) : String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(t.pkg, 0))); } catch (Exception ignored) { }
            a.put(new JSONObject().put("task", t.task).put("pkg", t.pkg).put("cls", t.cls).put("label", label).put("visible", t.visible)
                    .put("bounds", t.l + "," + t.t + "," + t.r + "," + t.b));
        }
        return a;
    }

    /** 열린 창 하나 다루기: left · right · max · window(가운데) · close */
    private JSONObject taskAction(int task, String action, double taskbarCss) throws JSONException {
        if (!Shizu.granted()) return new JSONObject().put("ok", false).put("need", "shizuku");
        String out;
        if ("close".equals(action)) {
            out = Shizu.run("am stack remove " + task + " || cmd activity stack remove " + task, 2500);
        } else {
            Rect b = boundsFor(action, displayId(), taskbarCss);
            out = Shizu.run("am task resize " + task + " " + b.left + " " + b.top + " " + b.right + " " + b.bottom, 2500);
        }
        return new JSONObject().put("ok", out != null && !out.toLowerCase(Locale.ROOT).contains("exception")).put("out", out == null ? "" : out);
    }

    // ───────── 작업 표시줄 단추: 알림 · 빠른 설정 · 최근 앱 ─────────
    private boolean statusBar(boolean settings) {
        if (Shizu.granted()) {
            String r = Shizu.run("cmd statusbar " + (settings ? "expand-settings" : "expand-notifications"), 2000);
            if (r != null) return true;
        }
        try { // Shizuku가 없을 때: 시스템이 막지 않는 기기에서는 이 방법으로
            Object sb = getSystemService("statusbar");
            sb.getClass().getMethod(settings ? "expandSettingsPanel" : "expandNotificationsPanel").invoke(sb);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    // ───────── 런처 설정 (Shizuku) ─────────
    private JSONObject setSetting(String key, boolean on) throws JSONException {
        boolean known = false;
        for (String k : SETTING_KEYS) if (k.equals(key)) known = true;
        if (!known) return new JSONObject().put("ok", false).put("error", "모르는 설정");
        if (!Shizu.granted()) return new JSONObject().put("ok", false).put("need", "shizuku");
        Shizu.run("settings put global " + key + " " + (on ? 1 : 0), 3000);
        int now = global(key);
        return new JSONObject().put("ok", now == (on ? 1 : 0)).put("value", now);
    }

    // ───────── 해상도 (화면 밀도) : 작을수록 한 화면에 더 많이 보임 ─────────
    private JSONObject readDensity() throws JSONException {
        JSONObject o = new JSONObject().put("current", getResources().getDisplayMetrics().densityDpi);
        if (!Shizu.granted()) return o.put("need", "shizuku");
        String out = Shizu.run("wm density -d " + displayId(), 2500);
        if (out != null) {
            Matcher m = Pattern.compile("Physical density:\\s*(\\d+)").matcher(out);
            if (m.find()) o.put("physical", Integer.parseInt(m.group(1)));
            m = Pattern.compile("Override density:\\s*(\\d+)").matcher(out);
            if (m.find()) o.put("override", Integer.parseInt(m.group(1)));
        }
        return o;
    }

    private JSONObject setDensity(int dpi) throws JSONException {
        if (!Shizu.granted()) return new JSONObject().put("ok", false).put("need", "shizuku");
        if (dpi != 0 && (dpi < 120 || dpi > 640)) return new JSONObject().put("ok", false).put("error", "범위 밖");
        String out = Shizu.run("wm density " + (dpi == 0 ? "reset" : String.valueOf(dpi)) + " -d " + displayId(), 3000);
        return readDensity().put("ok", out != null && !out.toLowerCase(Locale.ROOT).contains("exception"));
    }

    private void open(Intent i) {
        try { startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
        catch (Exception e) { Log.w(TAG, "open " + i + " " + e); }
    }

    private JSONObject status() throws JSONException {
        JSONObject r = new JSONObject();
        Intent b = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (b != null) {
            int level = b.getIntExtra(BatteryManager.EXTRA_LEVEL, -1), scale = b.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
            r.put("battery", level < 0 ? -1 : Math.round(level * 100f / Math.max(1, scale)));
            r.put("charging", b.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0);
        }
        try {
            ConnectivityManager cm = getSystemService(ConnectivityManager.class);
            NetworkCapabilities nc = cm.getNetworkCapabilities(cm.getActiveNetwork());
            r.put("wifi", nc != null && nc.hasTransport(NetworkCapabilities.TRANSPORT_WIFI));
            r.put("online", nc != null);
        } catch (Exception e) { r.put("online", false); }
        return r;
    }

    interface Job { Object run() throws Exception; }

    /** 오래 걸릴 수 있는 일(Shizuku 명령)은 뒤에서 하고 결과를 Dex.reply(id, 결과)로 */
    private void async(String id, Job j) {
        worker.submit(() -> {
            String out;
            try { Object o = j.run(); out = o == null ? "null" : o.toString(); }
            catch (Throwable t) { out = "{\"ok\":false,\"error\":" + JSONObject.quote(String.valueOf(t.getMessage())) + "}"; }
            final String res = out;
            main.post(() -> web.evaluateJavascript("window.Dex && Dex.reply(" + JSONObject.quote(id) + "," + JSONObject.quote(res) + ")", null));
        });
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        push("setup");
    }

    final class Bridge {
        @JavascriptInterface public String info() { try { return MainActivity.this.info().toString(); } catch (Exception e) { return "{}"; } }
        @JavascriptInterface public String apps() { try { return MainActivity.this.apps().toString(); } catch (Exception e) { return "[]"; } }
        @JavascriptInterface public String status() { try { return MainActivity.this.status().toString(); } catch (Exception e) { return "{}"; } }
        @JavascriptInterface public String launch(String pkg, String cls, String mode, String where, double tb) {
            prefs.edit().putString("lastLaunch", pkg).putBoolean("dexFront", false).apply();
            if (!selftest) main.post(() -> WindowBarService.sync(MainActivity.this));
            if (Math.abs(tb - lastTbCss) > 0.5) { lastTbCss = tb; main.post(MainActivity.this::saveWork); }
            try { return MainActivity.this.launch(pkg, cls, mode, where, tb).toString(); } catch (Exception e) { return "{\"ok\":false}"; }
        }
        /** 내 컴퓨터 창 열기 (⊞+E · 파일 탐색기 · 바탕화면 아이콘). path: "" · "down" · "recent" · 폴더 경로 */
        @JavascriptInterface public String openMyPc(String path, String mode, double tb) {
            prefs.edit().putString("lastLaunch", getPackageName()).putBoolean("dexFront", false).apply();
            try { return MainActivity.this.launch(getPackageName(), MyPcActivity.class.getName(), mode == null || mode.isEmpty() ? "window" : mode, "here", tb, path).toString(); } catch (Exception e) { return "{\"ok\":false}"; }
        }
        @JavascriptInterface public String myPcKey() { return getPackageName() + "/" + MyPcActivity.class.getName(); }
        @JavascriptInterface public void tasks(String id) { async(id, MainActivity.this::tasks); }
        @JavascriptInterface public void taskAction(String id, int task, String action, double tb) { async(id, () -> MainActivity.this.taskAction(task, action, tb)); }
        @JavascriptInterface public void setting(String id, String key, boolean on) { async(id, () -> setSetting(key, on)); }
        @JavascriptInterface public void density(String id, int dpi) { async(id, () -> setDensity(dpi)); }
        @JavascriptInterface public void densityInfo(String id) { async(id, () -> readDensity()); }
        @JavascriptInterface public void pickWallpaper() {
            main.post(() -> {
                // 1) 안드로이드 사진 선택기 (갤러리 사진이 바로 보임, 권한 필요 없음)
                // 2) 갤러리 앱  3) 파일 고르기  순서로 시도
                Intent[] tries = {
                        new Intent("android.provider.action.PICK_IMAGES").setType("image/*"),
                        new Intent(Intent.ACTION_PICK, android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI).setType("image/*"),
                        new Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"),
                        new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*")};
                for (Intent i : tries) {
                    if (i.resolveActivity(getPackageManager()) == null) continue;
                    try { startActivityForResult(i, REQ_WALL); return; } catch (Exception ignored) { }
                }
                push("wall:fail");
            });
        }
        @JavascriptInterface public boolean hasWallPhoto() { return wallFile().length() > 0; }
        @JavascriptInterface public void systemWallpaper(boolean on) { main.post(() -> showSystemWallpaper(on)); }
        @JavascriptInterface public void reboot() { worker.submit(() -> Shizu.run("svc power reboot || reboot", 5000)); }
        @JavascriptInterface public void recents() { worker.submit(() -> Shizu.run("input keyevent KEYCODE_APP_SWITCH", 2000)); }
        @JavascriptInterface public void notifications() { worker.submit(() -> statusBar(false)); }
        @JavascriptInterface public void quickSettings() { worker.submit(() -> statusBar(true)); }
        @JavascriptInterface public void requestShizuku() {
            main.post(() -> {
                if (Shizu.running()) Shizu.request(REQ_SHIZUKU);
                else if (Shizu.installed(MainActivity.this)) open(getPackageManager().getLaunchIntentForPackage(Shizu.PKG));
                else open(new Intent(Intent.ACTION_VIEW, Uri.parse(Shizu.DOWNLOAD)));
            });
        }
        // ───── Shizuku 연결 도우미: 단계별 상태 · 바로 가기 ─────
        @JavascriptInterface public String shizukuSteps() {
            try {
                boolean wifi = false;
                try {
                    android.net.ConnectivityManager cm = getSystemService(android.net.ConnectivityManager.class);
                    android.net.NetworkCapabilities nc = cm.getNetworkCapabilities(cm.getActiveNetwork());
                    wifi = nc != null && nc.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI);
                } catch (Exception ignored) { }
                int adbWifi = -1;
                try { adbWifi = Settings.Global.getInt(getContentResolver(), "adb_wifi_enabled"); } catch (Exception ignored) { }
                return new JSONObject()
                        .put("sdk", Build.VERSION.SDK_INT)
                        .put("samsung", "samsung".equalsIgnoreCase(Build.MANUFACTURER))
                        .put("installed", Shizu.installed(MainActivity.this))
                        .put("dev", MainActivity.this.global(Settings.Global.DEVELOPMENT_SETTINGS_ENABLED) == 1)
                        .put("wifi", wifi)
                        .put("adbWifi", adbWifi)       // 1 켜짐 · 0 꺼짐 · -1 모름
                        .put("running", Shizu.running())
                        .put("granted", Shizu.granted()).toString();
            } catch (JSONException e) { return "{}"; }
        }
        /** 단계별 바로 가기: store · about · dev · wifi · app · notif · grant */
        @JavascriptInterface public void shizukuOpen(String what) {
            main.post(() -> {
                Intent i;
                switch (what) {
                    case "store":
                        i = new Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=" + Shizu.PKG));
                        if (i.resolveActivity(getPackageManager()) == null) i = new Intent(Intent.ACTION_VIEW, Uri.parse(Shizu.DOWNLOAD));
                        break;
                    case "about": i = new Intent(Settings.ACTION_DEVICE_INFO_SETTINGS); break;
                    case "dev": i = new Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS); break;
                    case "wifi": i = new Intent(Settings.ACTION_WIFI_SETTINGS); break;
                    case "notif": i = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, Shizu.PKG); break;
                    case "app": i = getPackageManager().getLaunchIntentForPackage(Shizu.PKG); break;
                    case "grant": if (Shizu.running()) Shizu.request(REQ_SHIZUKU); return;
                    default: return;
                }
                if (i == null) return;
                try { startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
                catch (Exception e) { open(new Intent(Settings.ACTION_SETTINGS)); }
            });
        }
        // ───── 창 조절 막대 (다른 앱 위에 그리기 + Shizuku) ─────
        @JavascriptInterface public void barTest(String rect) {
            if (!selftest) return;
            startService(new Intent(MainActivity.this, WindowBarService.class).putExtra("test_rect", rect));
        }
        // ───── 윈도우처럼: 열린 앱 · 전원 · 파일 · 알림 · 빠른 설정 ─────
        @JavascriptInterface public String visibleApps() {
            // 내 컴퓨터 창(KEY)은 화면 쪽에서 PC 런처 꾸러미 이름으로 찾으므로 바꿔서 넘김
            try {
                String top = DexA11yService.topPkg;
                if (MyPcActivity.KEY.equals(top)) top = getPackageName();
                JSONArray l = new JSONArray();
                for (String v : DexA11yService.visible) l.put(MyPcActivity.KEY.equals(v) ? getPackageName() : v);
                return new JSONObject().put("a11y", DexA11yService.instance != null).put("top", top == null ? JSONObject.NULL : top).put("list", l).toString();
            } catch (JSONException e) { return "{}"; }
        }
        @JavascriptInterface public boolean global(String what) { return Win.global(what); }
        @JavascriptInterface public boolean hardKeyboard() { return hasHardKeyboard(); }
        /** 화면(태블릿 · 무선 TV · 모니터) 해상도 읽기: 실제 크기 · 바꾼 크기 · 밀도 */
        @JavascriptInterface public void displayRes(String id, int displayId) {
            async(id, () -> {
                JSONObject o = new JSONObject().put("display", displayId);
                if (!Shizu.granted()) return o.put("need", "shizuku");
                String out = Shizu.run("wm size -d " + displayId + "; wm density -d " + displayId, 3000);
                if (out == null) return o.put("ok", false);
                java.util.regex.Matcher m;
                if ((m = java.util.regex.Pattern.compile("Physical size: (\\d+)x(\\d+)").matcher(out)).find()) o.put("pw", Integer.parseInt(m.group(1))).put("ph", Integer.parseInt(m.group(2)));
                if ((m = java.util.regex.Pattern.compile("Override size: (\\d+)x(\\d+)").matcher(out)).find()) o.put("ow", Integer.parseInt(m.group(1))).put("oh", Integer.parseInt(m.group(2)));
                if ((m = java.util.regex.Pattern.compile("Physical density: (\\d+)").matcher(out)).find()) o.put("pd", Integer.parseInt(m.group(1)));
                if ((m = java.util.regex.Pattern.compile("Override density: (\\d+)").matcher(out)).find()) o.put("od", Integer.parseInt(m.group(1)));
                return o.put("ok", true);
            });
        }
        /** 화면 해상도 바꾸기 (w=0 이면 원래대로). 무선 송출 화면을 TV에 맞추는 데 씀 */
        @JavascriptInterface public void setDisplayRes(String id, int displayId, int w, int h, int dpi) {
            async(id, () -> {
                if (!Shizu.granted()) return new JSONObject().put("ok", false).put("need", "shizuku");
                if (w != 0 && (w < 640 || h < 360 || w > 7680 || h > 4320)) return new JSONObject().put("ok", false).put("error", "범위 밖");
                String cmd = (w == 0 ? "wm size reset -d " + displayId : "wm size " + w + "x" + h + " -d " + displayId)
                        + "; " + (dpi <= 0 ? "wm density reset -d " + displayId : "wm density " + dpi + " -d " + displayId) + "; echo done";
                String out = Shizu.run(cmd, 4000);
                return new JSONObject().put("ok", out != null && out.contains("done") && !out.toLowerCase(Locale.ROOT).contains("exception")).put("out", out == null ? "" : out);
            });
        }
        /** 키보드를 연결했을 때 화면 자판도 같이 띄울지 (모든 앱, Shizuku) */
        @JavascriptInterface public void imeHard(String id, boolean show) {
            prefs.edit().putBoolean(Kbd.PREF_SHOW, show).apply();
            async(id, () -> {
                String r = Kbd.apply(MainActivity.this);
                return new JSONObject().put("ok", "ok".equals(r)).put("need", "ok".equals(r) ? "" : "shizuku");
            });
        }
        /** 덜누름 PC 런처를 맨 앞으로 (다른 창들 뒤로 = 바탕화면 보기) */
        @JavascriptInterface public void toFront() {
            main.post(() -> { try { startActivity(new Intent(MainActivity.this, MainActivity.this.getClass()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)); } catch (Exception ignored) { } });
        }
        @JavascriptInterface public void setPref(String k, boolean on) { prefs.edit().putBoolean(k, on).apply(); }
        @JavascriptInterface public boolean getPref(String k, boolean def) { return prefs.getBoolean(k, def); }
        @JavascriptInterface public String fsRoots() { try { return Win.roots().toString(); } catch (Exception e) { return "{}"; } }
        @JavascriptInterface public void fsList(String id, String path) { async(id, () -> Win.list(path)); }
        @JavascriptInterface public void fsOp(String id, String json) { async(id, () -> Win.op(new JSONObject(json))); }
        @JavascriptInterface public boolean fsOpen(String path, boolean window) {
            try { return Win.open(MainActivity.this, path, window ? Win.windowOpts(MainActivity.this, boundsFor("center", displayId(), lastTbCss)) : null); }
            catch (Exception e) { return false; }
        }
        @JavascriptInterface public void fsShare(String json) { try { Win.share(MainActivity.this, new JSONArray(json)); } catch (Exception e) { Log.w(TAG, "share " + e); } }
        @JavascriptInterface public String notis() { try { return Win.notis(MainActivity.this).toString(); } catch (Exception e) { return "{}"; } }
        @JavascriptInterface public void notiOpen(String key) { worker.submit(() -> Win.notiOpen(key)); }
        @JavascriptInterface public void notiDismiss(String key) { worker.submit(() -> Win.notiDismiss(key)); }
        @JavascriptInterface public boolean dnd(boolean on) { return Win.setDnd(on); }
        @JavascriptInterface public String quick() { try { return Win.quick(MainActivity.this).toString(); } catch (Exception e) { return "{}"; } }
        @JavascriptInterface public void setVolume(int v) { Win.setVolume(MainActivity.this, v); }
        @JavascriptInterface public boolean setBright(int v) { return Win.setBright(MainActivity.this, v); }
        @JavascriptInterface public boolean setRotate(boolean on) { return Win.setRotate(MainActivity.this, on); }
        @JavascriptInterface public boolean torch() { return Win.toggleTorch(MainActivity.this); }
        @JavascriptInterface public void openPanel(String kind) { main.post(() -> open(Win.panel(MainActivity.this, kind))); }
        /** 갤럭시 '제한된 설정'으로 접근성을 못 켤 때 — Shizuku로 바로 켜기 */
        @JavascriptInterface public void a11yViaShizuku(String id) {
            async(id, () -> {
                if (!Shizu.granted()) return new JSONObject().put("ok", false).put("need", "shizuku");
                String pkg = getPackageName(), svc = pkg + "/" + DexA11yService.class.getName();
                String cmd = "appops set " + pkg + " ACCESS_RESTRICTED_SETTINGS allow 2>/dev/null; "
                        + "cur=$(settings get secure enabled_accessibility_services); "
                        + "case \"$cur\" in *" + svc + "*) ;; null|'') settings put secure enabled_accessibility_services " + svc + " ;; "
                        + "*) settings put secure enabled_accessibility_services \"$cur:" + svc + "\" ;; esac; "
                        + "settings put secure accessibility_enabled 1; echo done";
                String out = Shizu.run(cmd, 4000);
                return new JSONObject().put("ok", out != null && out.contains("done")).put("out", out == null ? "" : out);
            });
        }
        /** 알림 접근도 '제한된 설정'에 막힐 때 — Shizuku로 바로 켜기 */
        @JavascriptInterface public void notiViaShizuku(String id) {
            async(id, () -> {
                if (!Shizu.granted()) return new JSONObject().put("ok", false).put("need", "shizuku");
                String pkg = getPackageName();
                String out = Shizu.run("appops set " + pkg + " ACCESS_RESTRICTED_SETTINGS allow 2>/dev/null; cmd notification allow_listener "
                        + pkg + "/" + DexNotiService.class.getName() + "; echo done", 4000);
                return new JSONObject().put("ok", out != null && out.contains("done") && !out.toLowerCase(Locale.ROOT).contains("exception")).put("out", out == null ? "" : out);
            });
        }
        @JavascriptInterface public void openA11y() {
            main.post(() -> open(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        }
        @JavascriptInterface public boolean usageOk() { return WindowBarService.usageOk(MainActivity.this); }
        @JavascriptInterface public void requestUsage() { main.post(() -> open(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, Uri.parse("package:" + getPackageName())))); }
        @JavascriptInterface public void appDetails() { main.post(() -> open(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())))); }
        @JavascriptInterface public boolean overlayOk() { return Settings.canDrawOverlays(MainActivity.this); }
        @JavascriptInterface public void requestOverlay() {
            main.post(() -> open(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName()))));
        }
        @JavascriptInterface public void windowBars(boolean on) {
            prefs.edit().putBoolean(WindowBarService.PREF_ON, on).apply();
            WindowBarService.sync(MainActivity.this);
        }
        /** 안드로이드 자체 '데스크톱 창' 머리 막대 켜기 시도 (안드로이드 14~16, 기기마다 다름) */
        @JavascriptInterface public void systemCaption(String id, boolean on) {
            async(id, () -> {
                if (!Shizu.granted()) return new JSONObject().put("ok", false).put("need", "shizuku");
                String v = on ? "true" : "false";
                String out = Shizu.run("setprop persist.wm.debug.desktop_mode " + v + "; setprop persist.wm.debug.desktop_mode_2 " + v
                        + "; settings put global override_desktop_mode_features " + (on ? 1 : 0) + "; echo done", 4000);
                prefs.edit().putBoolean("sysCaption", on).apply();
                return new JSONObject().put("ok", out != null && out.contains("done")).put("out", out == null ? "" : out);
            });
        }
        // ───── TV 무선 연결 (무선 디스플레이 · Miracast) ─────
        @JavascriptInterface public void castSettings() {
            worker.submit(() -> {
                if (Shizu.granted()) Shizu.run("settings put global wifi_display_on 1", 2000);
                main.post(() -> {
                    String[] acts = {"android.settings.CAST_SETTINGS", "android.settings.WIFI_DISPLAY_SETTINGS"};
                    for (String a : acts) {
                        try { startActivity(new Intent(a).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return; } catch (Exception ignored) { }
                    }
                    String[][] comps = {
                            {"com.android.settings", "com.android.settings.Settings$WifiDisplaySettingsActivity"},
                            {"com.milink.service", "com.milink.ui.activity.ScreeningConnectActivity"},
                            {"com.android.settings", "com.android.settings.wfd.WifiDisplaySettings"}};
                    for (String[] c : comps) {
                        try { startActivity(new Intent().setClassName(c[0], c[1]).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return; } catch (Exception ignored) { }
                    }
                    push("cast:none");
                });
            });
        }
        @JavascriptInterface public void openDevOptions() {
            main.post(() -> {
                if (MainActivity.this.global(Settings.Global.DEVELOPMENT_SETTINGS_ENABLED) == 1) open(new Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS));
                else open(new Intent(Settings.ACTION_DEVICE_INFO_SETTINGS)); // 빌드 번호를 일곱 번 눌러 개발자 옵션 켜기
            });
        }
        @JavascriptInterface public void exitLauncher() { main.post(MainActivity.this::exitLauncher); }
        /** 바탕화면 링크 바로가기 (http · https만) */
        @JavascriptInterface public void openUrl(String u) {
            if (u == null || !(u.startsWith("https://") || u.startsWith("http://"))) return;
            main.post(() -> open(new Intent(Intent.ACTION_VIEW, Uri.parse(u))));
        }
        @JavascriptInterface public void askHome() { main.post(() -> ensureHome(true)); }
        @JavascriptInterface public void openHomeSettings() { main.post(() -> open(new Intent(Settings.ACTION_HOME_SETTINGS))); }
        @JavascriptInterface public void openSettings() { main.post(() -> open(new Intent(Settings.ACTION_SETTINGS))); }
        @JavascriptInterface public void appInfo(String pkg) { main.post(() -> open(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + pkg)))); }
        @JavascriptInterface public void uninstall(String pkg) { main.post(() -> open(new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + pkg)))); }
        @JavascriptInterface public void save(String k, String v) { prefs.edit().putString(k, v).apply(); }
        @JavascriptInterface public String load(String k) { return prefs.getString(k, ""); }
        @JavascriptInterface public void log(String s) { Log.i(SELFTEST_TAG, s); }
    }
}

package com.daesinnam.dex;

import android.annotation.SuppressLint;
import android.content.Intent;
import android.content.res.AssetManager;
import android.content.res.Configuration;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.ViewGroup;
import android.webkit.ConsoleMessage;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.activity.ComponentActivity;
import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.webkit.JavaScriptReplyProxy;
import androidx.webkit.WebMessageCompat;
import androidx.webkit.WebViewAssetLoader;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.InputStream;
import java.util.Collections;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 내 컴퓨터 창 (0.8.5): 덜누름 내 컴퓨터(1.0.1)를 PC 런처 안에 넣은 것. 따로 설치하지 않아도 바탕화면 · 작업 표시줄 · ⊞+E로 열림.
 * PC 런처에서는 압축(ZIP) 만들기 · 풀기가 더 있어요(MyPcFiles.zip · unzip).
 *
 * 화면은 assets/mypc/(index.html · pc.css · pc.js)이고, 파일 읽기·옮기기는 MyPcFiles.java가 합니다.
 * 화면과는 DeskAndroid 메시지로 주고받습니다: {id, method, args} → {id, result}, 앱 → 화면은 {push:…}.
 */
public class MyPcActivity extends ComponentActivity {
    private static final String TAG = "MyPc";
    private static final String APP_ORIGIN = "https://appassets.androidplatform.net";
    private static final String INDEX = APP_ORIGIN + "/assets/mypc/index.html";

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService fsIo = Executors.newFixedThreadPool(2);
    private FrameLayout root;
    private WebView web;
    private JavaScriptReplyProxy pageProxy;
    private boolean selftest;
    private boolean pageReady;
    private String pendingOpen;
    /** 창 막대 · 작업 표시줄이 "PC 런처 화면"과 "내 컴퓨터 창"을 구분하는 데 씀(같은 앱 안이라 앱 이름이 같아서) */
    static volatile int shown;
    static volatile MyPcActivity last;
    static final String KEY = "com.daesinnam.dex:mypc";

    /** 창 막대의 닫기: 내 컴퓨터 창 닫기 */
    static void closeNow() { MyPcActivity a = last; if (a != null) a.runOnUiThread(a::finishAndRemoveTask); }

    /** 안드로이드 8~10의 저장공간 권한 창 (11 이상은 "모든 파일 접근 허용" 설정 화면) */
    private final ActivityResultLauncher<String[]> askStorage =
            registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(), r -> push("resume", null));

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setTitle(getString(R.string.mypc_name));
        last = this;
        selftest = BuildConfig.DEBUG && getIntent() != null && getIntent().hasExtra("pc.selftest");
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        root = new FrameLayout(this);
        root.setBackgroundColor(night() ? 0xFF272727 : 0xFFFBFBFB);
        try {
            web = new WebView(this);
        } catch (Throwable t) { // 기기의 WebView(Android System WebView)를 쓸 수 없음 — 앱을 끄지 않고 안내
            Log.e(TAG, "WebView를 만들지 못함", t);
            TextView tv = new TextView(this);
            tv.setPadding(48, 96, 48, 48);
            tv.setTextSize(16);
            tv.setText("화면을 그리는 구성 요소(Android System WebView)를 쓸 수 없습니다.\nPlay 스토어에서 'Android System WebView'를 업데이트한 뒤 다시 열어 주세요.\n\n" + t);
            setContentView(tv);
            return;
        }
        web.setBackgroundColor(night() ? 0xFF272727 : 0xFFFBFBFB);
        root.addView(web, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(root);
        applyBars();
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout() | WindowInsetsCompat.Type.ime());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return WindowInsetsCompat.CONSUMED;
        });

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setSupportZoom(false);
        s.setTextZoom(100);

        WebViewAssetLoader loader = new WebViewAssetLoader.Builder()
                .addPathHandler("/assets/", this::serveAsset)
                .addPathHandler("/thumb/", p -> { WebResourceResponse r = MyPcFiles.thumb(p); return r != null ? r : notFound(); })
                .build();
        web.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                WebResourceResponse r = loader.shouldInterceptRequest(request.getUrl());
                return r != null ? r : notFound();
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return !"appassets.androidplatform.net".equals(request.getUrl().getHost());
            }

            @Override
            public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
                // 화면 그리는 쪽이 꺼져도 앱 전체가 꺼지지 않게: 새 화면으로 다시 엶
                Log.w(TAG, "화면 다시 띄움 crash=" + detail.didCrash());
                if (selftest) Log.i("PC_SELFTEST", "FAIL renderer gone crash=" + detail.didCrash());
                recreate();
                return true;
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onConsoleMessage(ConsoleMessage m) {
                Log.i(TAG + "Console", m.messageLevel() + " " + m.message() + " (" + m.sourceId() + ":" + m.lineNumber() + ")");
                return true;
            }
        });
        if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
            WebViewCompat.addWebMessageListener(web, "DeskAndroid", Collections.singleton(APP_ORIGIN), this::onMessage);
        }

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                // 화면이 먼저: 열린 상자 닫기 · 고른 것 풀기 · 뒤 폴더로. 더 갈 데가 없으면 화면이 "exit"을 부름
                if (pageProxy == null) finish();
                else push("back", null);
            }
        });

        pendingOpen = openTarget(getIntent());
        StringBuilder q = new StringBuilder();
        if (selftest) q.append("selftest");
        if (pendingOpen != null) q.append(q.length() > 0 ? "&" : "").append("open=").append(Uri.encode(pendingOpen));
        web.loadUrl(INDEX + (q.length() > 0 ? "?" + q : ""));
    }

    /** 바로 가기: mypc://open/down · mypc://open/recent, PC 런처에서 폴더를 지정해 열 때는 extra "mypc.path" */
    private static String openTarget(Intent i) {
        if (i == null) return null;
        String p0 = i.getStringExtra("mypc.path");
        if (p0 != null && (p0.equals("down") || p0.equals("recent") || p0.startsWith("/storage/"))) return p0;
        if (i.getData() == null) return null;
        Uri u = i.getData();
        if (!"mypc".equals(u.getScheme())) return null;
        String p = u.getPath();
        if (p == null) return null;
        p = p.replace("/", "");
        return p.equals("down") || p.equals("recent") ? p : null;
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        String t = openTarget(intent);
        if (t == null) return;
        try {
            push("open", new JSONObject().put("to", t));
        } catch (JSONException ignored) {
        }
    }

    private boolean night() {
        return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
    }

    /** 위·아래 막대 글씨색을 화면 색(밝은/어두운)에 맞춤 */
    private void applyBars() {
        boolean dark = night();
        WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView()).setAppearanceLightStatusBars(!dark);
        WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView()).setAppearanceLightNavigationBars(!dark);
        if (root != null) root.setBackgroundColor(dark ? 0xFF272727 : 0xFFFBFBFB);
    }

    @Override
    public void onConfigurationChanged(@NonNull Configuration c) {
        super.onConfigurationChanged(c);
        applyBars();
        push("theme", null);
    }

    @Override
    protected void onStart() { super.onStart(); shown++; last = this; }

    @Override
    protected void onStop() { shown = Math.max(0, shown - 1); super.onStop(); }

    @Override
    protected void onResume() {
        super.onResume();
        if (pageReady) push("resume", null); // 설정에서 "모든 파일 접근"을 켜고 돌아왔을 때 다시 읽기
    }

    @Override
    protected void onDestroy() {
        fsIo.shutdownNow();
        if (web != null) {
            web.stopLoading();
            web.destroy();
        }
        super.onDestroy();
    }

    // ---------- 화면 ↔ 앱 ----------
    private void onMessage(@NonNull WebView view, @NonNull WebMessageCompat message, @NonNull Uri origin,
                           boolean isMainFrame, @NonNull JavaScriptReplyProxy proxy) {
        if (!isMainFrame || message.getData() == null) return;
        pageProxy = proxy;
        try {
            JSONObject m = new JSONObject(message.getData());
            if (m.has("log")) {
                Log.i(selftest ? "PC_SELFTEST" : TAG, m.optString("log"));
                return;
            }
            int id = m.optInt("id");
            String method = m.optString("method");
            JSONArray a = m.optJSONArray("args");
            if (a == null) a = new JSONArray();
            final JSONArray args = a;
            if (method.startsWith("fs")) {
                fsIo.execute(() -> reply(id, safe(() -> fs(method, args))));
            } else if ("ready".equals(method)) {
                pageReady = true;
                reply(id, new JSONObject().put("dark", night()).put("version", BuildConfig.VERSION_NAME).put("selftest", selftest));
            } else if ("exit".equals(method)) {
                reply(id, true);
                main.post(this::finishAndRemoveTask);
            } else {
                reply(id, new JSONObject().put("error", "모르는 요청: " + method));
            }
        } catch (JSONException e) {
            Log.w(TAG, "잘못된 메시지", e);
        }
    }

    private interface Call {
        Object run() throws Exception;
    }

    private Object safe(Call c) {
        try {
            return c.run();
        } catch (Throwable e) { // 오류(Error)도 잡아 앱이 꺼지지 않게
            Log.w(TAG, "요청 실패", e);
            try {
                return new JSONObject().put("error", String.valueOf(e.getMessage()));
            } catch (JSONException x) {
                return JSONObject.NULL;
            }
        }
    }

    private void reply(int id, Object result) {
        main.post(() -> {
            if (pageProxy == null) return;
            try {
                pageProxy.postMessage(new JSONObject().put("id", id).put("result", result).toString());
            } catch (JSONException ignored) {
            }
        });
    }

    private void push(String what, JSONObject data) {
        main.post(() -> {
            if (pageProxy == null) return;
            try {
                JSONObject m = new JSONObject().put("push", what);
                if (data != null) m.put("data", data);
                pageProxy.postMessage(m.toString());
            } catch (JSONException ignored) {
            }
        });
    }

    private Object fs(String method, JSONArray a) throws Exception {
        switch (method) {
            case "fsRoots":
                return MyPcFiles.roots(this);
            case "fsAccess":
                return MyPcFiles.access(this);
            case "fsAsk": // 권한 받기
                if (MyPcFiles.granted(this)) return true;
                if (android.os.Build.VERSION.SDK_INT >= 30) return MyPcFiles.openAllFilesSetting(this);
                main.post(() -> askStorage.launch(new String[]{android.Manifest.permission.READ_EXTERNAL_STORAGE, android.Manifest.permission.WRITE_EXTERNAL_STORAGE}));
                return true;
            case "fsList":
                return MyPcFiles.list(this, a.getString(0));
            case "fsSearch":
                return MyPcFiles.search(a.getString(0), a.getString(1), a.optInt(2, 400));
            case "fsRecent":
                return MyPcFiles.recent(a.optInt(0, 40));
            case "fsQuick": // 빠른 찾기 목록(종류별 · 자주 쓰는 곳, 개수 포함)
                return MyPcFiles.quick(this);
            case "fsCategory": // 종류 또는 자주 쓰는 곳 하나의 파일들(최신순)
                return MyPcFiles.category(this, a.getString(0), a.optInt(1, 800));
            case "fsOpen":
                return MyPcFiles.open(this, a.getString(0), a.optBoolean(1, false));
            case "fsShare":
                return MyPcFiles.share(this, a.getJSONArray(0));
            case "fsMkdir":
                return MyPcFiles.mkdir(this, a.getString(0), a.getString(1));
            case "fsRename":
                return MyPcFiles.rename(this, a.getString(0), a.getString(1));
            case "fsDelete":
                return MyPcFiles.delete(this, a.getJSONArray(0));
            case "fsPaste":
                return MyPcFiles.paste(this, a.getJSONArray(0), a.getString(1), a.optBoolean(2, false));
            case "fsZip": // 압축하기: [고른 경로들], 저장할 폴더, 이름
                return MyPcFiles.zip(this, a.getJSONArray(0), a.getString(1), a.optString(2, ""));
            case "fsUnzip": // 압축 풀기: zip 경로, 풀 폴더, 여기에(true) / 새 폴더에(false)
                return MyPcFiles.unzip(this, a.getString(0), a.optString(1, ""), a.optBoolean(2, false));
            case "fsProps":
                return MyPcFiles.props(a.getString(0));
            case "fsTestSeed":
                if (!selftest) throw new IllegalStateException("점검 전용");
                return MyPcFiles.testSeed();
            default:
                throw new IllegalArgumentException("모르는 요청: " + method);
        }
    }

    // ---------- 화면 파일 ----------
    private WebResourceResponse serveAsset(@NonNull String path) {
        if (path.contains("..") || !path.startsWith("mypc/")) return notFound();
        try {
            InputStream in = getAssets().open(path, AssetManager.ACCESS_STREAMING);
            String ext = path.substring(path.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
            String mime = MIME.containsKey(ext) ? MIME.get(ext) : "application/octet-stream";
            boolean text = mime.startsWith("text/") || mime.endsWith("svg+xml");
            Map<String, String> h = new HashMap<>();
            h.put("Cache-Control", "no-cache");
            return new WebResourceResponse(mime, text ? "utf-8" : null, 200, "OK", h, in);
        } catch (Exception e) {
            return notFound();
        }
    }

    private static final Map<String, String> MIME = new HashMap<>();

    static {
        MIME.put("html", "text/html");
        MIME.put("css", "text/css");
        MIME.put("js", "text/javascript");
        MIME.put("svg", "image/svg+xml");
        MIME.put("png", "image/png");
    }

    private static WebResourceResponse notFound() {
        return new WebResourceResponse("text/plain", "utf-8", 404, "Not Found", new HashMap<>(), new java.io.ByteArrayInputStream(new byte[0]));
    }
}

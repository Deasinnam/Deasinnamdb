package com.daesinnam.work;

import android.annotation.SuppressLint;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.res.AssetManager;
import android.net.Uri;
import android.os.Bundle;
import android.view.ViewGroup;
import android.webkit.MimeTypeMap;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.Toast;

import androidx.activity.ComponentActivity;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.webkit.JavaScriptReplyProxy;
import androidx.webkit.WebMessageCompat;
import androidx.webkit.WebViewAssetLoader;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.util.Collections;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * 덜누름 워크 첫 화면: 문서·사진·동영상 편집 중 하나를 고르거나, 파일을 열면 형식에 맞는 편집기로 보냅니다.
 * 화면은 assets/work/ (HTML), 앱과는 WorkAndroid 메시지로 주고받습니다.
 */
public class HomeActivity extends ComponentActivity {
    private static final String APP_ORIGIN = "https://appassets.androidplatform.net";
    private static final String HOME = APP_ORIGIN + "/assets/work/index.html";
    private WebView web;

    private final ActivityResultLauncher<String[]> pick =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), this::openPicked);

    @Override
    protected void onResume() {
        super.onResume();
        askFileAccessOnce();
    }

    /** 1.0.18: 처음 한 번 "파일 접근 허용"을 안내 (다운로드·SD카드 문서를 원래 자리에 바로 저장하려면 필요) */
    private void askFileAccessOnce() {
        if (FileAccess.hasAllFiles(this)) return;
        android.content.SharedPreferences p = getSharedPreferences("work.ui", MODE_PRIVATE);
        if (p.getBoolean("askedFileAccess", false)) return;
        p.edit().putBoolean("askedFileAccess", true).apply();
        new android.app.AlertDialog.Builder(this)
                .setTitle("파일 접근 허용")
                .setMessage("다운로드 폴더·내장 메모리·SD카드에 있는 문서를 원래 자리에서 바로 고쳐 저장하려면 "
                        + "\"모든 파일에 대한 접근\"을 켜 주세요.\n\n"
                        + "파일은 기기 밖으로 보내지 않아요. 나중에 저장할 때 다시 물어볼 수도 있어요.")
                .setPositiveButton("허용하러 가기", (d, w) -> FileAccess.request(this, 40))
                .setNegativeButton("나중에", null)
                .show();
    }

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        FrameLayout root = new FrameLayout(this);
        web = new WebView(this);
        root.addView(web, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(root);
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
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
        WebViewAssetLoader loader = new WebViewAssetLoader.Builder().addPathHandler("/assets/", this::serveAsset).build();
        web.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                WebResourceResponse r = loader.shouldInterceptRequest(request.getUrl());
                if (r == null && "appassets.androidplatform.net".equals(request.getUrl().getHost())) return notFound();
                return r;
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri url = request.getUrl();
                if ("appassets.androidplatform.net".equals(url.getHost())) return false;
                if ("https".equals(url.getScheme()) || "http".equals(url.getScheme())) {
                    try {
                        startActivity(new Intent(Intent.ACTION_VIEW, url));
                    } catch (ActivityNotFoundException ignored) {
                    }
                }
                return true;
            }
        });
        if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
            WebViewCompat.addWebMessageListener(web, "WorkAndroid", Collections.singleton(APP_ORIGIN), this::onMessage);
        }
        web.loadUrl(HOME);
    }

    @Override
    protected void onDestroy() {
        if (web != null) web.destroy();
        super.onDestroy();
    }

    private void onMessage(@NonNull WebView view, @NonNull WebMessageCompat message, @NonNull Uri origin,
                           boolean isMainFrame, @NonNull JavaScriptReplyProxy proxy) {
        if (!isMainFrame || message.getData() == null) return;
        try {
            JSONObject m = new JSONObject(message.getData());
            String go = m.optString("go");
            switch (go) {
                case "office": startActivity(new Intent(this, OfficeActivity.class)); break;
                case "photo": startActivity(new Intent(this, PhotoActivity.class)); break;
                case "film": startActivity(new Intent(this, FilmActivity.class)); break;
                case "light": startActivity(new Intent(this, LightActivity.class)); break;
                case "sound": startActivity(new Intent(this, SoundActivity.class)); break;
                case "open": pick.launch(new String[]{"*/*"}); break;
                default: break;
            }
        } catch (JSONException | ActivityNotFoundException ignored) {
        }
    }

    /** 고른 파일을 형식에 맞는 편집기로 */
    private void openPicked(Uri uri) {
        if (uri == null) return;
        try {
            getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        } catch (SecurityException e) {
            try {
                getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (SecurityException ignored) {
            }
        }
        Class<?> target = editorFor(getContentResolver().getType(uri), uri.getLastPathSegment());
        Intent i = new Intent(Intent.ACTION_VIEW, uri, this, target)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                        | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try {
            startActivity(i);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, "이 파일을 열 편집기를 찾지 못했습니다", Toast.LENGTH_SHORT).show();
        }
    }

    private static final java.util.Set<String> RAW = new java.util.HashSet<>(java.util.Arrays.asList(
            "dng", "cr2", "cr3", "crw", "nef", "nrw", "arw", "srf", "sr2", "raf", "rw2", "rwl", "orf", "pef", "srw", "3fr", "iiq", "x3f", "erf", "mrw", "kdc", "dcr"));

    static Class<?> editorFor(String mime, String name) {
        String m = mime == null ? "" : mime.toLowerCase(Locale.ROOT);
        String n = name == null ? "" : name.toLowerCase(Locale.ROOT);
        String ext = n.contains(".") ? n.substring(n.lastIndexOf('.') + 1) : "";
        // 녹음 편집: 소리 파일 · SoundCraft 세션 (동영상 편집도 소리를 다루지만, 소리만 고르면 녹음 편집이 알맞음)
        if (m.startsWith("audio/") || ext.equals("scraftz") || ext.equals("scraft") || ext.equals("mid") || ext.equals("midi")) return SoundActivity.class;
        // 사진 정리: 카메라 RAW (보관함 · 현상)
        if (RAW.contains(ext) || m.equals("image/x-adobe-dng")) return LightActivity.class;
        if (m.startsWith("video/") || ext.equals("fcproj") || ext.equals("mxf")) return FilmActivity.class;
        if (m.startsWith("image/") || ext.equals("psd") || ext.equals("pcproj")) return PhotoActivity.class;
        if (m.isEmpty() || m.equals("application/octet-stream")) {
            String guess = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
            if (guess != null && !guess.equals("application/octet-stream")) return editorFor(guess, null);
        }
        return OfficeActivity.class;
    }

    private WebResourceResponse serveAsset(@NonNull String path) {
        if (path.contains("..") || !path.startsWith("work/")) return notFound();
        try {
            InputStream in = getAssets().open(path, AssetManager.ACCESS_STREAMING);
            String ext = path.substring(path.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
            String mime = MIME.containsKey(ext) ? MIME.get(ext) : "application/octet-stream";
            boolean text = mime.startsWith("text/") || mime.endsWith("javascript") || mime.endsWith("json") || mime.endsWith("svg+xml");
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
        MIME.put("txt", "text/plain");
        MIME.put("json", "application/json");
        MIME.put("md", "text/plain");
    }

    private static WebResourceResponse notFound() {
        return new WebResourceResponse("text/plain", "utf-8", 404, "Not Found", Collections.emptyMap(), new ByteArrayInputStream(new byte[0]));
    }
}

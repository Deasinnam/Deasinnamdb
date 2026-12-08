package com.daesinnam.pen;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;
import android.util.Base64;
import android.util.Log;
import android.webkit.ConsoleMessage;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import androidx.webkit.WebViewAssetLoader;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** 노트 목록 (앱 아이콘으로 여는 첫 화면): 새 노트, PDF 불러오기, 이름 바꾸기 · 지우기 · PDF로 내보내기 */
public class LibraryActivity extends Activity {
    static final String TAG = "PenLibrary";
    private static final int REQ_IMPORT = 11, REQ_EXPORT = 12, REQ_SELFTEST = 13;
    private static final String ORIGIN = "https://appassets.androidplatform.net";

    private WebView web;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private String exportId;
    boolean selftest;

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        selftest = BuildConfig.DEBUG && getIntent().getBooleanExtra("pen.selftest", false);
        web = new WebView(this);
        web.setBackgroundColor(0xFF0F1222);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setTextZoom(100);
        WebViewAssetLoader loader = new WebViewAssetLoader.Builder()
                .addPathHandler("/assets/", new WebViewAssetLoader.AssetsPathHandler(this)).build();
        web.setWebViewClient(new WebViewClient() {
            @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) { return loader.shouldInterceptRequest(r.getUrl()); }
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) { return !"appassets.androidplatform.net".equals(r.getUrl().getHost()); }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onConsoleMessage(ConsoleMessage m) { Log.i(TAG + "Console", m.message() + " (" + m.lineNumber() + ")"); return true; }
        });
        web.addJavascriptInterface(new Bridge(), "Android");
        setContentView(web);
        web.loadUrl(ORIGIN + "/assets/ui/index.html");
        if (selftest) main.postDelayed(() -> new SelfTest(this).library(), 1500);
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    void refresh() { if (web != null) web.evaluateJavascript("window.refresh && refresh()", null); }

    void openNote(String id) { startActivity(new Intent(this, EditorActivity.class).putExtra(EditorActivity.EXTRA_ID, id)); }

    void openNoteForTest(String id, String mode) {
        startActivityForResult(new Intent(this, EditorActivity.class).putExtra(EditorActivity.EXTRA_ID, id).putExtra("pen.selftest", mode), REQ_SELFTEST);
    }

    Runnable afterSelftestEditor;

    private void toast(String msg) {
        main.post(() -> web.evaluateJavascript("window.toast && toast(" + JSONObject.quote(msg) + ")", null));
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_SELFTEST) { if (afterSelftestEditor != null) main.post(afterSelftestEditor); return; }
        if (res != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        if (req == REQ_IMPORT) {
            toast("PDF를 불러오는 중…");
            io.execute(() -> {
                try {
                    Notebook nb = Notebook.importPdf(this, uri, displayName(uri));
                    main.post(() -> { refresh(); openNote(nb.id()); });
                } catch (Exception e) {
                    Log.w(TAG, "import " + e);
                    toast("PDF를 열지 못했어요 (암호가 걸린 PDF는 열 수 없어요)");
                }
            });
        } else if (req == REQ_EXPORT && exportId != null) {
            String id = exportId;
            toast("PDF로 내보내는 중…");
            io.execute(() -> {
                Notebook nb = Notebook.open(this, id);
                PdfSource pdf = null;
                try (OutputStream out = getContentResolver().openOutputStream(uri)) {
                    if ("pdf".equals(nb.kind())) pdf = new PdfSource(nb.pdfFile());
                    List<List<Stroke>> pages = new ArrayList<>();
                    for (int i = 0; i < nb.pageCount(); i++) pages.add(nb.loadStrokes(i));
                    int n = Exporter.writePdf(nb, pdf, pages, out);
                    toast(n + "쪽을 PDF로 저장했어요");
                } catch (Exception e) {
                    Log.w(TAG, "export " + e);
                    toast("내보내지 못했어요");
                } finally {
                    if (pdf != null) pdf.close();
                }
            });
        }
    }

    private String displayName(Uri uri) {
        try (Cursor c = getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                String n = c.getString(0);
                if (n != null) return n.replaceAll("(?i)\\.pdf$", "");
            }
        } catch (Exception ignored) { }
        return "PDF";
    }

    static String thumbData(Notebook nb) {
        File f = nb.thumbFile();
        if (!f.isFile() || f.length() > 600_000) return "";
        try (FileInputStream in = new FileInputStream(f)) {
            byte[] b = new byte[(int) f.length()];
            int off = 0, r;
            while (off < b.length && (r = in.read(b, off, b.length - off)) > 0) off += r;
            return "data:image/png;base64," + Base64.encodeToString(b, Base64.NO_WRAP);
        } catch (Exception e) { return ""; }
    }

    private final class Bridge {
        @JavascriptInterface
        public String list() {
            JSONArray a = new JSONArray();
            for (Notebook nb : Notebook.list(LibraryActivity.this)) {
                try {
                    a.put(new JSONObject().put("id", nb.id()).put("title", nb.title()).put("kind", nb.kind())
                            .put("pages", nb.pageCount()).put("modified", nb.modified()).put("paper", nb.paper())
                            .put("thumb", thumbData(nb)));
                } catch (Exception ignored) { }
            }
            return a.toString();
        }

        @JavascriptInterface
        public String create(String title, String paper, String color) {
            try {
                Notebook nb = Notebook.create(LibraryActivity.this, title, paper, color);
                if (!selftest) main.post(() -> openNote(nb.id()));
                return nb.id();
            } catch (Exception e) {
                Log.w(TAG, "create " + e);
                return "";
            }
        }

        @JavascriptInterface
        public void open(String id) { main.post(() -> openNote(id)); }

        @JavascriptInterface
        public void importPdf() {
            main.post(() -> {
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/pdf");
                try { startActivityForResult(i, REQ_IMPORT); } catch (Exception e) { toast("파일을 고를 수 없어요"); }
            });
        }

        @JavascriptInterface
        public boolean rename(String id, String title) {
            Notebook nb = Notebook.open(LibraryActivity.this, id);
            if (nb == null || title == null || title.trim().isEmpty()) return false;
            try { nb.setTitle(title.trim()); return true; } catch (Exception e) { return false; }
        }

        @JavascriptInterface
        public boolean remove(String id) {
            Notebook nb = Notebook.open(LibraryActivity.this, id);
            if (nb == null) return false;
            nb.delete();
            return true;
        }

        @JavascriptInterface
        public void exportPdf(String id) {
            Notebook nb = Notebook.open(LibraryActivity.this, id);
            if (nb == null) return;
            exportId = id;
            main.post(() -> {
                Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                        .setType("application/pdf").putExtra(Intent.EXTRA_TITLE, nb.title() + ".pdf");
                try { startActivityForResult(i, REQ_EXPORT); } catch (Exception e) { toast("저장할 곳을 고를 수 없어요"); }
            });
        }

        @JavascriptInterface
        public String version() { return BuildConfig.VERSION_NAME; }

        @JavascriptInterface
        public void log(String s) { Log.i("PEN_SELFTEST", s); }
    }
}

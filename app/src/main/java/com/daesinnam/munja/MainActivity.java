package com.daesinnam.munja;

import android.Manifest;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ContentValues;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.provider.Settings;
import android.util.Log;
import android.view.View;
import android.view.WindowInsets;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 덜누름 문자 정리: 휴대폰에 있는 문자를 골라 엑셀 파일로 만듭니다.
 * 화면은 assets/ui (WebView, window.App), 문자 읽기는 SmsReader, 나누기는 Parser, 엑셀은 Report · Xlsx.
 * 인터넷 권한이 없어 문자가 휴대폰 밖으로 나가지 않습니다.
 */
public class MainActivity extends Activity {
    static final String TAG = "DeolnureumMunja";
    private static final String MIME = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
    private static final int REQ_PERM = 1, REQ_CREATE = 2;

    private WebView web;
    private final ExecutorService work = Executors.newSingleThreadExecutor();
    private volatile int loadSeq;
    private volatile List<Msg> loaded = new ArrayList<>();   // 고른 기간의 문자 전부
    private volatile List<Msg> picked = new ArrayList<>();   // 그중 화면에 보이는(엑셀에 넣을) 문자
    private volatile List<Msg> bank = new ArrayList<>();     // 입출금 화면에 보이는 문자
    private List<Msg> toSave;
    private boolean toSaveBank;
    private volatile Uri saved;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        int bg = getColor(R.color.bg);
        web = new WebView(this);
        web.setBackgroundColor(bg);
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(bg);
        root.addView(web, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
        // 안드로이드 15부터 화면 끝까지 그리므로 상태 표시줄 · 내비게이션 막대 · 자판만큼 비움
        root.setOnApplyWindowInsetsListener((v, in) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets s = in.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                v.setPadding(s.left, s.top, s.right, s.bottom);
                return WindowInsets.CONSUMED;
            }
            v.setPadding(in.getSystemWindowInsetLeft(), in.getSystemWindowInsetTop(), in.getSystemWindowInsetRight(), in.getSystemWindowInsetBottom());
            return in.consumeSystemWindowInsets();
        });
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowContentAccess(false);
        s.setSupportZoom(false);
        web.setOverScrollMode(View.OVER_SCROLL_NEVER);
        web.addJavascriptInterface(new Bridge(), "App");
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) { return true; }
        });
        boolean test = BuildConfig.DEBUG && getIntent() != null && getIntent().getBooleanExtra("munja.selftest", false);
        web.loadUrl("file:///android_asset/ui/index.html" + (test ? "?selftest" : ""));
    }

    @Override protected void onResume() { super.onResume(); permission(false); }

    @Override
    protected void onDestroy() {
        loadSeq++;
        work.shutdown();
        web.destroy();
        super.onDestroy();
    }

    private boolean canRead() { return checkSelfPermission(Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED; }

    private void permission(boolean refused) {
        send("onPermission", obj("sms", canRead(), "refused", refused, "sdk", Build.VERSION.SDK_INT));
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] results) {
        if (req == REQ_PERM) permission(!canRead());
    }

    @Override
    protected void onActivityResult(int req, int result, Intent data) {
        if (req != REQ_CREATE) return;
        final List<Msg> list = toSave;
        toSave = null;
        if (result != RESULT_OK || data == null || data.getData() == null || list == null) { send("onSaveCancelled", new JSONObject()); return; }
        final Uri u = data.getData();
        final boolean only = toSaveBank;
        work.execute(() -> {
            try { write(u, list, only); done(u, "고른 폴더", list.size()); }
            catch (IOException | RuntimeException e) { failed(e); }
        });
    }

    private void write(Uri u, List<Msg> list, boolean only) throws IOException {
        try (OutputStream o = getContentResolver().openOutputStream(u, "w")) {
            if (o == null) throw new IOException("열 수 없음");
            Xlsx.write(o, only ? Report.buildBank(list) : Report.build(list));
        }
        // 저장했다고 알리기 전에, 파일이 정말 엑셀(zip)로 쓰였는지 앞부분을 다시 읽어 확인
        try (java.io.InputStream in = getContentResolver().openInputStream(u)) {
            if (in == null || in.read() != 'P' || in.read() != 'K') throw new IOException("파일이 비어 있음");
        }
    }

    private void done(Uri u, String where, int n) {
        saved = u;
        send("onSaved", obj("where", where, "count", n));
        if (BuildConfig.DEBUG) Log.i("MUNJA_SELFTEST", "SAVED " + n + " " + where);
    }

    private void failed(Exception e) {
        Log.e(TAG, "저장 실패", e);
        send("onSaveFailed", obj("why", String.valueOf(e.getMessage())));
    }

    private void send(String fn, JSONObject o) {
        String js = "window." + fn + "&&" + fn + "(" + o.toString().replace("\u2028", "\\u2028").replace("\u2029", "\\u2029") + ")";
        runOnUiThread(() -> { if (!isDestroyed()) web.evaluateJavascript(js, null); });
    }

    private static JSONObject obj(Object... kv) {
        JSONObject o = new JSONObject();
        try { for (int i = 0; i < kv.length; i += 2) o.put((String) kv[i], kv[i + 1]); } catch (JSONException ignored) { }
        return o;
    }

    private static JSONObject json(Msg m) {
        JSONObject o = obj("t", m.time, "who", m.who(), "sent", m.sent, "cat", m.cat, "body", (m.subject.isEmpty() ? "" : m.subject + "\n") + m.body);
        try {
            if (m.pay != null) { o.put("type", m.pay.type); o.put("place", m.pay.place); o.put("amount", m.pay.amount); o.put("foreign", m.pay.foreign); }
        } catch (JSONException ignored) { }
        return o;
    }

    private static boolean hit(Msg m, String word) {
        if (word.isEmpty()) return true;
        String digits = word.replaceAll("[^0-9]", "");
        return m.who().toLowerCase(Locale.ROOT).contains(word) || m.body.toLowerCase(Locale.ROOT).contains(word) || m.subject.toLowerCase(Locale.ROOT).contains(word)
                || (digits.length() >= 3 && word.matches("[0-9 +-]+") && SmsReader.key(m.number).contains(digits));
    }

    /** 화면(ui.js)이 부르는 기능. 화면 쪽 스레드가 아니므로 무거운 일은 work 에서. */
    private final class Bridge {
        @JavascriptInterface
        public void ask() {
            runOnUiThread(() -> requestPermissions(new String[]{Manifest.permission.READ_SMS, Manifest.permission.READ_CONTACTS}, REQ_PERM));
        }

        @JavascriptInterface
        public void check() { runOnUiThread(() -> permission(false)); }

        @JavascriptInterface
        public void settings() {
            runOnUiThread(() -> startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", getPackageName(), null))));
        }

        /** 기간 안의 문자를 새로 읽음 */
        @JavascriptInterface
        public void load(String from, String to) {
            final int seq = ++loadSeq;
            final long a = Long.parseLong(from), b = Long.parseLong(to);
            work.execute(() -> {
                if (seq != loadSeq) return;
                try {
                    List<Msg> r = new SmsReader(MainActivity.this).read(a, b, new SmsReader.Progress() {
                        @Override public void at(int d, int n) { send("onProgress", obj("done", d, "total", n)); }
                        @Override public boolean cancelled() { return seq != loadSeq; }
                    });
                    if (seq != loadSeq) return;
                    loaded = r;
                    send("onLoaded", obj("seq", seq));
                } catch (RuntimeException e) {
                    Log.e(TAG, "문자를 읽지 못함", e);
                    if (seq == loadSeq) send("onLoadFailed", obj("why", String.valueOf(e.getMessage())));
                }
            });
        }

        /** 읽어 둔 문자에서 조건에 맞는 것만 고름. 종류별 건수도 함께 알려 줌 */
        @JavascriptInterface
        public void filter(String json, int limit) {
            work.execute(() -> {
                try {
                    JSONObject q = new JSONObject(json);
                    Set<String> off = new HashSet<>();
                    JSONArray x = q.getJSONArray("off");
                    for (int i = 0; i < x.length(); i++) off.add(x.getString(i));
                    boolean sent = q.getBoolean("sent");
                    String word = q.getString("word").trim().toLowerCase(Locale.ROOT);
                    JSONObject counts = new JSONObject();
                    List<Msg> r = new ArrayList<>();
                    long[] sum = new long[4];
                    for (Msg m : loaded) {
                        if (m.sent && !sent) continue;
                        if (!hit(m, word)) continue;
                        counts.put(m.cat, counts.optInt(m.cat) + 1);
                        if (off.contains(m.cat)) continue;
                        r.add(m);
                        if (m.pay != null && m.pay.amount != null) {
                            if (Parser.APPROVE.equals(m.pay.type)) sum[0] += m.pay.amount;
                            else if (Parser.CANCEL.equals(m.pay.type)) sum[0] -= m.pay.amount;
                            else if (Parser.IN.equals(m.pay.type)) sum[1] += m.pay.amount;
                            else if (Parser.OUT.equals(m.pay.type)) sum[2] += m.pay.amount;
                        }
                    }
                    picked = r;
                    JSONArray list = new JSONArray();
                    for (int i = 0; i < r.size() && i < limit; i++) list.put(json(r.get(i)));
                    send("onList", obj("counts", counts, "total", r.size(), "list", list, "card", sum[0], "in", sum[1], "out", sum[2]));
                } catch (JSONException e) { Log.e(TAG, "고르기 실패", e); }
            });
        }

        /** 입금 · 출금만. account 가 비어 있으면 모든 계좌 */
        @JavascriptInterface
        public void bank(String text, String account) {
            work.execute(() -> {
                String word = text.trim().toLowerCase(Locale.ROOT);
                Set<String> accounts = new java.util.TreeSet<>();
                List<Msg> r = new ArrayList<>();
                for (Msg m : loaded) {
                    if (m.pay == null || !m.pay.bank()) continue;
                    String a = (m.pay.issuer + " " + m.pay.account).trim();
                    accounts.add(a);
                    if ((account.isEmpty() || account.equals(a)) && hit(m, word)) r.add(m);
                }
                bank = r;
                JSONArray rows = new JSONArray();
                for (Msg m : r) rows.put(obj("t", m.time, "in", Parser.IN.equals(m.pay.type), "amount", m.pay.amount, "balance", m.pay.balance == null ? JSONObject.NULL : m.pay.balance,
                        "place", m.pay.place, "account", (m.pay.issuer + " " + m.pay.account).trim()));
                send("onBank", obj("rows", rows, "accounts", new JSONArray(accounts)));
            });
        }

        /** 고른 문자를 엑셀로. 안드로이드 10부터는 바로 다운로드 폴더에, 그 아래는 저장할 곳을 물어봄 */
        @JavascriptInterface
        public void save(boolean only) {
            work.execute(() -> {
                final List<Msg> list = only ? bank : picked;
                final String file = (only ? "입출금_" : "문자정리_") + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.KOREA).format(new Date()) + ".xlsx";
                if (Build.VERSION.SDK_INT < 29) {
                    runOnUiThread(() -> {
                        toSave = list; toSaveBank = only;
                        try {
                            startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(MIME).putExtra(Intent.EXTRA_TITLE, file), REQ_CREATE);
                        } catch (ActivityNotFoundException e) { toSave = null; failed(e); }
                    });
                    return;
                }
                Uri u = null;
                try {
                    ContentValues v = new ContentValues();
                    v.put(MediaStore.Downloads.DISPLAY_NAME, file);
                    v.put(MediaStore.Downloads.MIME_TYPE, MIME);
                    v.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/덜누름 문자 정리");
                    v.put(MediaStore.Downloads.IS_PENDING, 1);
                    u = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
                    if (u == null) throw new IOException("파일을 만들 수 없음");
                    write(u, list, only);
                    v = new ContentValues();
                    v.put(MediaStore.Downloads.IS_PENDING, 0);
                    getContentResolver().update(u, v, null, null);
                    done(u, "다운로드 › 덜누름 문자 정리 › " + file, list.size());
                } catch (IOException | RuntimeException e) {
                    if (u != null) try { getContentResolver().delete(u, null, null); } catch (RuntimeException ignored) { }   // 쓰다 만 파일 치우기
                    failed(e);
                }
            });
        }

        @JavascriptInterface
        public void open() {
            final Uri u = saved;
            if (u == null) return;
            runOnUiThread(() -> {
                try { startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(u, MIME).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)); }
                catch (ActivityNotFoundException e) { send("onNoViewer", new JSONObject()); }
            });
        }

        @JavascriptInterface
        public void share() {
            final Uri u = saved;
            if (u == null) return;
            runOnUiThread(() -> {
                Intent i = new Intent(Intent.ACTION_SEND).setType(MIME).putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                i.setClipData(ClipData.newRawUri("", u));
                startActivity(Intent.createChooser(i, "엑셀 파일 보내기"));
            });
        }
    }
}

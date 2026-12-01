package com.daesinnam.installer;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity implements InstallReceiver.Listener {
    static final String TAG = "DNR_INST";
    private static final int GREEN = 0xFF126E56, INK = 0xFF1F2328, DIM = 0xFF5F6670, LINE = 0xFFE3E6EA;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final List<Catalog.App> apps = Catalog.apps();
    private final Map<String, String> progress = new HashMap<>();
    private LinearLayout list, permCard;
    private TextView status;
    private String busy;          // 지금 설치 중인 앱
    private boolean loaded, selftest;
    private String auto;          // 점검용: 이 앱을 자동으로 설치

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        selftest = getIntent().getBooleanExtra("selftest", false);
        auto = getIntent().getStringExtra("auto");
        getWindow().setStatusBarColor(Color.WHITE);
        if (Build.VERSION.SDK_INT >= 23) getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(0xFFF6F7F9);
        FrameLayout frame = new FrameLayout(this);
        sv.addView(frame);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(20), dp(24), dp(20), dp(40));
        FrameLayout.LayoutParams cp = new FrameLayout.LayoutParams(Math.min(getResources().getDisplayMetrics().widthPixels, dp(760)), -2);
        cp.gravity = Gravity.CENTER_HORIZONTAL;
        frame.addView(col, cp);

        col.addView(text("덜누름 설치 도우미", 26, INK, true));
        TextView sub = text("덜누름 앱을 내려받아 바로 설치하고 업데이트해요.", 15, DIM, false);
        sub.setPadding(0, dp(4), 0, dp(16));
        col.addView(sub);

        permCard = card();
        col.addView(permCard);

        LinearLayout why = card();
        why.addView(text("왜 여기서 설치하나요?", 16, INK, true));
        why.addView(gap(text("브라우저나 파일 앱으로 설치한 앱은 갤럭시 등에서 접근성 · 알림 접근이 '제한된 설정'으로 막혀요. "
                + "이 도우미로 설치하면 그 제한에 잘 걸리지 않아요.\n"
                + "이미 깔린 앱이 막혀 있으면 [다시 설치]를 누르세요. 그래도 '제한됨'이면 [지우기] 뒤 [설치]하세요 — 이때는 그 앱의 설정이 지워져요.", 14, DIM, false), 6));
        col.addView(why);

        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(0, dp(8), 0, dp(8));
        status = text("앱 목록을 불러오는 중…", 14, DIM, false);
        bar.addView(status, new LinearLayout.LayoutParams(0, -2, 1));
        Button re = button("새로 고침", false);
        re.setOnClickListener(v -> load());
        bar.addView(re);
        col.addView(bar);

        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        col.addView(list);

        TextView foot = text("버전 " + BuildConfig.VERSION_NAME + " · 내려받는 곳: github.com/" + Catalog.REPO + " 릴리스", 12, DIM, false);
        foot.setPadding(0, dp(16), 0, 0);
        col.addView(foot);

        setContentView(sv);
        InstallReceiver.listener = this;
        load();
    }

    @Override
    protected void onResume() {
        super.onResume();
        InstallReceiver.listener = this;
        render();
    }

    @Override
    protected void onDestroy() {
        if (InstallReceiver.listener == this) InstallReceiver.listener = null;
        worker.shutdownNow();
        super.onDestroy();
    }

    private void load() {
        status.setText("앱 목록을 불러오는 중…");
        worker.submit(() -> {
            try {
                Catalog.resolve(apps);
                int n = 0;
                for (Catalog.App a : apps) if (a.found()) n++;
                int found = n;
                main.post(() -> {
                    loaded = true;
                    status.setText("내려받을 수 있는 앱 " + found + "개 · " + new SimpleDateFormat("HH:mm", Locale.KOREA).format(new Date()) + " 확인");
                    render();
                    if (selftest) Log.i(TAG, "INST READY found=" + found + "/" + apps.size());
                    if (auto != null) { String p = auto; auto = null; for (Catalog.App a : apps) if (a.pkg.equals(p)) start(a); }
                });
            } catch (Exception e) {
                Log.w(TAG, "INST ERR load " + e);
                main.post(() -> status.setText("앱 목록을 못 불러왔어요 — 인터넷 연결을 확인하고 [새로 고침]을 눌러 주세요 (" + e.getMessage() + ")"));
            }
        });
    }

    private boolean canInstall() { return getPackageManager().canRequestPackageInstalls(); }

    private void askInstallPermission() {
        try { startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + getPackageName()))); }
        catch (Exception e) { startActivity(new Intent(Settings.ACTION_SECURITY_SETTINGS)); }
    }

    private void render() {
        if (list == null) return;
        permCard.removeAllViews();
        permCard.setVisibility(canInstall() ? View.GONE : View.VISIBLE);
        if (!canInstall()) {
            permCard.addView(text("먼저 설치 허용이 필요해요", 16, 0xFF9A3412, true));
            permCard.addView(gap(text("설정에서 '덜누름 설치 도우미'의 [이 출처 허용]을 켜 주세요. 한 번만 하면 돼요.", 14, DIM, false), 4));
            Button go = button("허용하러 가기", true);
            go.setOnClickListener(v -> askInstallPermission());
            permCard.addView(gap(go, 10));
        }
        list.removeAllViews();
        for (Catalog.App a : apps) list.addView(row(a));
    }

    private View row(Catalog.App a) {
        LinearLayout c = card();
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(text(a.name, 18, INK, true));
        if (a.preview) {
            TextView t = text("미리보기", 12, 0xFF7C3AED, true);
            t.setPadding(dp(8), dp(2), dp(8), dp(2));
            GradientDrawable g = new GradientDrawable();
            g.setColor(0xFFF1EBFF);
            g.setCornerRadius(dp(10));
            t.setBackground(g);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.leftMargin = dp(8);
            head.addView(t, lp);
        }
        c.addView(head);
        c.addView(text(a.what, 13, DIM, false));

        PackageInfo pi = installed(a.pkg);
        String src = pi == null ? null : source(a.pkg);
        boolean mine = getPackageName().equals(src);
        boolean newer = false;
        if (pi != null && a.found()) {
            if (a.version != null && pi.versionName != null) newer = Catalog.compare(a.version, pi.versionName) > 0;
            else newer = a.updatedAt > pi.lastUpdateTime + 120000;
        }
        StringBuilder s = new StringBuilder();
        if (pi == null) s.append("설치 안 됨");
        else {
            s.append("설치됨 ").append(pi.versionName == null ? "" : pi.versionName);
            s.append(mine ? " · 도우미로 설치" : " · 다른 곳에서 설치(제한될 수 있음)");
        }
        if (!loaded) s.append(" · 확인 중…");
        else if (!a.found()) s.append(" · 받을 파일 없음");
        else {
            s.append("\n받을 버전 ").append(a.version == null ? "최신 빌드" : a.version)
                    .append(" · ").append(String.format(Locale.KOREA, "%.1fMB", a.size / 1048576.0))
                    .append(" · ").append(new SimpleDateFormat("M월 d일 HH:mm", Locale.KOREA).format(new Date(a.updatedAt)));
            if (newer) s.append(" · 새 버전 있음");
        }
        TextView st = text(s.toString(), 13, newer ? GREEN : DIM, newer);
        st.setPadding(0, dp(6), 0, 0);
        c.addView(st);
        String pr = progress.get(a.pkg);
        if (pr != null) c.addView(gap(text(pr, 13, GREEN, true), 4));

        LinearLayout btns = new LinearLayout(this);
        btns.setPadding(0, dp(10), 0, 0);
        if (a.found()) {
            String label = pi == null ? "설치" : newer ? "업데이트" : "다시 설치";
            Button b = button(label, pi == null || newer || !mine);
            b.setEnabled(busy == null);
            b.setOnClickListener(v -> start(a));
            btns.addView(b);
        }
        if (pi != null) {
            Intent open = getPackageManager().getLaunchIntentForPackage(a.pkg);
            if (open != null) {
                Button o = button("열기", false);
                o.setOnClickListener(v -> startActivity(open));
                btns.addView(o, margin());
            }
            Button d = button("지우기", false);
            d.setEnabled(busy == null);
            d.setOnClickListener(v -> startActivity(new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + a.pkg))));
            btns.addView(d, margin());
        }
        if (btns.getChildCount() > 0) c.addView(btns);
        return c;
    }

    private void start(Catalog.App a) {
        if (busy != null) return;
        if (!canInstall()) { toast("먼저 [허용하러 가기]에서 설치를 허용해 주세요"); askInstallPermission(); return; }
        busy = a.pkg;
        progress.put(a.pkg, "내려받는 중…");
        render();
        worker.submit(() -> {
            try {
                File f = Installer.download(this, a, (done, total) -> main.post(() -> {
                    progress.put(a.pkg, total > 0 ? String.format(Locale.KOREA, "내려받는 중… %d%%", done * 100 / total) : "내려받는 중…");
                    render();
                }));
                main.post(() -> { progress.put(a.pkg, "설치하는 중… 확인 창이 뜨면 [설치]를 눌러 주세요"); render(); });
                Installer.install(this, a, f);
                if (selftest) Log.i(TAG, "INST COMMIT " + a.pkg);
            } catch (Exception e) {
                Log.w(TAG, "INST ERR " + a.pkg + " " + e);
                main.post(() -> done(a.pkg, false, String.valueOf(e.getMessage())));
            }
        });
    }

    @Override
    public void done(String pkg, boolean ok, String msg) {
        main.post(() -> {
            if (pkg != null && pkg.equals(busy)) busy = null;
            progress.remove(pkg);
            toast(msg);
            render();
            new File(new File(getCacheDir(), "apk"), pkg + ".apk").delete();
        });
    }

    // ───────── 작은 도구들 ─────────
    private PackageInfo installed(String pkg) {
        try { return getPackageManager().getPackageInfo(pkg, 0); } catch (PackageManager.NameNotFoundException e) { return null; }
    }

    private String source(String pkg) {
        try {
            if (Build.VERSION.SDK_INT >= 30) return getPackageManager().getInstallSourceInfo(pkg).getInstallingPackageName();
            return getPackageManager().getInstallerPackageName(pkg);
        } catch (Exception e) { return null; }
    }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }

    private int dp(int v) { return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics())); }

    private TextView text(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setLineSpacing(0, 1.2f);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private <T extends View> T gap(T v, int top) { v.setPadding(v.getPaddingLeft(), dp(top), v.getPaddingRight(), v.getPaddingBottom()); return v; }

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(18), dp(16), dp(18), dp(16));
        GradientDrawable g = new GradientDrawable();
        g.setColor(Color.WHITE);
        g.setCornerRadius(dp(14));
        g.setStroke(dp(1), LINE);
        c.setBackground(g);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(12);
        c.setLayoutParams(lp);
        return c;
    }

    private Button button(String s, boolean primary) {
        Button b = new Button(this);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        b.setTextColor(primary ? Color.WHITE : GREEN);
        b.setMinHeight(dp(44));
        b.setPadding(dp(18), 0, dp(18), 0);
        GradientDrawable g = new GradientDrawable();
        g.setColor(primary ? GREEN : Color.WHITE);
        g.setCornerRadius(dp(22));
        if (!primary) g.setStroke(dp(1), GREEN);
        b.setBackground(g);
        b.setStateListAnimator(null);
        return b;
    }

    private LinearLayout.LayoutParams margin() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.leftMargin = dp(8);
        return lp;
    }
}

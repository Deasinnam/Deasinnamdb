package com.daesinnam.pen;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.PopupWindow;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** 노트 편집 화면: 위쪽 줄(뒤로 · 제목 · 실행 취소 · 페이지 · 더보기), 도구 줄(펜 · 지우개 · 올가미 · 검색 · 색), 필기 화면 */
public class EditorActivity extends Activity implements InkView.Listener {
    static final String TAG = "PenEditor";
    static final String EXTRA_ID = "note";
    private static final int REQ_EXPORT = 21;

    static final int[] PEN_COLORS = {0xFF111111, 0xFF1C4FD8, 0xFFE03131, 0xFF2B8A3E, 0xFFF08C00, 0xFF7048E8, 0xFF868E96, 0xFFFFFFFF};
    static final int[] HL_COLORS = {0xFFFFE066, 0xFF8CE99A, 0xFFFCC2D7, 0xFFA5D8FF, 0xFFFFC078};
    static final String[] TOOL_NAMES = {"만년필", "볼펜", "연필", "형광펜", "마커"};
    static final float[] DEFAULT_WIDTH = {3.2f, 2.4f, 2.6f, 22f, 7f};
    static final float[][] WIDTH_RANGE = {{0.8f, 14f}, {0.8f, 12f}, {0.8f, 12f}, {8f, 50f}, {3f, 26f}};

    Notebook nb;
    PdfSource pdf;
    InkView ink;
    final List<List<Stroke>> pages = new ArrayList<>();
    private final Set<Integer> dirty = new HashSet<>();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    SharedPreferences prefs;

    private TextView titleView, pageLabel;
    private IconView undoBtn, redoBtn;
    private final IconView[] toolBtns = new IconView[8];   // 0~4 펜, 5 지우개, 6 올가미, 7 검색
    private LinearLayout swatchRow;
    private LinearLayout selBar;
    private int lastPen = Stroke.FOUNTAIN;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("pen", MODE_PRIVATE);
        nb = Notebook.open(this, getIntent().getStringExtra(EXTRA_ID));
        if (nb == null) { Toast.makeText(this, "노트를 열 수 없어요", Toast.LENGTH_SHORT).show(); finish(); return; }
        if ("pdf".equals(nb.kind())) {
            try { pdf = new PdfSource(nb.pdfFile()); } catch (Exception e) { Log.w(TAG, "pdf " + e); }
        }
        for (int i = 0; i < nb.pageCount(); i++) pages.add(nb.loadStrokes(i));
        buildUi();
        ink.setNotebook(nb, pdf, pages);
        applyPrefs();
        selectTool(prefs.getInt("tool", Stroke.FOUNTAIN));
        if (BuildConfig.DEBUG && getIntent().hasExtra("pen.selftest")) {
            String mode = getIntent().getStringExtra("pen.selftest");
            main.postDelayed(() -> new SelfTest(this).run(mode), 1500);
        }
    }

    float dp(float v) { return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()); }

    // ---------- 화면 만들기 ----------

    private void buildUi() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(InkView.DESK);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        root.addView(col, new FrameLayout.LayoutParams(-1, -1));

        // 위쪽 줄
        LinearLayout top = bar();
        IconView back = IconView.path(this, IconView.BACK, "뒤로");
        back.setOnClickListener(v -> finish());
        top.addView(back, btn());
        titleView = new TextView(this);
        titleView.setTextColor(0xFFF1F3F9);
        titleView.setTextSize(17);
        titleView.setSingleLine(true);
        titleView.setEllipsize(android.text.TextUtils.TruncateAt.END);
        titleView.setText(nb.title());
        titleView.setPadding((int) dp(6), 0, (int) dp(6), 0);
        titleView.setOnClickListener(v -> renameDialog());
        top.addView(titleView, new LinearLayout.LayoutParams(0, -2, 1));
        undoBtn = IconView.path(this, IconView.UNDO, "실행 취소");
        undoBtn.setOnClickListener(v -> ink.undo());
        redoBtn = IconView.path(this, IconView.REDO, "다시 실행");
        redoBtn.setOnClickListener(v -> ink.redo());
        IconView add = IconView.path(this, IconView.ADD, "페이지 추가");
        add.setOnClickListener(v -> addPage());
        IconView more = IconView.path(this, IconView.MORE, "더보기");
        more.setOnClickListener(this::moreMenu);
        top.addView(undoBtn, btn());
        top.addView(redoBtn, btn());
        top.addView(add, btn());
        top.addView(more, btn());
        col.addView(top, new LinearLayout.LayoutParams(-1, (int) dp(52)));

        // 도구 줄
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        hs.setBackgroundColor(0xFF141724);
        LinearLayout tools = new LinearLayout(this);
        tools.setGravity(Gravity.CENTER_VERTICAL);
        tools.setPadding((int) dp(6), 0, (int) dp(6), 0);
        for (int t = 0; t < 5; t++) {
            final int tool = t;
            toolBtns[t] = IconView.pen(this, t, TOOL_NAMES[t]);
            toolBtns[t].setOnClickListener(v -> { if (ink.tool == tool) widthPopup(v); else selectTool(tool); });
            tools.addView(toolBtns[t], btn(50));
        }
        tools.addView(divider());
        toolBtns[5] = IconView.simple(this, 2, "지우개");
        toolBtns[5].setOnClickListener(v -> { if (ink.tool == InkView.TOOL_ERASER) eraserPopup(v); else selectTool(InkView.TOOL_ERASER); });
        toolBtns[6] = IconView.simple(this, 3, "올가미");
        toolBtns[6].setOnClickListener(v -> selectTool(InkView.TOOL_LASSO));
        toolBtns[7] = IconView.path(this, IconView.SEARCH, "동그라미 검색");
        toolBtns[7].setOnClickListener(v -> { selectTool(InkView.TOOL_SEARCH); toast("찾고 싶은 부분에 동그라미를 그려 보세요"); });
        for (int i = 5; i < 8; i++) tools.addView(toolBtns[i], btn(50));
        tools.addView(divider());
        swatchRow = new LinearLayout(this);
        swatchRow.setGravity(Gravity.CENTER_VERTICAL);
        tools.addView(swatchRow);
        hs.addView(tools);
        col.addView(hs, new LinearLayout.LayoutParams(-1, (int) dp(56)));

        ink = new InkView(this);
        ink.listener = this;
        col.addView(ink, new LinearLayout.LayoutParams(-1, 0, 1));

        // 선택 메뉴 (올가미로 고른 뒤)
        selBar = new LinearLayout(this);
        selBar.setPadding((int) dp(4), (int) dp(2), (int) dp(4), (int) dp(2));
        GradientDrawable g = new GradientDrawable();
        g.setColor(0xF0262B3F);
        g.setCornerRadius(dp(14));
        selBar.setBackground(g);
        selBar.setElevation(dp(6));
        selBar.addView(selButton("색 바꾸기", v -> ink.recolorSelection(currentPenColor())));
        selBar.addView(selButton("복사", v -> ink.duplicateSelection()));
        selBar.addView(selButton("지우기", v -> ink.deleteSelection()));
        selBar.addView(selButton("검색", v -> ink.searchSelection()));
        selBar.addView(selButton("✕", v -> ink.clearSelection()));
        selBar.setVisibility(View.GONE);
        root.addView(selBar, new FrameLayout.LayoutParams(-2, (int) dp(46)));

        pageLabel = new TextView(this);
        pageLabel.setTextColor(0xFFE8EAF2);
        pageLabel.setTextSize(13);
        pageLabel.setPadding((int) dp(10), (int) dp(4), (int) dp(10), (int) dp(4));
        GradientDrawable pg = new GradientDrawable();
        pg.setColor(0xB0141724);
        pg.setCornerRadius(dp(12));
        pageLabel.setBackground(pg);
        FrameLayout.LayoutParams pl = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.END);
        pl.setMargins(0, 0, (int) dp(14), (int) dp(14));
        root.addView(pageLabel, pl);
        onPage(0, nb.pageCount());

        setContentView(root);
    }

    private LinearLayout bar() {
        LinearLayout l = new LinearLayout(this);
        l.setGravity(Gravity.CENTER_VERTICAL);
        l.setBackgroundColor(0xFF141724);
        l.setPadding((int) dp(4), 0, (int) dp(4), 0);
        return l;
    }

    private LinearLayout.LayoutParams btn() { return btn(46); }

    private LinearLayout.LayoutParams btn(int sizeDp) { return new LinearLayout.LayoutParams((int) dp(sizeDp), (int) dp(sizeDp)); }

    private View divider() {
        View v = new View(this);
        v.setBackgroundColor(0x33FFFFFF);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams((int) dp(1), (int) dp(30));
        lp.setMargins((int) dp(6), 0, (int) dp(6), 0);
        v.setLayoutParams(lp);
        return v;
    }

    private Button selButton(String text, View.OnClickListener l) {
        Button b = new Button(this, null, android.R.attr.borderlessButtonStyle);
        b.setText(text);
        b.setTextColor(0xFFF1F3F9);
        b.setTextSize(14);
        b.setAllCaps(false);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setPadding((int) dp(12), 0, (int) dp(12), 0);
        b.setOnClickListener(l);
        return b;
    }

    // ---------- 도구 · 색 · 굵기 ----------

    void selectTool(int t) {
        if (t < 0 || (t > Stroke.MARKER && t < InkView.TOOL_ERASER) || t > InkView.TOOL_SEARCH) t = Stroke.FOUNTAIN;
        if (t != InkView.TOOL_LASSO) ink.clearSelection();
        ink.tool = t;
        if (t <= Stroke.MARKER) {
            lastPen = t;
            ink.penColor = colorOf(t);
            ink.penWidth = widthOf(t);
        }
        prefs.edit().putInt("tool", t).apply();
        for (int i = 0; i < 8; i++) {
            int ti = i < 5 ? i : InkView.TOOL_ERASER + (i - 5);
            toolBtns[i].setActive(ti == t);
        }
        buildSwatches();
    }

    int colorOf(int tool) { return prefs.getInt("color_" + tool, tool == Stroke.HIGHLIGHTER ? HL_COLORS[0] : PEN_COLORS[0]); }
    float widthOf(int tool) { return prefs.getFloat("width_" + tool, DEFAULT_WIDTH[tool]); }
    int currentPenColor() { return colorOf(lastPen); }

    private void buildSwatches() {
        swatchRow.removeAllViews();
        int pen = ink.tool <= Stroke.MARKER ? ink.tool : lastPen;
        int[] palette = pen == Stroke.HIGHLIGHTER ? HL_COLORS : PEN_COLORS;
        int cur = colorOf(pen);
        for (int c : palette) {
            IconView v = IconView.simple(this, 4, "색");
            v.swatch = c;
            v.setActive(c == cur);
            v.setOnClickListener(x -> {
                prefs.edit().putInt("color_" + pen, c).apply();
                if (ink.sel != null) ink.recolorSelection(c);
                if (ink.tool > Stroke.MARKER && ink.sel == null) selectTool(pen);
                ink.penColor = c;
                buildSwatches();
            });
            swatchRow.addView(v, btn(42));
        }
        for (int t = 0; t < 5; t++) { toolBtns[t].penColor = colorOf(t); toolBtns[t].invalidate(); }
    }

    private void widthPopup(View anchor) {
        int t = ink.tool;
        LinearLayout box = popupBox();
        TextView label = popupLabel(TOOL_NAMES[t] + " 굵기");
        box.addView(label);
        SeekBar sb = new SeekBar(this);
        float[] range = WIDTH_RANGE[t];
        sb.setMax(100);
        sb.setProgress(Math.round((widthOf(t) - range[0]) / (range[1] - range[0]) * 100));
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean u) {
                float w = range[0] + (range[1] - range[0]) * p / 100f;
                prefs.edit().putFloat("width_" + t, w).apply();
                ink.penWidth = w;
                label.setText(TOOL_NAMES[t] + " 굵기 " + String.format(java.util.Locale.KOREA, "%.1f", w));
            }
            @Override public void onStartTrackingTouch(SeekBar s) { }
            @Override public void onStopTrackingTouch(SeekBar s) { }
        });
        box.addView(sb, new LinearLayout.LayoutParams((int) dp(240), -2));
        showPopup(anchor, box);
    }

    private void eraserPopup(View anchor) {
        LinearLayout box = popupBox();
        box.addView(popupLabel("지우개"));
        RadioGroup rg = new RadioGroup(this);
        RadioButton whole = radio("획 지우개 (닿은 획 전체)"), part = radio("부분 지우개 (닿은 부분만)");
        rg.addView(whole);
        rg.addView(part);
        (ink.eraserPartial ? part : whole).setChecked(true);
        rg.setOnCheckedChangeListener((g, id) -> {
            ink.eraserPartial = id == part.getId();
            prefs.edit().putBoolean("eraserPartial", ink.eraserPartial).apply();
        });
        box.addView(rg);
        TextView sz = popupLabel("크기");
        box.addView(sz);
        SeekBar sb = new SeekBar(this);
        sb.setMax(40);
        sb.setProgress(Math.round(ink.eraserDp - 6));
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean u) { ink.eraserDp = 6 + p; prefs.edit().putFloat("eraserDp", ink.eraserDp).apply(); }
            @Override public void onStartTrackingTouch(SeekBar s) { }
            @Override public void onStopTrackingTouch(SeekBar s) { }
        });
        box.addView(sb, new LinearLayout.LayoutParams((int) dp(240), -2));
        showPopup(anchor, box);
    }

    private LinearLayout popupBox() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding((int) dp(16), (int) dp(12), (int) dp(16), (int) dp(12));
        GradientDrawable g = new GradientDrawable();
        g.setColor(0xFF262B3F);
        g.setCornerRadius(dp(14));
        box.setBackground(g);
        return box;
    }

    private TextView popupLabel(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextColor(0xFFF1F3F9);
        t.setTextSize(14);
        t.setPadding(0, (int) dp(4), 0, (int) dp(4));
        return t;
    }

    private RadioButton radio(String s) {
        RadioButton r = new RadioButton(this);
        r.setText(s);
        r.setTextColor(0xFFF1F3F9);
        r.setId(View.generateViewId());
        return r;
    }

    private void showPopup(View anchor, View content) {
        PopupWindow w = new PopupWindow(content, ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, true);
        w.setElevation(dp(8));
        w.setOutsideTouchable(true);
        w.showAsDropDown(anchor, 0, (int) dp(4));
    }

    // ---------- 설정 ----------

    private void applyPrefs() {
        ink.penOnly = prefs.getBoolean("penOnly", true);
        ink.shapeAssist = prefs.getBoolean("shapeAssist", true);
        ink.buttonAction = prefs.getString("buttonAction", "eraser");
        ink.eraserPartial = prefs.getBoolean("eraserPartial", false);
        ink.eraserDp = prefs.getFloat("eraserDp", 14);
    }

    private void settingsDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding((int) dp(22), (int) dp(8), (int) dp(22), 0);
        Switch penOnly = new Switch(this);
        penOnly.setText("펜으로만 쓰기 (손가락은 화면 이동 · 확대)");
        penOnly.setChecked(ink.penOnly);
        Switch shape = new Switch(this);
        shape.setText("도형 자동 보정 (그린 뒤 잠깐 멈추면 반듯하게)");
        shape.setChecked(ink.shapeAssist);
        box.addView(penOnly);
        box.addView(shape);
        TextView l = new TextView(this);
        l.setText("펜 옆 단추를 누른 채 쓰면");
        l.setPadding(0, (int) dp(14), 0, (int) dp(4));
        box.addView(l);
        RadioGroup rg = new RadioGroup(this);
        String[] keys = {"eraser", "lasso", "search", "none"};
        String[] names = {"지우개", "올가미", "동그라미 검색", "아무것도 안 함 (지금 펜 그대로)"};
        for (int i = 0; i < keys.length; i++) {
            RadioButton r = new RadioButton(this);
            r.setText(names[i]);
            r.setId(1000 + i);
            r.setChecked(keys[i].equals(ink.buttonAction));
            rg.addView(r);
        }
        box.addView(rg);
        TextView tip = new TextView(this);
        tip.setText("두 손가락으로 톡: 실행 취소 · 세 손가락으로 톡: 다시 실행\n펜 뒤쪽 지우개(지원하는 펜)는 언제나 지우개예요.");
        tip.setPadding(0, (int) dp(12), 0, 0);
        box.addView(tip);
        new AlertDialog.Builder(this)
                .setTitle("설정")
                .setView(box)
                .setPositiveButton("확인", (d, w) -> {
                    int id = rg.getCheckedRadioButtonId();
                    prefs.edit().putBoolean("penOnly", penOnly.isChecked()).putBoolean("shapeAssist", shape.isChecked())
                            .putString("buttonAction", id >= 1000 && id < 1004 ? keys[id - 1000] : "eraser").apply();
                    applyPrefs();
                })
                .setNegativeButton("취소", null)
                .show();
    }

    // ---------- 페이지 · 메뉴 ----------

    private void addPage() {
        try {
            saveDirtyNow();
            int at = nb.addPage(ink.currentPage());
            pages.add(at, new ArrayList<>());
            dirtyShift();
            ink.clearHistory();
            ink.relayout();
            ink.scrollToPage(at);
            toast((at + 1) + "쪽을 추가했어요");
        } catch (Exception e) { toast("페이지를 추가하지 못했어요"); }
    }

    private void deletePage() {
        if (nb.pageCount() <= 1) { toast("마지막 한 쪽은 지울 수 없어요"); return; }
        int p = ink.currentPage();
        new AlertDialog.Builder(this).setMessage((p + 1) + "쪽을 지울까요? 이 쪽의 필기도 함께 지워져요.")
                .setPositiveButton("지우기", (d, w) -> {
                    try {
                        saveDirtyNow();
                        nb.removePage(p);
                        pages.remove(p);
                        dirtyShift();
                        ink.clearHistory();
                        ink.relayout();
                        ink.scrollToPage(Math.min(p, nb.pageCount() - 1));
                    } catch (Exception e) { toast("지우지 못했어요"); }
                })
                .setNegativeButton("취소", null).show();
    }

    /** 페이지 번호가 바뀌면 저장할 목록도 새로 (지금 내용을 모두 저장해 둔 뒤라 비워도 됨) */
    private void dirtyShift() { dirty.clear(); }

    private void moreMenu(View anchor) {
        PopupMenu m = new PopupMenu(this, anchor);
        m.getMenu().add(0, 1, 0, "다음에 페이지 추가");
        m.getMenu().add(0, 2, 0, "이 페이지 지우기");
        if (!"pdf".equals(nb.kind())) m.getMenu().add(0, 3, 0, "종이 바꾸기");
        m.getMenu().add(0, 4, 0, "PDF로 내보내기");
        m.getMenu().add(0, 5, 0, "이 페이지 그림으로 공유");
        m.getMenu().add(0, 6, 0, "설정");
        m.setOnMenuItemClickListener(it -> {
            switch (it.getItemId()) {
                case 1: addPage(); break;
                case 2: deletePage(); break;
                case 3: paperDialog(); break;
                case 4: exportPdf(); break;
                case 5: sharePage(); break;
                case 6: settingsDialog(); break;
                default:
            }
            return true;
        });
        m.show();
    }

    private void paperDialog() {
        String[] keys = {"blank", "lined", "grid", "dot"};
        String[] names = {"무지", "줄", "모눈", "점"};
        new AlertDialog.Builder(this).setTitle("종이")
                .setItems(names, (d, w) -> {
                    try { nb.setPaper(keys[w], nb.paperColor()); ink.requestScene(); } catch (Exception ignored) { }
                }).show();
    }

    private void renameDialog() {
        EditText e = new EditText(this);
        e.setText(nb.title());
        e.setSelectAllOnFocus(true);
        new AlertDialog.Builder(this).setTitle("노트 이름").setView(e)
                .setPositiveButton("확인", (d, w) -> {
                    String t = e.getText().toString().trim();
                    if (t.isEmpty()) return;
                    try { nb.setTitle(t); titleView.setText(t); } catch (Exception ignored) { }
                })
                .setNegativeButton("취소", null).show();
    }

    private void exportPdf() {
        saveDirtyNow();
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("application/pdf").putExtra(Intent.EXTRA_TITLE, nb.title() + ".pdf");
        try { startActivityForResult(i, REQ_EXPORT); } catch (Exception e) { toast("저장할 곳을 고를 수 없어요"); }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_EXPORT && res == RESULT_OK && data != null && data.getData() != null) {
            Uri uri = data.getData();
            toast("PDF로 내보내는 중…");
            io.execute(() -> {
                try (OutputStream out = getContentResolver().openOutputStream(uri)) {
                    int n = Exporter.writePdf(nb, pdf, pages, out);
                    main.post(() -> toast(n + "쪽을 PDF로 저장했어요"));
                } catch (Exception e) {
                    Log.w(TAG, "export " + e);
                    main.post(() -> toast("내보내지 못했어요"));
                }
            });
        }
    }

    private void sharePage() {
        int p = ink.currentPage();
        try {
            Bitmap b = Exporter.renderRegion(nb, pdf, p, pages.get(p), new RectF(0, 0, nb.pageW(p), nb.pageH(p)), 2000);
            File f = Exporter.savePng(this, b, "page-" + (p + 1) + ".png");
            Exporter.share(this, f, "image/png", "페이지 공유");
        } catch (Exception e) { toast("공유하지 못했어요"); }
    }

    // ---------- InkView 알림 ----------

    @Override
    public void onHistory(boolean canUndo, boolean canRedo) {
        if (undoBtn == null) return;
        undoBtn.setEnabledLook(canUndo);
        redoBtn.setEnabledLook(canRedo);
    }

    @Override
    public void onSelection(RectF box) {
        if (selBar == null) return;
        if (box == null) { selBar.setVisibility(View.GONE); return; }
        selBar.setVisibility(View.VISIBLE);
        selBar.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
        int w = selBar.getMeasuredWidth();
        int[] loc = new int[2];
        ink.getLocationInWindow(loc);
        float x = Math.max(dp(8), Math.min(loc[0] + box.centerX() - w / 2f, ((View) selBar.getParent()).getWidth() - w - dp(8)));
        float y = loc[1] + box.top - dp(56);
        if (y < loc[1] + dp(4)) y = loc[1] + box.bottom + dp(10);
        selBar.setTranslationX(x);
        selBar.setTranslationY(y);
    }

    String lastSearchTarget = "";
    File lastSearchFile;
    AlertDialog searchDialog;

    @Override
    public void onSearch(int page, RectF rect) {
        Bitmap b;
        try { b = Exporter.renderRegion(nb, pdf, page, pages.get(page), rect, 1400); }
        catch (Exception e) { toast("검색할 부분을 만들지 못했어요"); return; }
        try { lastSearchFile = Exporter.savePng(this, b, "search.png"); }
        catch (Exception e) { toast("검색할 부분을 저장하지 못했어요"); return; }
        Log.i(TAG, "SEARCH-CROP " + b.getWidth() + "x" + b.getHeight());
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding((int) dp(16), (int) dp(12), (int) dp(16), 0);
        ImageView iv = new ImageView(this);
        iv.setImageBitmap(b);
        iv.setAdjustViewBounds(true);
        iv.setMaxHeight((int) dp(320));
        iv.setBackgroundColor(Color.WHITE);
        box.addView(iv, new LinearLayout.LayoutParams(-1, -2));
        TextView t = new TextView(this);
        t.setText(Exporter.lensTarget(this) != null ? "구글 렌즈로 이 부분을 찾아봐요." : "구글 렌즈(구글 앱)를 찾지 못해, 이미지를 받을 앱을 고르게 돼요.");
        t.setPadding(0, (int) dp(10), 0, 0);
        box.addView(t);
        searchDialog = new AlertDialog.Builder(this)
                .setTitle("동그라미 검색")
                .setView(box)
                .setPositiveButton("검색", (d, w) -> { lastSearchTarget = Exporter.searchWithLens(this, lastSearchFile); Log.i(TAG, "LENS " + lastSearchTarget); })
                .setNeutralButton("공유", (d, w) -> Exporter.share(this, lastSearchFile, "image/png", "이미지 공유"))
                .setNegativeButton("닫기", null)
                .show();
    }

    @Override
    public void onPage(int index, int count) {
        if (pageLabel != null) pageLabel.setText((index + 1) + " / " + count);
    }

    @Override
    public void onEdited(int page) {
        dirty.add(page);
        main.removeCallbacks(saveRunnable);
        main.postDelayed(saveRunnable, 1200);
    }

    // ---------- 저장 ----------

    private final Runnable saveRunnable = this::saveDirtyAsync;

    private void saveDirtyAsync() {
        if (dirty.isEmpty()) return;
        List<Integer> ids = new ArrayList<>(dirty);
        dirty.clear();
        List<List<Stroke>> copies = new ArrayList<>();
        for (int p : ids) copies.add(new ArrayList<>(pages.get(p)));
        io.execute(() -> {
            for (int k = 0; k < ids.size(); k++) {
                try { nb.saveStrokes(ids.get(k), copies.get(k)); } catch (Exception e) { Log.w(TAG, "save " + e); }
            }
            try { nb.saveMeta(); } catch (Exception ignored) { }
        });
    }

    void saveDirtyNow() {
        main.removeCallbacks(saveRunnable);
        for (int p : new ArrayList<>(dirty)) {
            try { nb.saveStrokes(p, pages.get(p)); } catch (Exception e) { Log.w(TAG, "save " + e); }
        }
        if (!dirty.isEmpty()) try { nb.saveMeta(); } catch (Exception ignored) { }
        dirty.clear();
    }

    private void saveThumb() {
        try {
            Bitmap b = Exporter.renderRegion(nb, pdf, 0, pages.get(0), new RectF(0, 0, nb.pageW(0), nb.pageH(0)), 420);
            try (OutputStream o = new java.io.FileOutputStream(nb.thumbFile())) { b.compress(Bitmap.CompressFormat.PNG, 90, o); }
        } catch (Exception e) { Log.w(TAG, "thumb " + e); }
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (nb == null) return;
        saveDirtyNow();
        saveThumb();
    }

    @Override
    protected void onDestroy() {
        io.shutdown();
        if (pdf != null) pdf.close();
        super.onDestroy();
    }

    @Override
    public boolean onKeyDown(int code, KeyEvent e) {
        if (e.isCtrlPressed()) {
            if (code == KeyEvent.KEYCODE_Z) { if (e.isShiftPressed()) ink.redo(); else ink.undo(); return true; }
            if (code == KeyEvent.KEYCODE_Y) { ink.redo(); return true; }
        }
        if ((code == KeyEvent.KEYCODE_DEL || code == KeyEvent.KEYCODE_FORWARD_DEL) && ink.sel != null) { ink.deleteSelection(); return true; }
        return super.onKeyDown(code, e);
    }

    void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }
}

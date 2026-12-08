package com.daesinnam.pen;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.pdf.PdfDocument;
import android.graphics.pdf.PdfRenderer;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.util.Log;
import android.view.InputDevice;
import android.view.MotionEvent;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * 자동 점검 (시험용 빌드에서만, 에뮬레이터에서 GitHub Actions가 돌림).
 * 펜 · 지우개 끝 · 펜 단추 · 손가락 · 손바닥을 흉내 낸 입력을 필기 화면에 넣고 결과를 기록함.
 * 기록 줄: "PEN_SELFTEST: PASS 이름" / "FAIL 이름 ..." · 화면 사진 신호 "SHOT-이름" · 끝 "DONE"
 */
final class SelfTest {
    static final String T = "PEN_SELFTEST";
    private final Handler h = new Handler(Looper.getMainLooper());
    private final List<Object[]> steps = new ArrayList<>();
    private LibraryActivity lib;
    private EditorActivity ed;

    SelfTest(LibraryActivity a) { lib = a; }
    SelfTest(EditorActivity a) { ed = a; }

    static void log(String s) { Log.i(T, s); }
    static void check(String name, boolean ok, String detail) { log((ok ? "PASS " : "FAIL ") + name + (detail == null ? "" : " — " + detail)); }

    private void then(long delay, Runnable r) { steps.add(new Object[]{delay, r}); }

    private void go(int i) {
        if (i >= steps.size()) return;
        Object[] s = steps.get(i);
        h.postDelayed(() -> {
            try { ((Runnable) s[1]).run(); }
            catch (Throwable t) { log("FAIL step " + i + " — " + t); Log.w(T, "step", t); }
            go(i + 1);
        }, (Long) s[0]);
    }

    // ---------- 목록 화면: 노트 만들기 → 필기 점검 → PDF 점검 → 목록 사진 ----------

    void library() {
        try {
            Notebook nb = Notebook.create(lib, "점검 노트", "lined", "white");
            check("create note", nb.pageCount() == 1, null);
            lib.afterSelftestEditor = this::libraryPdf;
            lib.openNoteForTest(nb.id(), "ink");
        } catch (Exception e) { log("FAIL create note — " + e); }
    }

    private void libraryPdf() {
        try {
            File f = new File(lib.getCacheDir(), "selftest.pdf");
            makePdf(f);
            Notebook nb = Notebook.importPdfFile(lib, f, "점검 PDF");
            check("import pdf", nb.pageCount() == 2 && "pdf".equals(nb.kind()), "pages " + nb.pageCount());
            lib.afterSelftestEditor = this::libraryEnd;
            lib.openNoteForTest(nb.id(), "pdf");
        } catch (Exception e) { log("FAIL import pdf — " + e); libraryEnd(); }
    }

    private void libraryEnd() {
        lib.refresh();
        h.postDelayed(() -> {
            check("library lists notes", Notebook.list(lib).size() >= 2, "notes " + Notebook.list(lib).size());
            log("SHOT-LIBRARY");
            h.postDelayed(() -> log("DONE"), 3000);
        }, 2000);
    }

    /** 점검용 PDF: 2쪽, 큰 글씨와 도형 */
    static void makePdf(File f) throws Exception {
        PdfDocument d = new PdfDocument();
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        for (int i = 0; i < 2; i++) {
            PdfDocument.Page pg = d.startPage(new PdfDocument.PageInfo.Builder(595, 842, i + 1).create());
            Canvas c = pg.getCanvas();
            p.setColor(0xFF1C4FD8);
            p.setTextSize(40);
            c.drawText("덜누름 PDF 점검 " + (i + 1) + "쪽", 60, 120, p);
            p.setColor(0xFFE8742C);
            c.drawRect(60, 180, 300, 320, p);
            p.setColor(0xFF2B8A3E);
            c.drawCircle(420, 260, 70, p);
            p.setColor(0xFF333333);
            p.setTextSize(18);
            for (int k = 0; k < 14; k++) c.drawText("본문 줄 " + (k + 1) + " — 동그라미 검색과 필기를 시험하는 PDF입니다.", 60, 400 + k * 28, p);
            d.finishPage(pg);
        }
        try (FileOutputStream o = new FileOutputStream(f)) { d.writeTo(o); }
        d.close();
    }

    // ---------- 입력 흉내 ----------

    private static final int STYLUS = MotionEvent.TOOL_TYPE_STYLUS, ERASER = MotionEvent.TOOL_TYPE_ERASER, FINGER = MotionEvent.TOOL_TYPE_FINGER;

    private MotionEvent ev(long down, long t, int action, float[][] xy, int[] tools, float pressure, int buttons) {
        int n = xy.length;
        MotionEvent.PointerProperties[] pp = new MotionEvent.PointerProperties[n];
        MotionEvent.PointerCoords[] pc = new MotionEvent.PointerCoords[n];
        boolean stylus = false;
        for (int i = 0; i < n; i++) {
            pp[i] = new MotionEvent.PointerProperties();
            pp[i].id = i;
            pp[i].toolType = tools[i];
            pc[i] = new MotionEvent.PointerCoords();
            pc[i].x = xy[i][0];
            pc[i].y = xy[i][1];
            pc[i].pressure = tools[i] == FINGER ? 1f : pressure;
            pc[i].size = 0.05f;
            pc[i].touchMajor = 8;
            if (tools[i] != FINGER) stylus = true;
        }
        int source = stylus ? InputDevice.SOURCE_STYLUS : InputDevice.SOURCE_TOUCHSCREEN;
        return MotionEvent.obtain(down, t, action, n, pp, pc, 0, buttons, 1, 1, 0, 0, source, 0);
    }

    private void send(MotionEvent e) {
        ed.ink.dispatchTouchEvent(e);
        e.recycle();
    }

    private float[] scr(int page, float x, float y) { return ed.ink.pageToScreen(page, x, y); }

    /** 한 손가락/펜 획: 페이지 좌표 점들, 필압은 처음→끝으로 p0→p1. 손을 떼기 전 holdMs 멈춤 */
    private void stroke(int page, float[][] pts, int tool, int buttons, float p0, float p1, long holdMs) {
        long down = SystemClock.uptimeMillis();
        float[] a = scr(page, pts[0][0], pts[0][1]);
        send(ev(down, down, MotionEvent.ACTION_DOWN, new float[][]{a}, new int[]{tool}, p0, buttons));
        for (int i = 1; i < pts.length; i++) {
            float f = (float) i / (pts.length - 1);
            float[] b = scr(page, pts[i][0], pts[i][1]);
            send(ev(down, down + i * 8L, MotionEvent.ACTION_MOVE, new float[][]{b}, new int[]{tool}, p0 + (p1 - p0) * f, buttons));
        }
        float[] e = scr(page, pts[pts.length - 1][0], pts[pts.length - 1][1]);
        Runnable up = () -> send(ev(down, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, new float[][]{e}, new int[]{tool}, p1, buttons));
        if (holdMs > 0) h.postDelayed(up, holdMs); else up.run();
    }

    static float[][] line(float x0, float y0, float x1, float y1, int n) {
        float[][] p = new float[n][];
        for (int i = 0; i < n; i++) { float f = (float) i / (n - 1); p[i] = new float[]{x0 + (x1 - x0) * f, y0 + (y1 - y0) * f}; }
        return p;
    }

    /** 손으로 그린 듯 흔들리는 원 (조금 더 돌아 겹침) */
    static float[][] wobblyCircle(float cx, float cy, float r, int n) {
        float[][] p = new float[n][];
        java.util.Random rnd = new java.util.Random(3);
        for (int i = 0; i < n; i++) {
            double a = 2 * Math.PI * i / (n - 1) * 1.04 - Math.PI / 2;
            float rr = r * (1 + (rnd.nextFloat() - 0.5f) * 0.06f);
            p[i] = new float[]{cx + (float) Math.cos(a) * rr, cy + (float) Math.sin(a) * rr};
        }
        return p;
    }

    /** 여러 손가락 톡 */
    private void fingerTap(int count) {
        long down = SystemClock.uptimeMillis();
        float[][] xy = new float[count][];
        int[] tools = new int[count];
        for (int i = 0; i < count; i++) { xy[i] = scr(0, 300 + i * 90, 1100); tools[i] = FINGER; }
        send(ev(down, down, MotionEvent.ACTION_DOWN, new float[][]{xy[0]}, new int[]{FINGER}, 1, 0));
        for (int k = 1; k < count; k++) {
            float[][] sub = java.util.Arrays.copyOf(xy, k + 1);
            send(ev(down, down + k * 10L, MotionEvent.ACTION_POINTER_DOWN | (k << MotionEvent.ACTION_POINTER_INDEX_SHIFT), sub, java.util.Arrays.copyOf(tools, k + 1), 1, 0));
        }
        for (int k = count - 1; k >= 1; k--) {
            float[][] sub = java.util.Arrays.copyOf(xy, k + 1);
            send(ev(down, down + 80 + (count - k) * 10L, MotionEvent.ACTION_POINTER_UP | (k << MotionEvent.ACTION_POINTER_INDEX_SHIFT), sub, java.util.Arrays.copyOf(tools, k + 1), 1, 0));
        }
        send(ev(down, down + 120, MotionEvent.ACTION_UP, new float[][]{xy[0]}, new int[]{FINGER}, 1, 0));
    }

    /** 두 손가락 벌리기 (확대) */
    private void pinchOut() {
        long down = SystemClock.uptimeMillis();
        float cx = ed.ink.getWidth() / 2f, cy = ed.ink.getHeight() / 2f;
        int[] two = {FINGER, FINGER};
        send(ev(down, down, MotionEvent.ACTION_DOWN, new float[][]{{cx - 60, cy}}, new int[]{FINGER}, 1, 0));
        send(ev(down, down + 10, MotionEvent.ACTION_POINTER_DOWN | (1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT), new float[][]{{cx - 60, cy}, {cx + 60, cy}}, two, 1, 0));
        for (int i = 1; i <= 10; i++) {
            float d = 60 + i * 20;
            send(ev(down, down + 10 + i * 16L, MotionEvent.ACTION_MOVE, new float[][]{{cx - d, cy}, {cx + d, cy}}, two, 1, 0));
        }
        send(ev(down, down + 200, MotionEvent.ACTION_POINTER_UP | (1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT), new float[][]{{cx - 260, cy}, {cx + 260, cy}}, two, 1, 0));
        send(ev(down, down + 210, MotionEvent.ACTION_UP, new float[][]{{cx - 260, cy}}, new int[]{FINGER}, 1, 0));
    }

    private List<Stroke> p0() { return ed.pages.get(0); }

    // ---------- 필기 화면 점검 ----------

    void run(String mode) {
        if ("pdf".equals(mode)) pdf(); else ink();
        go(0);
    }

    private void ink() {
        InkView v = ed.ink;
        final int[] before = new int[1];
        final float[] f = new float[4];

        // 0) 실제 입력 경로: 스크립트가 adb "input stylus swipe"로 그음
        then(500, () -> {
            int[] loc = new int[2];
            v.getLocationOnScreen(loc);
            float[] a = scr(0, 150, 300), b = scr(0, 650, 330);
            log("REAL-READY " + Math.round(loc[0] + a[0]) + " " + Math.round(loc[1] + a[1]) + " " + Math.round(loc[0] + b[0]) + " " + Math.round(loc[1] + b[1]));
        });
        then(7000, () -> {
            boolean ok = p0().size() == 1;
            check("real stylus input from system draws", ok, "strokes " + p0().size());
            p0().clear();
            v.clearHistory();
            v.requestScene();
        });

        // 1) 필압: 약하게 → 세게 누르면 굵어짐
        then(400, () -> stroke(0, line(100, 200, 520, 230, 40), STYLUS, 0, 0.1f, 1f, 0));
        then(300, () -> {
            Stroke s = p0().isEmpty() ? null : p0().get(p0().size() - 1);
            check("pen stroke added", p0().size() == 1, "strokes " + p0().size());
            check("pressure changes width", s != null && s.halfWidth(0) < s.halfWidth(s.n - 1) * 0.6f,
                    s == null ? null : "start " + s.halfWidth(0) + " end " + s.halfWidth(s.n - 1));
        });

        // 2) 손가락은 화면 이동만 (펜으로만 쓰기)
        then(300, () -> { f[0] = v.ty; stroke(0, line(500, 700, 500, 560, 12), FINGER, 0, 1, 1, 0); });
        then(500, () -> {
            check("finger pans instead of drawing", p0().size() == 1 && Math.abs(v.ty - f[0]) > 20, "strokes " + p0().size() + " dy " + (v.ty - f[0]));
            v.scrollToPage(0);
        });

        // 3) 손바닥: 펜으로 쓰는 중 손가락이 닿아도 무시
        then(500, () -> {
            long down = SystemClock.uptimeMillis();
            float[] a = scr(0, 120, 420), b = scr(0, 520, 440), palm = scr(0, 700, 900);
            send(ev(down, down, MotionEvent.ACTION_DOWN, new float[][]{a}, new int[]{STYLUS}, 0.6f, 0));
            send(ev(down, down + 10, MotionEvent.ACTION_POINTER_DOWN | (1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT), new float[][]{a, palm}, new int[]{STYLUS, FINGER}, 0.6f, 0));
            for (int i = 1; i <= 10; i++) {
                float t = i / 10f;
                send(ev(down, down + 10 + i * 8L, MotionEvent.ACTION_MOVE, new float[][]{{a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t}, {palm[0] + i * 3, palm[1]}}, new int[]{STYLUS, FINGER}, 0.6f, 0));
            }
            send(ev(down, down + 120, MotionEvent.ACTION_POINTER_UP | (1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT), new float[][]{b, palm}, new int[]{STYLUS, FINGER}, 0.6f, 0));
            send(ev(down, down + 130, MotionEvent.ACTION_UP, new float[][]{b}, new int[]{STYLUS}, 0.6f, 0));
        });
        then(300, () -> {
            check("palm ignored while pen writes", p0().size() == 2, "strokes " + p0().size());
        });

        // 4) 두 손가락 톡 = 실행 취소, 세 손가락 톡 = 다시 실행
        then(300, () -> fingerTap(2));
        then(400, () -> { check("two-finger tap undoes", p0().size() == 1, "strokes " + p0().size()); fingerTap(3); });
        then(400, () -> { check("three-finger tap redoes", p0().size() == 2, "strokes " + p0().size()); v.undo(); });

        // 5) 펜 뒤쪽 지우개 (도구 종류 ERASER)
        then(300, () -> stroke(0, line(300, 150, 300, 280, 10), ERASER, 0, 0.5f, 0.5f, 0));
        then(300, () -> { check("eraser end erases stroke", p0().isEmpty(), "strokes " + p0().size()); v.undo(); });

        // 6) 펜 단추를 누른 채 = 지우개 (기본 설정)
        then(300, () -> stroke(0, line(300, 150, 300, 280, 10), STYLUS, MotionEvent.BUTTON_STYLUS_PRIMARY, 0.5f, 0.5f, 0));
        then(300, () -> { check("pen button erases", p0().isEmpty(), "strokes " + p0().size()); v.undo(); });

        // 7) 부분 지우개: 가운데만 지워 두 조각
        then(300, () -> { v.eraserPartial = true; stroke(0, line(300, 150, 300, 280, 10), ERASER, 0, 0.5f, 0.5f, 0); });
        then(300, () -> { check("partial eraser splits stroke", p0().size() == 2, "strokes " + p0().size()); v.eraserPartial = false; v.undo(); });

        // 8) 도형 보정: 흔들리게 그린 원을 끝에서 잠깐 멈춤 → 반듯한 원
        then(300, () -> { before[0] = p0().size(); stroke(0, wobblyCircle(320, 620, 120, 60), STYLUS, 0, 0.6f, 0.6f, 900); });
        then(1300, () -> {
            Stroke s = p0().get(p0().size() - 1);
            check("shape: wobbly circle becomes circle", "circle".equals(v.lastShape) && s.n == 73, "shape " + v.lastShape + " points " + s.n);
        });
        then(300, () -> stroke(0, line(100, 900, 640, 912, 30), STYLUS, 0, 0.6f, 0.6f, 900));
        then(1300, () -> check("shape: shaky line becomes straight", "line".equals(v.lastShape), "shape " + v.lastShape));

        // 9) 형광펜은 글씨 아래에
        then(300, () -> { ed.selectTool(Stroke.HIGHLIGHTER); stroke(0, line(90, 214, 540, 214, 20), STYLUS, 0, 0.6f, 0.6f, 0); });
        then(400, () -> {
            Stroke s = p0().get(p0().size() - 1);
            check("highlighter stroke", s.tool == Stroke.HIGHLIGHTER, "tool " + s.tool);
            ed.selectTool(Stroke.FOUNTAIN);
            ed.selectTool(Stroke.PENCIL);
            stroke(0, line(120, 1000, 600, 1040, 30), STYLUS, 0, 0.3f, 0.9f, 0);
            ed.selectTool(Stroke.FOUNTAIN);
            log("SHOT-INK");
        });

        // 10) 올가미로 원을 골라 옮기고 색 바꾸기
        then(4000, () -> { ed.selectTool(InkView.TOOL_LASSO); stroke(0, wobblyCircle(320, 620, 175, 50), STYLUS, 0, 0.5f, 0.5f, 0); });
        then(500, () -> {
            check("lasso selects circle", v.sel != null && v.sel.items.size() == 1, v.sel == null ? "none" : "items " + v.sel.items.size());
            if (v.sel != null) { f[2] = v.sel.box.left; log("SHOT-LASSO"); }
        });
        then(4000, () -> {
            if (v.sel == null) return;
            float[] c = scr(0, 320, 620);
            long down = SystemClock.uptimeMillis();
            send(ev(down, down, MotionEvent.ACTION_DOWN, new float[][]{c}, new int[]{STYLUS}, 0.5f, 0));
            for (int i = 1; i <= 10; i++) send(ev(down, down + i * 10L, MotionEvent.ACTION_MOVE, new float[][]{{c[0] + i * 15, c[1]}}, new int[]{STYLUS}, 0.5f, 0));
            send(ev(down, down + 120, MotionEvent.ACTION_UP, new float[][]{{c[0] + 150, c[1]}}, new int[]{STYLUS}, 0.5f, 0));
        });
        then(400, () -> {
            float moved = v.sel == null ? -1 : v.sel.box.left - f[2];
            float expect = 150 / v.scale;
            check("lasso moves selection", v.sel != null && Math.abs(moved - expect) < 3, "moved " + moved + " expect " + expect);
            v.recolorSelection(0xFFE03131);
            check("lasso recolors selection", v.sel != null && v.sel.items.get(0).color == 0xFFE03131, null);
            v.clearSelection();
        });

        // 11) 동그라미 검색: 그은 선 둘레에 동그라미 → 잘라 낸 그림 · 렌즈 연결
        then(500, () -> { ed.selectTool(InkView.TOOL_SEARCH); stroke(0, wobblyCircle(320, 220, 260, 50), STYLUS, 0, 0.5f, 0.5f, 0); });
        then(800, () -> {
            File crop = ed.lastSearchFile;
            check("circle search makes image", crop != null && crop.length() > 1000, crop == null ? "none" : crop.length() + " bytes");
            String lens = Exporter.lensTarget(ed);
            log("LENS target " + (lens == null ? "none (이미지 받을 앱 고르기)" : lens));
            log("SHOT-SEARCH");
        });
        then(5000, () -> { if (ed.searchDialog != null) ed.searchDialog.dismiss(); ed.selectTool(Stroke.FOUNTAIN); });

        // 12) 두 손가락 벌려 확대
        then(400, () -> { f[3] = v.scale; pinchOut(); });
        then(500, () -> { check("pinch zooms in", v.scale > f[3] * 1.3f, "scale " + f[3] + " → " + v.scale); });

        // 13) 손가락으로도 쓰기 (설정에서 펜으로만 쓰기를 끈 경우)
        then(400, () -> {
            v.resetZoom();
            before[0] = p0().size();
            v.penOnly = false;
        });
        then(400, () -> { v.scrollToPage(0); stroke(0, line(150, 1150, 450, 1160, 12), FINGER, 0, 1, 1, 0); });
        then(400, () -> { check("finger draws when pen-only is off", p0().size() == before[0] + 1, "strokes " + p0().size()); v.penOnly = true; });

        // 14) 저장 → 다시 읽기
        then(400, () -> {
            ed.saveDirtyNow();
            Notebook again = Notebook.open(ed, ed.nb.id());
            int saved = again == null ? -1 : again.loadStrokes(0).size();
            check("save and reload", saved == p0().size(), "saved " + saved + " memory " + p0().size());
        });
        then(500, () -> { log("INK-DONE"); ed.finish(); });
    }

    // ---------- PDF 점검 ----------

    private void pdf() {
        InkView v = ed.ink;
        then(300, () -> { });
        then(2500, () -> {
            Bitmap b = ed.pdf == null ? null : ed.pdf.cached(0);
            check("pdf page rendered", b != null && b.getWidth() > 200, b == null ? "none" : b.getWidth() + "x" + b.getHeight());
        });
        then(300, () -> { v.penWidth = 8; stroke(0, line(100, 80, 600, 80, 30), STYLUS, 0, 0.6f, 0.9f, 0); });
        then(300, () -> { check("write on pdf page 1", ed.pages.get(0).size() == 1, null); v.scrollToPage(1); });
        then(800, () -> stroke(1, line(120, 360, 640, 300, 30), STYLUS, 0, 0.5f, 0.8f, 0));
        then(300, () -> {
            check("write on pdf page 2", ed.pages.get(1).size() == 1, "page2 " + ed.pages.get(1).size());
            v.scrollToPage(0);
        });
        then(1200, () -> {
            log("SHOT-PDF");
            try {
                File out = new File(ed.getCacheDir(), "export-test.pdf");
                try (FileOutputStream o = new FileOutputStream(out)) { Exporter.writePdf(ed.nb, ed.pdf, ed.pages, o); }
                try (ParcelFileDescriptor fd = ParcelFileDescriptor.open(out, ParcelFileDescriptor.MODE_READ_ONLY);
                     PdfRenderer r = new PdfRenderer(fd)) {
                    check("export pdf keeps pages", r.getPageCount() == 2, "pages " + r.getPageCount());
                    try (PdfRenderer.Page p = r.openPage(0)) {
                        Bitmap b = Bitmap.createBitmap(p.getWidth(), p.getHeight(), Bitmap.Config.ARGB_8888);
                        b.eraseColor(Color.WHITE);
                        p.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                        // 그은 선 자리(페이지 단위 350, 80 → 포인트) — PDF 원래 내용이 없는 빈 곳
                        float k = p.getWidth() / 1000f;
                        int px = b.getPixel(Math.round(350 * k), Math.round(80 * k));
                        int lum = (Color.red(px) + Color.green(px) + Color.blue(px)) / 3;
                        check("exported pdf contains ink", lum < 120, "pixel lum " + lum);
                    }
                }
            } catch (Exception e) { log("FAIL export pdf — " + e); }
        });
        then(2600, () -> { log("PDF-DONE"); ed.finish(); });
    }
}

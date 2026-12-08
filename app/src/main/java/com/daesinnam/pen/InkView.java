package com.daesinnam.pen;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.Build;
import android.os.SystemClock;
import android.util.Log;
import android.util.TypedValue;
import android.view.HapticFeedbackConstants;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.widget.OverScroller;

import androidx.input.motionprediction.MotionEventPredictor;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 필기 화면. 페이지를 세로로 이어 붙여 보여 주고, 펜 · 손가락 · 마우스 입력을 받음.
 *
 * 그리기: 보이는 페이지(종이/PDF + 획)를 화면 크기 그림(scene)에 그려 두고, 펜으로 쓰는 중인 획과
 * 올가미 · 선택 상자는 그 위에 매번 그림. 획을 더하거나 지우면 바뀐 부분만 scene에 다시 그림.
 * 손가락으로 옮기거나 확대하는 동안은 scene을 늘이고 옮겨 보여 주다가, 손을 떼면 새로 그림.
 *
 * 펜 지연 줄이기: 펜 입력을 화면 주기에 묶지 않고 바로 받고(requestUnbufferedDispatch),
 * 사이에 들어온 점(history)을 모두 쓰고, 다음 위치를 예측(MotionEventPredictor)해 미리 그림.
 */
public class InkView extends View {
    static final String TAG = "PenInk";
    static final int TOOL_ERASER = 10, TOOL_LASSO = 11, TOOL_SEARCH = 12;
    static final float GAP = 28f;

    interface Listener {
        void onHistory(boolean canUndo, boolean canRedo);
        void onSelection(RectF screenBox);
        void onSearch(int page, RectF pageRect);
        void onPage(int index, int count);
        void onEdited(int page);
    }

    // ---------- 노트 ----------
    Notebook nb;
    PdfSource pdf;
    List<List<Stroke>> pages = new ArrayList<>();
    private float[] pageTop = new float[0];
    private float docW = 1000, docH = 0;
    Listener listener;

    // ---------- 도구 · 설정 ----------
    int tool = Stroke.FOUNTAIN;
    int penColor = 0xFF111111;
    float penWidth = 3f;
    boolean penOnly = true;          // 손가락은 화면 이동만
    String buttonAction = "eraser";  // 펜 버튼 누른 채 쓰면
    boolean shapeAssist = true;
    boolean eraserPartial = false;
    float eraserDp = 14;

    // ---------- 화면 위치 ----------
    float scale = 1, tx = 0, ty = 0;
    private float fitScale = 1;
    private final float pad;
    private Bitmap scene;
    private float sceneS, sceneTx, sceneTy;
    private boolean sceneValid;
    private boolean gesturing;
    private final OverScroller scroller;
    private VelocityTracker velocity;

    // ---------- 그리는 중 ----------
    private static final int G_NONE = 0, G_DRAW = 1, G_ERASE = 2, G_LASSO = 3, G_SEARCH = 4, G_SEL_MOVE = 5, G_SEL_SCALE = 6, G_FINGER = 7, G_IGNORE = 8;
    private int gesture = G_NONE;
    private int gPage, gTool, gColor, gPointer;
    private boolean gFinger;   // 손가락으로 쓰는 중 (펜으로만 쓰기를 끈 경우)
    private float gWidth;
    private float[] buf = new float[4096 * Stroke.STRIDE];
    private int bufN;
    private float lastP = -1;
    private boolean shapeLocked;
    String lastShape = "";
    private float holdX, holdY;
    private final Runnable holdCheck = this::onHold;
    private MotionEventPredictor predictor;
    private float predX = Float.NaN, predY = Float.NaN;
    private long lastStylusAt;
    private float hoverX = -1, hoverY = -1;
    private boolean hoverEraser;

    // 지우개 (한 번 문지르는 동안 모은 변화 → 실행 취소 하나)
    private final List<Stroke> eraseRemoved = new ArrayList<>(), eraseAdded = new ArrayList<>();
    private float eraseLastX = Float.NaN, eraseLastY;

    // 올가미 · 검색 고리 (페이지 단위)
    private float[] loop = new float[1024];
    private int loopN;

    // 손가락
    private int fMax;
    private long fDownAt;
    private boolean fMoved;
    private final float[] fStartX = new float[10], fStartY = new float[10];
    private float fLastFocusX, fLastFocusY, fLastSpan;
    private int fLastCount;

    // 선택
    static final class Selection {
        int page;
        List<Stroke> items;
        RectF box;
        float dx, dy, sc = 1;
    }
    Selection sel;
    private final Set<Stroke> hidden = new HashSet<>();
    private float selDownX, selDownY, selDownDx, selDownDy, selDownSc, selDownDist;

    // 실행 취소
    static final class Edit {
        final int page;
        final List<Stroke> removed, added;
        Edit(int page, List<Stroke> removed, List<Stroke> added) { this.page = page; this.removed = removed; this.added = added; }
    }
    private final ArrayList<Edit> undoStack = new ArrayList<>(), redoStack = new ArrayList<>();

    private final Paint deskPaint = new Paint(), bmpPaint = new Paint(Paint.FILTER_BITMAP_FLAG), shadow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dash = new Paint(Paint.ANTI_ALIAS_FLAG), dashWhite = new Paint(Paint.ANTI_ALIAS_FLAG), handle = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint cursor = new Paint(Paint.ANTI_ALIAS_FLAG), loopFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    static final int DESK = 0xFF1B1E2A;

    public InkView(Context c) {
        super(c);
        pad = dp(14);
        scroller = new OverScroller(c);
        setFocusable(true);
        setFocusableInTouchMode(true);
        deskPaint.setColor(DESK);
        shadow.setColor(0x55000000);
        dash.setStyle(Paint.Style.STROKE);
        dash.setStrokeWidth(dp(1.5f));
        dash.setColor(0xFF4C7DFF);
        dash.setPathEffect(new DashPathEffect(new float[]{dp(6), dp(4)}, 0));
        dashWhite.setStyle(Paint.Style.STROKE);
        dashWhite.setStrokeWidth(dp(3f));
        dashWhite.setColor(0xCCFFFFFF);
        handle.setColor(0xFF4C7DFF);
        cursor.setStyle(Paint.Style.STROKE);
        cursor.setStrokeWidth(dp(1.2f));
        loopFill.setColor(0x224C7DFF);
        try { predictor = MotionEventPredictor.newInstance(this); } catch (Throwable t) { predictor = null; }
    }

    float dp(float v) { return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()); }

    // ---------- 노트 연결 · 배치 ----------

    void setNotebook(Notebook nb, PdfSource pdf, List<List<Stroke>> pages) {
        this.nb = nb;
        this.pdf = pdf;
        this.pages = pages;
        undoStack.clear();
        redoStack.clear();
        relayout();
        scale = 0;   // 첫 배치 때 페이지 너비에 맞춤
        requestLayout();
        requestScene();
        notifyHistory();
    }

    void relayout() {
        int n = nb == null ? 0 : nb.pageCount();
        pageTop = new float[n];
        float y = 0;
        docW = 1000;
        for (int i = 0; i < n; i++) {
            pageTop[i] = y;
            y += nb.pageH(i) + GAP;
            docW = Math.max(docW, nb.pageW(i));
        }
        docH = Math.max(0, y - GAP);
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        if (w <= 0 || h <= 0) return;
        float oldFit = fitScale;
        fitScale = (w - 2 * pad) / docW;
        if (scale <= 0 || oldFit <= 0) { scale = fitScale; tx = pad; ty = pad; }
        else {
            // 화면 크기가 바뀌면(회전 · 창 크기) 같은 배율로 유지하되 너비에 맞춤 비율은 따라감
            float k = fitScale / oldFit;
            float cy = (h / 2f - ty) / scale;
            scale *= k;
            ty = h / 2f - cy * scale;
        }
        clamp();
        if (scene == null || scene.getWidth() != w || scene.getHeight() != h) {
            if (scene != null) scene.recycle();
            scene = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        }
        requestScene();
    }

    private void clamp() {
        float w = getWidth(), h = getHeight();
        if (w <= 0) return;
        scale = Math.max(fitScale * 0.35f, Math.min(fitScale * 6f, scale));
        float cw = docW * scale, ch = docH * scale;
        if (cw + 2 * pad <= w) tx = (w - cw) / 2;
        else tx = Math.max(w - cw - pad, Math.min(pad, tx));
        if (ch + 2 * pad <= h) ty = Math.max(pad, Math.min(ty, pad));
        else ty = Math.max(h - ch - pad * 3, Math.min(pad, ty));
    }

    /** 페이지 너비에 맞춘 처음 배율로 */
    void resetZoom() {
        scale = fitScale;
        tx = pad;
        ty = pad;
        clamp();
        requestScene();
    }

    int currentPage() {
        if (pageTop.length == 0) return 0;
        float cy = (getHeight() / 2f - ty) / scale;
        int best = 0;
        for (int i = 0; i < pageTop.length; i++) if (pageTop[i] <= cy) best = i;
        return best;
    }

    void scrollToPage(int i) {
        if (i < 0 || i >= pageTop.length) return;
        ty = pad - pageTop[i] * scale;
        clamp();
        requestScene();
        notifyPage();
    }

    /** 페이지 단위 → 화면 (자동 점검에서도 씀) */
    float[] pageToScreen(int page, float x, float y) {
        return new float[]{tx + x * scale, ty + (pageTop[page] + y) * scale};
    }

    private int pageAtScreenY(float sy) {
        float y = (sy - ty) / scale;
        int best = 0;
        for (int i = 0; i < pageTop.length; i++) {
            if (y >= pageTop[i] - GAP / 2) best = i;
        }
        return best;
    }

    private float px(float sx) { return (sx - tx) / scale; }
    private float py(float sy, int page) { return (sy - ty) / scale - pageTop[page]; }

    private RectF pageRectToScreen(int page, RectF r) {
        float top = ty + pageTop[page] * scale;
        return new RectF(tx + r.left * scale, top + r.top * scale, tx + r.right * scale, top + r.bottom * scale);
    }

    // ---------- 그리기 ----------

    void requestScene() {
        sceneValid = false;
        invalidate();
    }

    /** 보이는 페이지를 scene에 그림. dirty(화면 좌표)가 있으면 그 부분만 */
    private void renderScene(RectF dirty) {
        if (scene == null || nb == null) return;
        Canvas c = new Canvas(scene);
        int w = scene.getWidth(), h = scene.getHeight();
        if (dirty != null) { c.save(); c.clipRect(dirty); }
        c.drawRect(0, 0, w, h, deskPaint);
        RectF area = dirty != null ? dirty : new RectF(0, 0, w, h);
        for (int i = 0; i < pageTop.length; i++) {
            float pw = nb.pageW(i), ph = nb.pageH(i);
            float left = tx, top = ty + pageTop[i] * scale, right = left + pw * scale, bottom = top + ph * scale;
            if (bottom < area.top || top > area.bottom || right < area.left || left > area.right) continue;
            c.drawRect(left + dp(1.5f), top + dp(2.5f), right + dp(1.5f), bottom + dp(2.5f), shadow);
            RectF clip = new RectF(Math.max(0, (area.left - left) / scale), Math.max(0, (area.top - top) / scale),
                    Math.min(pw, (area.right - left) / scale), Math.min(ph, (area.bottom - top) / scale));
            c.save();
            c.translate(left, top);
            c.scale(scale, scale);
            c.clipRect(0, 0, pw, ph);
            int pi = nb.pdfIndex(i);
            if (pi >= 0 && pdf != null) {
                c.drawColor(Color.WHITE);
                Bitmap b = pdf.cached(pi);
                if (b != null) c.drawBitmap(b, null, new RectF(0, 0, pw, ph), bmpPaint);
                int want = Math.min(2400, Math.round(pw * scale / 256f + 1) * 256);
                pdf.request(pi, want, this::requestScene);
            } else {
                Renderer.drawPaper(c, nb.paper(), nb.paperColor(), pw, ph, clip);
            }
            if (i < pages.size()) Renderer.drawPageInk(c, pages.get(i), clip, hidden);
            c.restore();
        }
        if (dirty != null) c.restore();
        else { sceneS = scale; sceneTx = tx; sceneTy = ty; sceneValid = true; }
    }

    /** 페이지 일부가 바뀌었을 때: 화면이 그대로면 그 부분만, 아니면 전체 다시 */
    private void redrawPageRect(int page, float[] b) {
        if (b == null) return;
        if (sceneValid && !gesturing && sceneS == scale && sceneTx == tx && sceneTy == ty) {
            RectF r = pageRectToScreen(page, new RectF(b[0], b[1], b[2], b[3]));
            r.inset(-dp(3), -dp(3));
            renderScene(r);
            invalidate();
        } else requestScene();
    }

    @Override
    protected void onDraw(Canvas c) {
        if (nb == null) { c.drawColor(DESK); return; }
        if (!sceneValid && !gesturing) renderScene(null);
        if (scene != null) {
            if (sceneS == scale && sceneTx == tx && sceneTy == ty) c.drawBitmap(scene, 0, 0, null);
            else {
                c.drawColor(DESK);
                float k = scale / sceneS;
                Matrix m = new Matrix();
                m.setScale(k, k);
                m.postTranslate(tx - sceneTx * k, ty - sceneTy * k);
                c.drawBitmap(scene, m, bmpPaint);
            }
        }
        // 선택한 획 (옮기는 중이면 옮긴 자리에)
        if (sel != null) drawSelection(c);
        // 쓰는 중인 획
        if (gesture == G_DRAW && bufN > 0) {
            c.save();
            c.translate(tx, ty + pageTop[gPage] * scale);
            c.scale(scale, scale);
            Stroke live = new Stroke(gTool, gColor, gWidth, buf, bufN);
            Renderer.draw(c, live);
            // 예측한 다음 위치까지 미리 이어 그림 (손을 떼면 사라짐)
            if (!shapeLocked && !Float.isNaN(predX) && gTool != Stroke.HIGHLIGHTER) {
                float lx = buf[(bufN - 1) * Stroke.STRIDE], ly = buf[(bufN - 1) * Stroke.STRIDE + 1];
                float[] two = {lx, ly, lastP, 0, predX, predY, lastP, 0};
                Renderer.draw(c, new Stroke(gTool, gColor, gWidth, two, 2));
            }
            c.restore();
        }
        // 올가미 · 검색 고리
        if ((gesture == G_LASSO || gesture == G_SEARCH) && loopN > 1) {
            Path p = new Path();
            float top = ty + pageTop[gPage] * scale;
            p.moveTo(tx + loop[0] * scale, top + loop[1] * scale);
            for (int i = 1; i < loopN; i++) p.lineTo(tx + loop[i * 2] * scale, top + loop[i * 2 + 1] * scale);
            if (gesture == G_SEARCH) { p.close(); c.drawPath(p, loopFill); }
            c.drawPath(p, dashWhite);
            c.drawPath(p, dash);
        }
        // 펜 · 지우개 위치 (펜을 화면 가까이 댔을 때)
        if (hoverX >= 0) {
            boolean er = hoverEraser || tool == TOOL_ERASER;
            cursor.setColor(er ? 0xCC333333 : 0x99000000);
            float r = er ? dp(eraserDp) : Math.max(dp(1.5f), penWidthFor(tool) * scale * 0.5f);
            if (er || tool < TOOL_ERASER) c.drawCircle(hoverX, hoverY, r, cursor);
        }
        if (gesture == G_ERASE && !Float.isNaN(eraseLastX)) {
            cursor.setColor(0xCC333333);
            float top = ty + pageTop[gPage] * scale;
            c.drawCircle(tx + eraseLastX * scale, top + eraseLastY * scale, dp(eraserDp), cursor);
        }
    }

    private float penWidthFor(int t) { return t == tool ? penWidth : 3f; }

    private void drawSelection(Canvas c) {
        Selection s = sel;
        c.save();
        c.translate(tx, ty + pageTop[s.page] * scale);
        c.scale(scale, scale);
        c.translate(s.box.left + s.dx, s.box.top + s.dy);
        c.scale(s.sc, s.sc);
        c.translate(-s.box.left, -s.box.top);
        Renderer.drawPageInk(c, s.items, null, null);
        c.restore();
        RectF r = selectionScreenBox();
        c.drawRect(r, dashWhite);
        c.drawRect(r, dash);
        c.drawCircle(r.right, r.bottom, dp(9), handle);
        cursor.setColor(Color.WHITE);
        c.drawCircle(r.right, r.bottom, dp(9), cursor);
    }

    RectF selectionScreenBox() {
        if (sel == null) return null;
        RectF b = sel.box;
        RectF t = new RectF(b.left + sel.dx, b.top + sel.dy, b.left + sel.dx + b.width() * sel.sc, b.top + sel.dy + b.height() * sel.sc);
        RectF r = pageRectToScreen(sel.page, t);
        r.inset(-dp(6), -dp(6));
        return r;
    }

    // ---------- 입력 ----------

    private static boolean isStylus(int tt) { return tt == MotionEvent.TOOL_TYPE_STYLUS || tt == MotionEvent.TOOL_TYPE_ERASER; }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        if (nb == null) return false;
        int a = ev.getActionMasked();
        if (predictor != null && (gesture == G_DRAW || a == MotionEvent.ACTION_DOWN)) {
            try { predictor.record(ev); } catch (Throwable ignored) { }
        }
        switch (a) {
            case MotionEvent.ACTION_DOWN: {
                hoverX = -1;
                int tt = ev.getToolType(0);
                int buttons = ev.getButtonState();
                if (isStylus(tt)) lastStylusAt = SystemClock.uptimeMillis();
                boolean mouse = tt == MotionEvent.TOOL_TYPE_MOUSE;
                if (mouse && (buttons & (MotionEvent.BUTTON_SECONDARY | MotionEvent.BUTTON_TERTIARY)) != 0) { startFinger(ev); return true; }
                if (isStylus(tt) || mouse || (!penOnly && tt == MotionEvent.TOOL_TYPE_FINGER)) {
                    if (Build.VERSION.SDK_INT >= 30 && isStylus(tt)) requestUnbufferedDispatch(ev);
                    penDown(ev, 0, tt, buttons);
                    return true;
                }
                // 손가락: 펜을 방금 썼거나 대고 있으면 손바닥으로 보고 무시
                if (SystemClock.uptimeMillis() - lastStylusAt < 350 || isPalm(ev, 0)) { gesture = G_IGNORE; return true; }
                if (sel != null && selectionHit(ev.getX(), ev.getY()) != G_NONE) { penDown(ev, 0, tt, 0); return true; }
                startFinger(ev);
                return true;
            }
            case MotionEvent.ACTION_POINTER_DOWN: {
                int i = ev.getActionIndex();
                int tt = ev.getToolType(i);
                if (isStylus(tt)) {
                    // 손바닥이 먼저 닿고 펜이 뒤에 닿음 → 손가락 동작 버리고 펜으로
                    lastStylusAt = SystemClock.uptimeMillis();
                    if (gesture == G_FINGER || gesture == G_IGNORE) { endFinger(false); penDown(ev, i, tt, ev.getButtonState()); }
                    return true;
                }
                if (gesture == G_DRAW && gFinger) {
                    // 손가락으로 쓰던 중 두 번째 손가락 → 쓰던 것 버리고 확대/이동
                    cancelPen();
                    startFinger(ev);
                    return true;
                }
                if (gesture == G_FINGER) { fingerPointersChanged(ev); }
                return true;
            }
            case MotionEvent.ACTION_MOVE:
                if (gesture == G_FINGER) fingerMove(ev);
                else if (gesture != G_NONE && gesture != G_IGNORE) penMove(ev);
                return true;
            case MotionEvent.ACTION_POINTER_UP: {
                int i = ev.getActionIndex();
                boolean canceled = Build.VERSION.SDK_INT >= 33 && (ev.getFlags() & MotionEvent.FLAG_CANCELED) != 0;
                if (gesture == G_FINGER) {
                    if (canceled) fMoved = true;
                    fingerPointersChanged(ev);
                } else if (ev.getPointerId(i) == gPointer && gesture != G_IGNORE && gesture != G_NONE) {
                    if (canceled) cancelPen(); else penUp(ev);
                    gesture = G_IGNORE;
                }
                return true;
            }
            case MotionEvent.ACTION_UP:
                if (gesture == G_FINGER) endFinger(true);
                else if (gesture != G_NONE && gesture != G_IGNORE) {
                    boolean canceled = Build.VERSION.SDK_INT >= 33 && (ev.getFlags() & MotionEvent.FLAG_CANCELED) != 0;
                    if (canceled) cancelPen(); else penUp(ev);
                }
                gesture = G_NONE;
                return true;
            case MotionEvent.ACTION_CANCEL:
                if (gesture == G_FINGER) endFinger(false);
                else if (gesture != G_NONE && gesture != G_IGNORE) cancelPen();
                gesture = G_NONE;
                return true;
            default:
                return true;
        }
    }

    /** 닿은 면이 아주 크면 손바닥 */
    private boolean isPalm(MotionEvent ev, int i) {
        float major = ev.getTouchMajor(i);
        return major > dp(48);
    }

    @Override
    public boolean onHoverEvent(MotionEvent ev) {
        int tt = ev.getToolType(0);
        if (isStylus(tt) || tt == MotionEvent.TOOL_TYPE_MOUSE) {
            if (isStylus(tt)) lastStylusAt = SystemClock.uptimeMillis();
            if (ev.getActionMasked() == MotionEvent.ACTION_HOVER_EXIT) hoverX = -1;
            else {
                hoverX = ev.getX();
                hoverY = ev.getY();
                hoverEraser = tt == MotionEvent.TOOL_TYPE_ERASER || ((ev.getButtonState() & MotionEvent.BUTTON_STYLUS_PRIMARY) != 0 && "eraser".equals(buttonAction));
            }
            invalidate();
            return true;
        }
        return super.onHoverEvent(ev);
    }

    @Override
    public boolean onGenericMotionEvent(MotionEvent ev) {
        // 마우스 휠: 위아래 이동, Ctrl + 휠: 확대
        if ((ev.getSource() & InputDevice.SOURCE_CLASS_POINTER) != 0 && ev.getActionMasked() == MotionEvent.ACTION_SCROLL) {
            float v = ev.getAxisValue(MotionEvent.AXIS_VSCROLL), hz = ev.getAxisValue(MotionEvent.AXIS_HSCROLL);
            if ((ev.getMetaState() & KeyEvent.META_CTRL_ON) != 0) zoomAt(ev.getX(), ev.getY(), v > 0 ? 1.12f : 1 / 1.12f);
            else { ty += v * dp(64); tx -= hz * dp(64); clamp(); }
            requestScene();
            notifyPage();
            return true;
        }
        return super.onGenericMotionEvent(ev);
    }

    // ---------- 펜 ----------

    private int effectiveTool(int toolType, int buttons) {
        if (toolType == MotionEvent.TOOL_TYPE_ERASER) return TOOL_ERASER;
        if ((buttons & MotionEvent.BUTTON_STYLUS_PRIMARY) != 0) {
            switch (buttonAction) {
                case "eraser": return TOOL_ERASER;
                case "lasso": return TOOL_LASSO;
                case "search": return TOOL_SEARCH;
                default: return tool;
            }
        }
        if ((buttons & MotionEvent.BUTTON_STYLUS_SECONDARY) != 0) return TOOL_LASSO;
        return tool;
    }

    private void penDown(MotionEvent ev, int index, int toolType, int buttons) {
        float x = ev.getX(index), y = ev.getY(index);
        gPointer = ev.getPointerId(index);
        gFinger = toolType == MotionEvent.TOOL_TYPE_FINGER;
        // 선택한 것 옮기기 · 크기
        if (sel != null) {
            int hit = selectionHit(x, y);
            if (hit != G_NONE) {
                gesture = hit;
                selDownX = x; selDownY = y; selDownDx = sel.dx; selDownDy = sel.dy; selDownSc = sel.sc;
                RectF r = selectionScreenBox();
                selDownDist = Math.max(dp(10), (float) Math.hypot(x - r.left, y - r.top));
                return;
            }
            clearSelection();
        }
        gPage = pageAtScreenY(y);
        int t = effectiveTool(toolType, buttons);
        float lx = px(x), ly = py(y, gPage);
        switch (t) {
            case TOOL_ERASER:
                gesture = G_ERASE;
                eraseRemoved.clear();
                eraseAdded.clear();
                eraseLastX = Float.NaN;
                eraseAt(lx, ly);
                break;
            case TOOL_LASSO:
            case TOOL_SEARCH:
                gesture = t == TOOL_LASSO ? G_LASSO : G_SEARCH;
                loopN = 0;
                addLoop(lx, ly);
                break;
            default:
                gesture = G_DRAW;
                gTool = t;
                gColor = penColor;
                gWidth = penWidth;
                bufN = 0;
                lastP = -1;
                shapeLocked = false;
                predX = Float.NaN;
                addPoint(lx, ly, pressureOf(ev, index, -1, toolType), tiltOf(ev, index, -1, toolType));
                holdX = x; holdY = y;
                removeCallbacks(holdCheck);
                if (shapeAssist) postDelayed(holdCheck, 600);
        }
        invalidate();
    }

    private float pressureOf(MotionEvent ev, int index, int h, int toolType) {
        if (!isStylus(toolType)) return 0.55f;
        float p = h < 0 ? ev.getPressure(index) : ev.getHistoricalPressure(index, h);
        return Math.max(0.02f, Math.min(1f, p));
    }

    private float tiltOf(MotionEvent ev, int index, int h, int toolType) {
        if (!isStylus(toolType)) return 0;
        float t = h < 0 ? ev.getAxisValue(MotionEvent.AXIS_TILT, index) : ev.getHistoricalAxisValue(MotionEvent.AXIS_TILT, index, h);
        return Math.max(0, Math.min(1, t / (float) (Math.PI / 2)));
    }

    private void penMove(MotionEvent ev) {
        int i = ev.findPointerIndex(gPointer);
        if (i < 0) return;
        int tt = ev.getToolType(i);
        if (isStylus(tt)) lastStylusAt = SystemClock.uptimeMillis();
        int hs = ev.getHistorySize();
        switch (gesture) {
            case G_DRAW: {
                if (shapeLocked) return;
                for (int h = 0; h < hs; h++)
                    addPoint(px(ev.getHistoricalX(i, h)), py(ev.getHistoricalY(i, h), gPage), pressureOf(ev, i, h, tt), tiltOf(ev, i, h, tt));
                addPoint(px(ev.getX(i)), py(ev.getY(i), gPage), pressureOf(ev, i, -1, tt), tiltOf(ev, i, -1, tt));
                if (Math.hypot(ev.getX(i) - holdX, ev.getY(i) - holdY) > dp(4)) {
                    holdX = ev.getX(i); holdY = ev.getY(i);
                    removeCallbacks(holdCheck);
                    if (shapeAssist) postDelayed(holdCheck, 600);
                }
                predX = Float.NaN;
                if (predictor != null) {
                    try {
                        MotionEvent p = predictor.predict();
                        if (p != null) {
                            int pi = p.findPointerIndex(gPointer);
                            if (pi < 0) pi = 0;
                            predX = px(p.getX(pi));
                            predY = py(p.getY(pi), gPage);
                            p.recycle();
                        }
                    } catch (Throwable ignored) { }
                }
                break;
            }
            case G_ERASE:
                for (int h = 0; h < hs; h++) eraseAt(px(ev.getHistoricalX(i, h)), py(ev.getHistoricalY(i, h), gPage));
                eraseAt(px(ev.getX(i)), py(ev.getY(i), gPage));
                break;
            case G_LASSO:
            case G_SEARCH:
                addLoop(px(ev.getX(i)), py(ev.getY(i), gPage));
                break;
            case G_SEL_MOVE:
                sel.dx = selDownDx + (ev.getX(i) - selDownX) / scale;
                sel.dy = selDownDy + (ev.getY(i) - selDownY) / scale;
                break;
            case G_SEL_SCALE: {
                RectF r0 = pageRectToScreen(sel.page, new RectF(sel.box.left + sel.dx, sel.box.top + sel.dy, sel.box.left + sel.dx, sel.box.top + sel.dy));
                float d = (float) Math.hypot(ev.getX(i) - r0.left, ev.getY(i) - r0.top);
                sel.sc = Math.max(0.15f, Math.min(8f, selDownSc * d / selDownDist));
                break;
            }
            default:
        }
        invalidate();
    }

    private void penUp(MotionEvent ev) {
        removeCallbacks(holdCheck);
        switch (gesture) {
            case G_DRAW: commitStroke(); break;
            case G_ERASE: commitErase(); break;
            case G_LASSO: finishLasso(); break;
            case G_SEARCH: finishSearch(); break;
            case G_SEL_MOVE:
            case G_SEL_SCALE: commitSelectionTransform(); break;
            default:
        }
        gesture = G_NONE;
        predX = Float.NaN;
        invalidate();
    }

    private void cancelPen() {
        removeCallbacks(holdCheck);
        if (gesture == G_ERASE) commitErase();      // 지운 것은 이미 반영됨 → 실행 취소 기록만
        if (gesture == G_SEL_MOVE || gesture == G_SEL_SCALE) { sel.dx = selDownDx; sel.dy = selDownDy; sel.sc = selDownSc; }
        bufN = 0;
        loopN = 0;
        gesture = G_NONE;
        invalidate();
    }

    private void addPoint(float x, float y, float p, float t) {
        if (bufN > 0) {
            float lx = buf[(bufN - 1) * Stroke.STRIDE], ly = buf[(bufN - 1) * Stroke.STRIDE + 1];
            if (Math.abs(x - lx) < 0.25f && Math.abs(y - ly) < 0.25f) return;
        }
        // 필압은 살짝 부드럽게 (갑자기 굵어지지 않게)
        p = lastP < 0 ? p : lastP * 0.55f + p * 0.45f;
        lastP = p;
        if ((bufN + 1) * Stroke.STRIDE > buf.length) buf = Arrays.copyOf(buf, buf.length * 2);
        int o = bufN * Stroke.STRIDE;
        buf[o] = x; buf[o + 1] = y; buf[o + 2] = p; buf[o + 3] = t;
        bufN++;
    }

    /** 잠깐 멈추면 도형으로 */
    private void onHold() {
        if (gesture != G_DRAW || shapeLocked || !shapeAssist || bufN < 4) return;
        Stroke cur = new Stroke(gTool, gColor, gWidth, Arrays.copyOf(buf, bufN * Stroke.STRIDE), bufN);
        Geom.Shape s = Geom.recognize(cur);
        if (s == null) return;
        buf = Arrays.copyOf(s.stroke.pts, Math.max(s.stroke.pts.length, 64));
        bufN = s.stroke.n;
        shapeLocked = true;
        lastShape = s.kind;
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        Log.i(TAG, "SHAPE " + s.kind + " points " + bufN);
        invalidate();
    }

    private void commitStroke() {
        if (bufN == 0) return;
        Stroke s = new Stroke(gTool, gColor, gWidth, Arrays.copyOf(buf, bufN * Stroke.STRIDE), bufN);
        bufN = 0;
        pages.get(gPage).add(s);
        push(new Edit(gPage, Collections.emptyList(), Collections.singletonList(s)));
        redrawPageRect(gPage, s.bounds());
        if (listener != null) listener.onEdited(gPage);
    }

    // ---------- 지우개 ----------

    private void eraseAt(float x, float y) {
        float r = dp(eraserDp) / scale;
        if (!Float.isNaN(eraseLastX)) {
            // 빠르게 문질러도 사이를 빠뜨리지 않게
            float d = Geom.dist(eraseLastX, eraseLastY, x, y);
            int steps = (int) (d / (r * 0.5f));
            for (int k = 1; k < steps; k++) eraseOne(eraseLastX + (x - eraseLastX) * k / steps, eraseLastY + (y - eraseLastY) * k / steps, r);
        }
        eraseOne(x, y, r);
        eraseLastX = x;
        eraseLastY = y;
    }

    private void eraseOne(float x, float y, float r) {
        List<Stroke> list = pages.get(gPage);
        float[] dirty = null;
        for (int i = list.size() - 1; i >= 0; i--) {
            Stroke s = list.get(i);
            if (hidden.contains(s)) continue;
            List<Stroke> pieces;
            if (eraserPartial) {
                pieces = Geom.eraseInside(s, x, y, r);
                if (pieces == null) continue;
            } else {
                if (!Geom.hits(s, x, y, r)) continue;
                pieces = Collections.emptyList();
            }
            list.remove(i);
            list.addAll(pieces);
            if (eraseAdded.contains(s)) eraseAdded.remove(s); else eraseRemoved.add(s);
            eraseAdded.addAll(pieces);
            dirty = grow(dirty, s.bounds());
        }
        if (dirty != null) redrawPageRect(gPage, dirty);
    }

    private void commitErase() {
        if (!eraseRemoved.isEmpty() || !eraseAdded.isEmpty()) {
            push(new Edit(gPage, new ArrayList<>(eraseRemoved), new ArrayList<>(eraseAdded)));
            if (listener != null) listener.onEdited(gPage);
        }
        eraseRemoved.clear();
        eraseAdded.clear();
        eraseLastX = Float.NaN;
    }

    private static float[] grow(float[] a, float[] b) {
        if (a == null) return b.clone();
        return new float[]{Math.min(a[0], b[0]), Math.min(a[1], b[1]), Math.max(a[2], b[2]), Math.max(a[3], b[3])};
    }

    // ---------- 올가미 · 동그라미 검색 ----------

    private void addLoop(float x, float y) {
        if (loopN > 0 && Math.abs(loop[(loopN - 1) * 2] - x) + Math.abs(loop[(loopN - 1) * 2 + 1] - y) < 1f) return;
        if ((loopN + 1) * 2 > loop.length) loop = Arrays.copyOf(loop, loop.length * 2);
        loop[loopN * 2] = x;
        loop[loopN * 2 + 1] = y;
        loopN++;
    }

    private void finishLasso() {
        List<Stroke> picked = new ArrayList<>();
        if (loopN >= 3) for (Stroke s : pages.get(gPage)) if (Geom.lassoed(loop, loopN, s)) picked.add(s);
        loopN = 0;
        if (picked.isEmpty()) { Log.i(TAG, "LASSO none"); return; }
        select(gPage, picked);
        Log.i(TAG, "LASSO picked " + picked.size());
    }

    private void finishSearch() {
        if (loopN < 3) { loopN = 0; return; }
        float l = Float.MAX_VALUE, t = Float.MAX_VALUE, r = -Float.MAX_VALUE, b = -Float.MAX_VALUE;
        for (int i = 0; i < loopN; i++) {
            l = Math.min(l, loop[i * 2]); r = Math.max(r, loop[i * 2]);
            t = Math.min(t, loop[i * 2 + 1]); b = Math.max(b, loop[i * 2 + 1]);
        }
        loopN = 0;
        float padU = Math.max(r - l, b - t) * 0.06f + 4;
        RectF rect = new RectF(Math.max(0, l - padU), Math.max(0, t - padU), Math.min(nb.pageW(gPage), r + padU), Math.min(nb.pageH(gPage), b + padU));
        if (rect.width() < 8 || rect.height() < 8) return;
        Log.i(TAG, "SEARCH page " + gPage + " " + rect.toShortString());
        if (listener != null) listener.onSearch(gPage, rect);
    }

    // ---------- 선택 ----------

    void select(int page, List<Stroke> items) {
        sel = new Selection();
        sel.page = page;
        sel.items = new ArrayList<>(items);
        float[] u = Geom.union(items);
        sel.box = new RectF(u[0], u[1], u[2], u[3]);
        hidden.clear();
        hidden.addAll(items);
        requestScene();
        if (listener != null) listener.onSelection(selectionScreenBox());
    }

    void clearSelection() {
        if (sel == null) return;
        sel = null;
        hidden.clear();
        requestScene();
        if (listener != null) listener.onSelection(null);
    }

    private int selectionHit(float x, float y) {
        RectF r = selectionScreenBox();
        if (r == null) return G_NONE;
        if (Math.hypot(x - r.right, y - r.bottom) < dp(26)) return G_SEL_SCALE;
        RectF in = new RectF(r);
        in.inset(-dp(8), -dp(8));
        return in.contains(x, y) ? G_SEL_MOVE : G_NONE;
    }

    private void commitSelectionTransform() {
        if (sel == null) return;
        if (Math.abs(sel.dx) < 0.01f && Math.abs(sel.dy) < 0.01f && Math.abs(sel.sc - 1) < 0.001f) { invalidate(); return; }
        List<Stroke> moved = new ArrayList<>();
        for (Stroke s : sel.items) moved.add(s.transformed(sel.box.left, sel.box.top, sel.sc, sel.dx, sel.dy));
        replaceSelection(moved);
    }

    /** 선택한 획을 새 획들로 바꾸고 (실행 취소 하나) 계속 선택 */
    private void replaceSelection(List<Stroke> next) {
        Selection s = sel;
        Edit e = new Edit(s.page, new ArrayList<>(s.items), new ArrayList<>(next));
        List<Stroke> list = pages.get(s.page);
        removeIdentity(list, s.items);
        list.addAll(next);
        push(e);
        if (next.isEmpty()) { sel = null; hidden.clear(); requestScene(); if (listener != null) listener.onSelection(null); }
        else select(s.page, next);
        if (listener != null) listener.onEdited(s.page);
    }

    void recolorSelection(int color) {
        if (sel == null) return;
        List<Stroke> next = new ArrayList<>();
        for (Stroke s : sel.items) next.add(s.recolored(s.isHighlighter() ? (color & 0x00FFFFFF) | 0xFF000000 : color));
        replaceSelection(next);
    }

    void deleteSelection() {
        if (sel == null) return;
        replaceSelection(new ArrayList<>());
    }

    void duplicateSelection() {
        if (sel == null) return;
        Selection s = sel;
        List<Stroke> copies = new ArrayList<>();
        for (Stroke st : s.items) copies.add(st.transformed(s.box.left, s.box.top, 1, 24, 24));
        pages.get(s.page).addAll(copies);
        push(new Edit(s.page, new ArrayList<>(), new ArrayList<>(copies)));
        select(s.page, copies);
        if (listener != null) listener.onEdited(s.page);
    }

    void searchSelection() {
        if (sel == null || listener == null) return;
        RectF r = new RectF(sel.box);
        r.inset(-8, -8);
        listener.onSearch(sel.page, r);
    }

    // ---------- 실행 취소 ----------

    private void push(Edit e) {
        undoStack.add(e);
        if (undoStack.size() > 300) undoStack.remove(0);
        redoStack.clear();
        notifyHistory();
    }

    boolean canUndo() { return !undoStack.isEmpty(); }
    boolean canRedo() { return !redoStack.isEmpty(); }

    void undo() {
        if (undoStack.isEmpty()) return;
        clearSelection();
        Edit e = undoStack.remove(undoStack.size() - 1);
        List<Stroke> list = pages.get(e.page);
        removeIdentity(list, e.added);
        list.addAll(e.removed);
        redoStack.add(e);
        afterHistory(e);
    }

    void redo() {
        if (redoStack.isEmpty()) return;
        clearSelection();
        Edit e = redoStack.remove(redoStack.size() - 1);
        List<Stroke> list = pages.get(e.page);
        removeIdentity(list, e.removed);
        list.addAll(e.added);
        undoStack.add(e);
        afterHistory(e);
    }

    private void afterHistory(Edit e) {
        float[] d = null;
        for (Stroke s : e.removed) d = grow(d, s.bounds());
        for (Stroke s : e.added) d = grow(d, s.bounds());
        redrawPageRect(e.page, d);
        notifyHistory();
        if (listener != null) listener.onEdited(e.page);
        Log.i(TAG, "HISTORY undo " + undoStack.size() + " redo " + redoStack.size());
    }

    /** 페이지를 더하거나 지우면 이전 기록의 페이지 번호가 어긋나서 비움 */
    void clearHistory() {
        undoStack.clear();
        redoStack.clear();
        notifyHistory();
    }

    private static void removeIdentity(List<Stroke> list, List<Stroke> rm) {
        if (rm.isEmpty()) return;
        Set<Stroke> set = Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        set.addAll(rm);
        list.removeIf(set::contains);
    }

    private void notifyHistory() { if (listener != null) listener.onHistory(canUndo(), canRedo()); }

    private int lastNotifiedPage = -1;

    private void notifyPage() {
        int p = currentPage();
        if (p != lastNotifiedPage && listener != null) { lastNotifiedPage = p; listener.onPage(p, pageTop.length); }
    }

    // ---------- 손가락: 옮기기 · 확대 · 두/세 손가락 톡 ----------

    private void startFinger(MotionEvent ev) {
        gesture = G_FINGER;
        scroller.forceFinished(true);
        gesturing = true;
        fMax = ev.getPointerCount();
        fDownAt = SystemClock.uptimeMillis();
        fMoved = false;
        for (int i = 0; i < ev.getPointerCount() && i < 10; i++) { fStartX[i] = ev.getX(i); fStartY[i] = ev.getY(i); }
        if (velocity != null) velocity.recycle();
        velocity = VelocityTracker.obtain();
        velocity.addMovement(ev);
        fingerPointersChanged(ev);
    }

    private void fingerPointersChanged(MotionEvent ev) {
        int skip = -1;
        int a = ev.getActionMasked();
        if (a == MotionEvent.ACTION_POINTER_UP) skip = ev.getActionIndex();
        int count = 0;
        float sx = 0, sy = 0;
        for (int i = 0; i < ev.getPointerCount(); i++) {
            if (i == skip) continue;
            sx += ev.getX(i); sy += ev.getY(i); count++;
            if (a == MotionEvent.ACTION_POINTER_DOWN && i == ev.getActionIndex() && i < 10) { fStartX[i] = ev.getX(i); fStartY[i] = ev.getY(i); }
        }
        if (count == 0) return;
        fMax = Math.max(fMax, a == MotionEvent.ACTION_POINTER_UP ? ev.getPointerCount() : ev.getPointerCount());
        fLastFocusX = sx / count;
        fLastFocusY = sy / count;
        fLastSpan = span(ev, skip, fLastFocusX, fLastFocusY, count);
        fLastCount = count;
    }

    private float span(MotionEvent ev, int skip, float fx, float fy, int count) {
        if (count < 2) return 0;
        float d = 0;
        for (int i = 0; i < ev.getPointerCount(); i++) {
            if (i == skip) continue;
            d += Math.hypot(ev.getX(i) - fx, ev.getY(i) - fy);
        }
        return d / count;
    }

    private void fingerMove(MotionEvent ev) {
        if (velocity != null) velocity.addMovement(ev);
        int count = ev.getPointerCount();
        float sx = 0, sy = 0;
        for (int i = 0; i < count; i++) {
            sx += ev.getX(i); sy += ev.getY(i);
            if (i < 10 && Math.hypot(ev.getX(i) - fStartX[i], ev.getY(i) - fStartY[i]) > dp(10)) fMoved = true;
        }
        float fx = sx / count, fy = sy / count;
        if (count != fLastCount) { fLastFocusX = fx; fLastFocusY = fy; fLastSpan = span(ev, -1, fx, fy, count); fLastCount = count; return; }
        tx += fx - fLastFocusX;
        ty += fy - fLastFocusY;
        if (count >= 2) {
            float sp = span(ev, -1, fx, fy, count);
            if (fLastSpan > dp(8) && sp > dp(8)) zoomAt(fx, fy, sp / fLastSpan);
            fLastSpan = sp;
        }
        fLastFocusX = fx;
        fLastFocusY = fy;
        clamp();
        notifyPage();
        invalidate();
    }

    private void zoomAt(float fx, float fy, float k) {
        float old = scale;
        scale = Math.max(fitScale * 0.35f, Math.min(fitScale * 6f, scale * k));
        float real = scale / old;
        tx = fx - (fx - tx) * real;
        ty = fy - (fy - ty) * real;
        clamp();
        if (sel != null && listener != null) listener.onSelection(selectionScreenBox());
    }

    private void endFinger(boolean up) {
        long dur = SystemClock.uptimeMillis() - fDownAt;
        boolean tap = up && !fMoved && dur < 300;
        if (tap && fMax == 2) { Log.i(TAG, "GESTURE two-finger tap → undo"); undo(); }
        else if (tap && fMax >= 3) { Log.i(TAG, "GESTURE three-finger tap → redo"); redo(); }
        else if (tap && fMax == 1 && sel != null) clearSelection();
        boolean fling = false;
        if (up && fMoved && fMax == 1 && velocity != null) {
            velocity.computeCurrentVelocity(1000);
            float vx = velocity.getXVelocity(), vy = velocity.getYVelocity();
            if (Math.abs(vy) > dp(300) || Math.abs(vx) > dp(300)) {
                int minX = Math.round(Math.min(tx, getWidth() - docW * scale - pad)), maxX = Math.round(Math.max(tx, pad));
                int minY = Math.round(getHeight() - docH * scale - pad * 3), maxY = Math.round(pad);
                scroller.fling(Math.round(tx), Math.round(ty), Math.round(vx), Math.round(vy), minX, maxX, Math.min(minY, maxY), maxY);
                fling = true;
                postInvalidateOnAnimation();
            }
        }
        if (velocity != null) { velocity.recycle(); velocity = null; }
        gesture = G_NONE;
        if (!fling) { gesturing = false; requestScene(); }
        if (sel != null && listener != null) listener.onSelection(selectionScreenBox());
    }

    @Override
    public void computeScroll() {
        if (scroller.computeScrollOffset()) {
            tx = scroller.getCurrX();
            ty = scroller.getCurrY();
            clamp();
            notifyPage();
            postInvalidateOnAnimation();
            if (scroller.isFinished()) { gesturing = false; requestScene(); }
        } else if (gesturing && gesture != G_FINGER) {
            gesturing = false;
            requestScene();
        }
    }
}

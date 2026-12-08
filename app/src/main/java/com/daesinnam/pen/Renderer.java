package com.daesinnam.pen;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

import java.util.Collection;
import java.util.List;

/** 획 · 종이 그리기 (페이지 단위 좌표 — 부르는 쪽이 Canvas에 확대를 걸어 둠) */
final class Renderer {
    private Renderer() { }

    private static final Paint FILL = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Paint LINE = new Paint(Paint.ANTI_ALIAS_FLAG);
    static {
        FILL.setStyle(Paint.Style.FILL);
        LINE.setStyle(Paint.Style.STROKE);
        LINE.setStrokeJoin(Paint.Join.ROUND);
    }

    /** 페이지의 획들: 형광펜을 먼저(글씨 아래), 나머지를 그 위에. clip(페이지 단위)과 겹치는 것만 */
    static void drawPageInk(Canvas c, List<Stroke> strokes, RectF clip, Collection<Stroke> hidden) {
        for (int pass = 0; pass < 2; pass++) {
            for (int i = 0, n = strokes.size(); i < n; i++) {
                Stroke s = strokes.get(i);
                if (s.isHighlighter() != (pass == 0)) continue;
                if (hidden != null && hidden.contains(s)) continue;
                if (clip != null) {
                    float[] b = s.bounds();
                    if (b[2] < clip.left || b[0] > clip.right || b[3] < clip.top || b[1] > clip.bottom) continue;
                }
                draw(c, s);
            }
        }
    }

    static void draw(Canvas c, Stroke s) {
        if (s.n == 0) return;
        switch (s.tool) {
            case Stroke.HIGHLIGHTER: {
                LINE.setColor(s.color);
                LINE.setAlpha(Math.min(Color.alpha(s.color), 110));
                LINE.setStrokeWidth(s.width);
                LINE.setStrokeCap(Paint.Cap.SQUARE);
                c.drawPath(polyline(s), LINE);
                break;
            }
            case Stroke.MARKER: {
                LINE.setColor(s.color);
                LINE.setStrokeWidth(s.width);
                LINE.setStrokeCap(Paint.Cap.ROUND);
                c.drawPath(polyline(s), LINE);
                break;
            }
            default: {
                FILL.setColor(s.color);
                if (s.tool == Stroke.PENCIL) {
                    // 연필: 눕힐수록(기울기) 연하게
                    float tilt = 0;
                    for (int i = 0; i < s.n; i++) tilt += s.t(i);
                    tilt /= s.n;
                    FILL.setAlpha(Math.round(Color.alpha(s.color) * (0.78f - 0.4f * tilt)));
                }
                c.drawPath(outline(s), FILL);
            }
        }
    }

    /** 굵기 그대로인 선 (형광펜 · 마커) */
    static Path polyline(Stroke s) {
        if (s.renderCache instanceof Path && s.tool >= Stroke.HIGHLIGHTER) return (Path) s.renderCache;
        Path p = new Path();
        p.moveTo(s.x(0), s.y(0));
        if (s.n == 1) p.lineTo(s.x(0) + 0.01f, s.y(0));
        for (int i = 1; i < s.n; i++) {
            // 가운데 점을 거치는 부드러운 곡선
            if (i < s.n - 1) p.quadTo(s.x(i), s.y(i), (s.x(i) + s.x(i + 1)) / 2, (s.y(i) + s.y(i + 1)) / 2);
            else p.lineTo(s.x(i), s.y(i));
        }
        s.renderCache = p;
        return p;
    }

    /**
     * 필압에 따라 굵기가 바뀌는 획의 테두리 (한 덩어리 도형 → 반투명이어도 겹친 데가 진해지지 않음).
     * 왼쪽 가장자리 → 끝 반원 → 오른쪽 가장자리(거꾸로) → 시작 반원.
     */
    static Path outline(Stroke s) {
        if (s.renderCache instanceof Path && s.tool < Stroke.HIGHLIGHTER) return (Path) s.renderCache;
        Path p = new Path();
        p.setFillType(Path.FillType.WINDING);
        int n = s.n;
        float[] lx = new float[n], ly = new float[n], rx = new float[n], ry = new float[n], ang = new float[n];
        int m = 0;
        float lastX = Float.NaN, lastY = Float.NaN;
        int[] idx = new int[n];
        for (int i = 0; i < n; i++) {
            // 같은 자리 점은 건너뜀 (방향을 못 정함)
            if (m > 0 && Math.abs(s.x(i) - lastX) < 0.05f && Math.abs(s.y(i) - lastY) < 0.05f) { idx[m - 1] = i; continue; }
            idx[m++] = i;
            lastX = s.x(i); lastY = s.y(i);
        }
        if (m < 2) {
            float r = s.halfWidth(0);
            p.addCircle(s.x(0), s.y(0), Math.max(r, 0.3f), Path.Direction.CW);
            s.renderCache = p;
            return p;
        }
        for (int k = 0; k < m; k++) {
            int i = idx[k];
            int a = idx[Math.max(0, k - 1)], b = idx[Math.min(m - 1, k + 1)];
            float dx = s.x(b) - s.x(a), dy = s.y(b) - s.y(a);
            float len = (float) Math.hypot(dx, dy);
            if (len < 1e-4f) { dx = 1; dy = 0; len = 1; }
            dx /= len; dy /= len;
            float hw = Math.max(0.25f, s.halfWidth(i));
            float nx = -dy * hw, ny = dx * hw;
            lx[k] = s.x(i) + nx; ly[k] = s.y(i) + ny;
            rx[k] = s.x(i) - nx; ry[k] = s.y(i) - ny;
            ang[k] = (float) Math.toDegrees(Math.atan2(dy, dx));
        }
        p.moveTo(lx[0], ly[0]);
        for (int k = 1; k < m; k++) p.lineTo(lx[k], ly[k]);
        int e = idx[m - 1];
        float he = Math.max(0.25f, s.halfWidth(e));
        p.arcTo(new RectF(s.x(e) - he, s.y(e) - he, s.x(e) + he, s.y(e) + he), ang[m - 1] + 90, -180, false);
        for (int k = m - 1; k >= 0; k--) p.lineTo(rx[k], ry[k]);
        int st = idx[0];
        float hs = Math.max(0.25f, s.halfWidth(st));
        p.arcTo(new RectF(s.x(st) - hs, s.y(st) - hs, s.x(st) + hs, s.y(st) + hs), ang[0] - 90, -180, false);
        p.close();
        s.renderCache = p;
        return p;
    }

    // ---------- 종이 ----------

    static final int PAPER_WHITE = 0xFFFFFFFF, PAPER_CREAM = 0xFFFBF6E9;
    private static final Paint PAPER = new Paint(Paint.ANTI_ALIAS_FLAG);

    static int paperColor(String color) { return "cream".equals(color) ? PAPER_CREAM : PAPER_WHITE; }

    /** 종이 무늬 (blank 무지 / lined 줄 / grid 모눈 / dot 점) — w × h 페이지 단위 */
    static void drawPaper(Canvas c, String paper, String color, float w, float h, RectF clip) {
        PAPER.setStyle(Paint.Style.FILL);
        PAPER.setColor(paperColor(color));
        c.drawRect(0, 0, w, h, PAPER);
        if (paper == null || "blank".equals(paper)) return;
        float top = clip == null ? 0 : Math.max(0, clip.top), bottom = clip == null ? h : Math.min(h, clip.bottom);
        switch (paper) {
            case "lined": {
                PAPER.setStyle(Paint.Style.STROKE);
                PAPER.setStrokeWidth(1.1f);
                PAPER.setColor(0xFFC5D0E6);
                float gap = 34;
                for (float y = 110; y < h - 30; y += gap) if (y >= top - 2 && y <= bottom + 2) c.drawLine(0, y, w, y, PAPER);
                PAPER.setColor(0xFFF0B4B4);
                c.drawLine(90, 0, 90, h, PAPER);
                break;
            }
            case "grid": {
                PAPER.setStyle(Paint.Style.STROKE);
                PAPER.setStrokeWidth(0.9f);
                PAPER.setColor(0xFFD6DCE8);
                float gap = 33.33f;
                for (float x = gap; x < w; x += gap) c.drawLine(x, top, x, bottom, PAPER);
                for (float y = gap; y < h; y += gap) if (y >= top - 2 && y <= bottom + 2) c.drawLine(0, y, w, y, PAPER);
                break;
            }
            case "dot": {
                PAPER.setStyle(Paint.Style.FILL);
                PAPER.setColor(0xFFB9C1D1);
                float gap = 33.33f;
                for (float y = gap; y < h; y += gap) {
                    if (y < top - 2 || y > bottom + 2) continue;
                    for (float x = gap; x < w; x += gap) c.drawCircle(x, y, 1.7f, PAPER);
                }
                break;
            }
            default:
        }
    }
}

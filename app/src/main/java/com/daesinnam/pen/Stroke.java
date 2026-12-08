package com.daesinnam.pen;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * 획 하나. 좌표는 페이지 단위(가로 1000) — 화면 크기 · 확대와 상관없음.
 * pts = [x, y, 필압(0~1), 기울기(0~1, 0이면 세움), x, y, ...] (점마다 4개)
 * 바꾸지 않는 값으로 다룸: 옮기기 · 크기 · 색 바꾸기는 새 획을 만듦 (실행 취소가 쉬움).
 */
public final class Stroke {
    public static final int FOUNTAIN = 0, BALL = 1, PENCIL = 2, HIGHLIGHTER = 3, MARKER = 4;
    public static final int STRIDE = 4;

    public final int tool;
    public final int color;      // ARGB
    public final float width;    // 기본 굵기(페이지 단위)
    public final float[] pts;
    public final int n;          // 점 개수

    /** 화면 그리기용 캐시 (Renderer가 채움, 저장 안 함) */
    public Object renderCache;
    private float[] bounds;

    public Stroke(int tool, int color, float width, float[] pts, int n) {
        this.tool = tool;
        this.color = color;
        this.width = width;
        this.pts = pts;
        this.n = n;
    }

    public float x(int i) { return pts[i * STRIDE]; }
    public float y(int i) { return pts[i * STRIDE + 1]; }
    public float p(int i) { return pts[i * STRIDE + 2]; }
    public float t(int i) { return pts[i * STRIDE + 3]; }

    public boolean isHighlighter() { return tool == HIGHLIGHTER; }

    /** 이 획이 차지하는 칸 [왼, 위, 오른, 아래] — 굵기 포함 */
    public float[] bounds() {
        if (bounds == null) {
            float l = Float.MAX_VALUE, t = Float.MAX_VALUE, r = -Float.MAX_VALUE, b = -Float.MAX_VALUE;
            for (int i = 0; i < n; i++) {
                float x = x(i), y = y(i);
                if (x < l) l = x; if (x > r) r = x;
                if (y < t) t = y; if (y > b) b = y;
            }
            float pad = maxHalfWidth() + 1;
            bounds = new float[]{l - pad, t - pad, r + pad, b + pad};
        }
        return bounds;
    }

    /** 점 i에서 그릴 굵기의 절반 (펜 종류 · 필압 · 기울기 반영) */
    public float halfWidth(int i) {
        float p = Math.max(0.05f, Math.min(1f, p(i)));
        float tilt = t(i);
        switch (tool) {
            case FOUNTAIN: return width * (0.25f + 0.85f * p) * 0.5f;
            case BALL: return width * (0.8f + 0.25f * p) * 0.5f;
            case PENCIL: return width * (0.55f + 0.45f * p) * (1f + 2.2f * tilt) * 0.5f;
            default: return width * 0.5f;
        }
    }

    public float maxHalfWidth() {
        float m = width * 0.5f;
        for (int i = 0; i < n; i++) m = Math.max(m, halfWidth(i));
        return m;
    }

    public Stroke withPoints(float[] p, int count) { return new Stroke(tool, color, width, p, count); }

    public Stroke recolored(int c) { return new Stroke(tool, c, width, pts.clone(), n); }

    /** (ox, oy)를 기준으로 sx배 키운 뒤 (dx, dy)만큼 옮긴 새 획 */
    public Stroke transformed(float ox, float oy, float s, float dx, float dy) {
        float[] q = pts.clone();
        for (int i = 0; i < n; i++) {
            q[i * STRIDE] = ox + (q[i * STRIDE] - ox) * s + dx;
            q[i * STRIDE + 1] = oy + (q[i * STRIDE + 1] - oy) * s + dy;
        }
        return new Stroke(tool, color, s == 1f ? width : width * s, q, n);
    }

    // ---------- 저장 ----------

    static final int MAGIC = 0x444E5031; // "DNP1"

    public static void writePage(DataOutputStream out, List<Stroke> strokes) throws IOException {
        out.writeInt(MAGIC);
        out.writeInt(strokes.size());
        for (Stroke s : strokes) {
            out.writeByte(s.tool);
            out.writeInt(s.color);
            out.writeFloat(s.width);
            out.writeInt(s.n);
            for (int i = 0; i < s.n * STRIDE; i++) out.writeFloat(s.pts[i]);
        }
    }

    public static List<Stroke> readPage(DataInputStream in) throws IOException {
        if (in.readInt() != MAGIC) throw new IOException("not a pen page");
        int count = in.readInt();
        List<Stroke> list = new ArrayList<>(Math.max(0, Math.min(count, 100000)));
        for (int k = 0; k < count; k++) {
            int tool = in.readByte();
            int color = in.readInt();
            float w = in.readFloat();
            int n = in.readInt();
            if (n < 0 || n > 1_000_000) throw new IOException("bad stroke");
            float[] p = new float[n * STRIDE];
            for (int i = 0; i < p.length; i++) p[i] = in.readFloat();
            list.add(new Stroke(tool, color, w, p, n));
        }
        return list;
    }
}

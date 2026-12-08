package com.daesinnam.pen;

import java.util.ArrayList;
import java.util.List;

/**
 * 획 계산 (안드로이드 없이 시험할 수 있게 순수 자바):
 * 도형 자동 보정, 지우개(획 / 부분), 올가미 고르기.
 */
public final class Geom {
    private Geom() { }

    public static final class Shape {
        public final String kind;
        public final Stroke stroke;
        Shape(String kind, Stroke stroke) { this.kind = kind; this.stroke = stroke; }
    }

    // ---------- 도형 자동 보정 ----------

    /** 대충 그린 직선 · 원 · 타원 · 세모 · 네모를 반듯하게. 해당 없으면 null */
    public static Shape recognize(Stroke s) {
        if (s.n < 4) return null;
        float len = 0;
        for (int i = 1; i < s.n; i++) len += dist(s.x(i - 1), s.y(i - 1), s.x(i), s.y(i));
        float[] b = rawBounds(s);
        float w = b[2] - b[0], h = b[3] - b[1];
        float diag = (float) Math.hypot(w, h);
        if (diag < 12) return null;
        float avgP = 0, avgT = 0;
        for (int i = 0; i < s.n; i++) { avgP += s.p(i); avgT += s.t(i); }
        avgP /= s.n; avgT /= s.n;

        float x0 = s.x(0), y0 = s.y(0), x1 = s.x(s.n - 1), y1 = s.y(s.n - 1);
        float chord = dist(x0, y0, x1, y1);

        // 직선: 모든 점이 처음-끝을 잇는 선에 가까움
        if (chord > 20 && chord > 0.8f * len) {
            float maxDev = 0;
            for (int i = 0; i < s.n; i++) maxDev = Math.max(maxDev, segDist(s.x(i), s.y(i), x0, y0, x1, y1));
            if (maxDev < Math.max(3f, 0.06f * chord)) {
                float[] e = snapAngle(x0, y0, x1, y1);
                return new Shape("line", build(s, new float[]{x0, y0, e[0], e[1]}, false, avgP, avgT));
            }
        }

        // 닫힌 모양: 끝이 처음 근처로 돌아옴
        if (dist(x0, y0, x1, y1) > 0.3f * diag || len < 2.2f * diag) return null;
        float[] xy = new float[s.n * 2];
        for (int i = 0; i < s.n; i++) { xy[i * 2] = s.x(i); xy[i * 2 + 1] = s.y(i); }
        float[] poly = closedCorners(xy, s.n, 0.07f * diag);
        int corners = poly.length / 2;
        if (corners == 3) {
            return new Shape("triangle", build(s, poly, true, avgP, avgT));
        }
        if (corners == 4) {
            if (rightAngled(poly)) {
                // 거의 똑바로 선 네모면 가로세로에 맞춤
                float[] r = axisAligned(poly) ? new float[]{b[0], b[1], b[2], b[1], b[2], b[3], b[0], b[3]} : poly;
                return new Shape("rect", build(s, r, true, avgP, avgT));
            }
            return new Shape("quad", build(s, poly, true, avgP, avgT));
        }
        // 원 · 타원: 중심에서 잰 거리가 고름
        float cx = (b[0] + b[2]) / 2, cy = (b[1] + b[3]) / 2, rx = w / 2, ry = h / 2;
        if (rx < 4 || ry < 4) return null;
        float err = 0;
        for (int i = 0; i < s.n; i++) {
            float dx = (s.x(i) - cx) / rx, dy = (s.y(i) - cy) / ry;
            err += Math.abs((float) Math.sqrt(dx * dx + dy * dy) - 1f);
        }
        err /= s.n;
        if (err > 0.16f) return null;
        boolean circle = Math.abs(rx - ry) < 0.12f * Math.max(rx, ry);
        if (circle) { float r = (rx + ry) / 2; rx = r; ry = r; }
        int segs = 72;
        float[] e = new float[segs * 2 + 2];
        for (int i = 0; i <= segs; i++) {
            double a = Math.PI * 2 * i / segs - Math.PI / 2;
            e[i * 2] = cx + (float) Math.cos(a) * rx;
            e[i * 2 + 1] = cy + (float) Math.sin(a) * ry;
        }
        return new Shape(circle ? "circle" : "ellipse", fromXY(s, e, segs + 1, avgP, avgT));
    }

    /** 45° 단위 가까이면 맞춤 (4° 이내) */
    static float[] snapAngle(float x0, float y0, float x1, float y1) {
        double a = Math.atan2(y1 - y0, x1 - x0);
        double step = Math.PI / 4;
        double snapped = Math.round(a / step) * step;
        if (Math.abs(a - snapped) < Math.toRadians(4)) {
            double l = Math.hypot(x1 - x0, y1 - y0);
            return new float[]{(float) (x0 + Math.cos(snapped) * l), (float) (y0 + Math.sin(snapped) * l)};
        }
        return new float[]{x1, y1};
    }

    /** 꼭짓점 목록을 잘게 나눈 점으로 된 획으로 */
    static Stroke build(Stroke src, float[] corners, boolean closed, float p, float t) {
        int c = corners.length / 2;
        List<float[]> out = new ArrayList<>();
        int edges = closed ? c : c - 1;
        for (int k = 0; k < edges; k++) {
            float ax = corners[k * 2], ay = corners[k * 2 + 1];
            float bx = corners[((k + 1) % c) * 2], by = corners[((k + 1) % c) * 2 + 1];
            int steps = Math.max(1, (int) (dist(ax, ay, bx, by) / 4));
            for (int i = 0; i < steps; i++) out.add(new float[]{ax + (bx - ax) * i / steps, ay + (by - ay) * i / steps});
        }
        float lx = closed ? corners[0] : corners[(c - 1) * 2], ly = closed ? corners[1] : corners[(c - 1) * 2 + 1];
        out.add(new float[]{lx, ly});
        float[] xy = new float[out.size() * 2];
        for (int i = 0; i < out.size(); i++) { xy[i * 2] = out.get(i)[0]; xy[i * 2 + 1] = out.get(i)[1]; }
        return fromXY(src, xy, out.size(), p, t);
    }

    static Stroke fromXY(Stroke src, float[] xy, int n, float p, float t) {
        float[] q = new float[n * Stroke.STRIDE];
        for (int i = 0; i < n; i++) {
            q[i * Stroke.STRIDE] = xy[i * 2];
            q[i * Stroke.STRIDE + 1] = xy[i * 2 + 1];
            q[i * Stroke.STRIDE + 2] = p;
            q[i * Stroke.STRIDE + 3] = t;
        }
        return src.withPoints(q, n);
    }

    /** 닫힌 선을 단순하게 줄여 꼭짓점만 (Ramer–Douglas–Peucker, 시작점에서 가장 먼 점으로 둘로 나눠서) */
    static float[] closedCorners(float[] xy, int n, float eps) {
        int far = 0;
        float best = -1;
        for (int i = 0; i < n; i++) {
            float d = dist(xy[0], xy[1], xy[i * 2], xy[i * 2 + 1]);
            if (d > best) { best = d; far = i; }
        }
        List<Integer> keep = new ArrayList<>();
        keep.add(0);
        rdp(xy, 0, far, eps, keep);
        keep.add(far);
        rdp(xy, far, n - 1, eps, keep);
        // 시작/끝(거의 같은 점) 합치기 + 정렬
        java.util.TreeSet<Integer> set = new java.util.TreeSet<>(keep);
        List<float[]> pts = new ArrayList<>();
        for (int i : set) if (i != n - 1) pts.add(new float[]{xy[i * 2], xy[i * 2 + 1]});
        // 너무 가까운 꼭짓점, 거의 일직선인 꼭짓점 지우기
        boolean changed = true;
        while (changed && pts.size() > 3) {
            changed = false;
            for (int i = 0; i < pts.size() && pts.size() > 3; i++) {
                float[] a = pts.get((i - 1 + pts.size()) % pts.size()), m = pts.get(i), c = pts.get((i + 1) % pts.size());
                if (segDist(m[0], m[1], a[0], a[1], c[0], c[1]) < eps) { pts.remove(i); changed = true; break; }
            }
        }
        float[] out = new float[pts.size() * 2];
        for (int i = 0; i < pts.size(); i++) { out[i * 2] = pts.get(i)[0]; out[i * 2 + 1] = pts.get(i)[1]; }
        return out;
    }

    static void rdp(float[] xy, int a, int b, float eps, List<Integer> keep) {
        if (b <= a + 1) return;
        float maxD = -1;
        int idx = -1;
        for (int i = a + 1; i < b; i++) {
            float d = segDist(xy[i * 2], xy[i * 2 + 1], xy[a * 2], xy[a * 2 + 1], xy[b * 2], xy[b * 2 + 1]);
            if (d > maxD) { maxD = d; idx = i; }
        }
        if (maxD > eps) {
            rdp(xy, a, idx, eps, keep);
            keep.add(idx);
            rdp(xy, idx, b, eps, keep);
        }
    }

    static boolean rightAngled(float[] q) {
        for (int i = 0; i < 4; i++) {
            float ax = q[((i + 3) % 4) * 2] - q[i * 2], ay = q[((i + 3) % 4) * 2 + 1] - q[i * 2 + 1];
            float bx = q[((i + 1) % 4) * 2] - q[i * 2], by = q[((i + 1) % 4) * 2 + 1] - q[i * 2 + 1];
            double cos = (ax * bx + ay * by) / (Math.hypot(ax, ay) * Math.hypot(bx, by) + 1e-6);
            if (Math.abs(cos) > Math.cos(Math.toRadians(68))) return false;   // 90° ± 22°
        }
        return true;
    }

    static boolean axisAligned(float[] q) {
        for (int i = 0; i < 4; i++) {
            float dx = q[((i + 1) % 4) * 2] - q[i * 2], dy = q[((i + 1) % 4) * 2 + 1] - q[i * 2 + 1];
            double a = Math.toDegrees(Math.atan2(Math.abs(dy), Math.abs(dx)));
            if (a > 12 && a < 78) return false;
        }
        return true;
    }

    // ---------- 지우개 ----------

    /** 지우개 원(x, y, r)이 이 획에 닿는지 */
    public static boolean hits(Stroke s, float x, float y, float r) {
        float[] b = s.bounds();
        if (x < b[0] - r || x > b[2] + r || y < b[1] - r || y > b[3] + r) return false;
        if (s.n == 1) return dist(x, y, s.x(0), s.y(0)) <= r + s.halfWidth(0);
        for (int i = 1; i < s.n; i++) {
            if (segDist(x, y, s.x(i - 1), s.y(i - 1), s.x(i), s.y(i)) <= r + s.halfWidth(i)) return true;
        }
        return false;
    }

    /**
     * 부분 지우기: 지우개 원 안에 든 부분만 없애고 남은 조각들을 돌려줌.
     * 닿지 않았으면 null, 다 지워졌으면 빈 목록.
     */
    public static List<Stroke> eraseInside(Stroke s, float x, float y, float r) {
        if (!hits(s, x, y, r)) return null;
        // 점 간격을 r/3 이하로 촘촘하게 (선분이 원을 가로질러도 잘리게)
        float step = Math.max(0.3f, r / 3f);
        List<float[]> dense = new ArrayList<>();
        for (int i = 0; i < s.n; i++) {
            if (i > 0) {
                float d = dist(s.x(i - 1), s.y(i - 1), s.x(i), s.y(i));
                int k = (int) (d / step);
                for (int j = 1; j < k; j++) {
                    float f = (float) j / k;
                    dense.add(new float[]{lerp(s.x(i - 1), s.x(i), f), lerp(s.y(i - 1), s.y(i), f), lerp(s.p(i - 1), s.p(i), f), lerp(s.t(i - 1), s.t(i), f)});
                }
            }
            dense.add(new float[]{s.x(i), s.y(i), s.p(i), s.t(i)});
        }
        List<Stroke> pieces = new ArrayList<>();
        List<float[]> run = new ArrayList<>();
        for (float[] q : dense) {
            boolean inside = dist(q[0], q[1], x, y) <= r + s.width * 0.25f;
            if (inside) { flush(s, run, pieces); run = new ArrayList<>(); }
            else run.add(q);
        }
        flush(s, run, pieces);
        return pieces;
    }

    private static void flush(Stroke s, List<float[]> run, List<Stroke> out) {
        if (run.size() < 2) return;
        float[] q = new float[run.size() * Stroke.STRIDE];
        for (int i = 0; i < run.size(); i++) System.arraycopy(run.get(i), 0, q, i * Stroke.STRIDE, Stroke.STRIDE);
        out.add(s.withPoints(q, run.size()));
    }

    // ---------- 올가미 ----------

    public static boolean inside(float[] poly, int n, float x, float y) {
        boolean in = false;
        for (int i = 0, j = n - 1; i < n; j = i++) {
            float xi = poly[i * 2], yi = poly[i * 2 + 1], xj = poly[j * 2], yj = poly[j * 2 + 1];
            if ((yi > y) != (yj > y) && x < (xj - xi) * (y - yi) / (yj - yi + 1e-9f) + xi) in = !in;
        }
        return in;
    }

    /** 획의 점 60% 이상이 올가미 안이면 고른 것으로 */
    public static boolean lassoed(float[] poly, int n, Stroke s) {
        if (n < 3) return false;
        int c = 0;
        for (int i = 0; i < s.n; i++) if (inside(poly, n, s.x(i), s.y(i))) c++;
        return c >= Math.max(1, Math.ceil(s.n * 0.6));
    }

    // ---------- 도움 ----------

    public static float[] rawBounds(Stroke s) {
        float l = Float.MAX_VALUE, t = Float.MAX_VALUE, r = -Float.MAX_VALUE, b = -Float.MAX_VALUE;
        for (int i = 0; i < s.n; i++) {
            l = Math.min(l, s.x(i)); r = Math.max(r, s.x(i));
            t = Math.min(t, s.y(i)); b = Math.max(b, s.y(i));
        }
        return new float[]{l, t, r, b};
    }

    public static float[] union(List<Stroke> list) {
        float[] u = null;
        for (Stroke s : list) {
            float[] b = s.bounds();
            if (u == null) u = b.clone();
            else { u[0] = Math.min(u[0], b[0]); u[1] = Math.min(u[1], b[1]); u[2] = Math.max(u[2], b[2]); u[3] = Math.max(u[3], b[3]); }
        }
        return u;
    }

    static float lerp(float a, float b, float f) { return a + (b - a) * f; }

    public static float dist(float ax, float ay, float bx, float by) { return (float) Math.hypot(ax - bx, ay - by); }

    /** 점 (px,py)에서 선분 (ax,ay)-(bx,by)까지 거리 */
    public static float segDist(float px, float py, float ax, float ay, float bx, float by) {
        float dx = bx - ax, dy = by - ay;
        float l2 = dx * dx + dy * dy;
        if (l2 < 1e-6f) return dist(px, py, ax, ay);
        float t = Math.max(0, Math.min(1, ((px - ax) * dx + (py - ay) * dy) / l2));
        return dist(px, py, ax + t * dx, ay + t * dy);
    }
}

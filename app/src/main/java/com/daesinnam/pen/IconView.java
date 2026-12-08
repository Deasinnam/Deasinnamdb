package com.daesinnam.pen;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.util.TypedValue;
import android.view.View;

import androidx.core.graphics.PathParser;

/** 도구 단추 그림: 펜은 그 펜으로 그은 견본 선, 나머지는 단순한 그림 */
final class IconView extends View {
    static final String BACK = "M20,11H7.83l5.59,-5.59L12,4l-8,8 8,8 1.41,-1.41L7.83,13H20v-2z";
    static final String UNDO = "M12.5,8c-2.65,0 -5.05,0.99 -6.9,2.6L2,7v9h9l-3.62,-3.62c1.39,-1.16 3.16,-1.88 5.12,-1.88 3.54,0 6.55,2.31 7.6,5.5l2.37,-0.78C21.08,11.03 17.15,8 12.5,8z";
    static final String REDO = "M18.4,10.6C16.55,8.99 14.15,8 11.5,8c-4.65,0 -8.58,3.03 -9.96,7.22L3.9,16c1.05,-3.19 4.05,-5.5 7.6,-5.5 1.95,0 3.73,0.72 5.12,1.88L13,16h9V7l-3.6,3.6z";
    static final String ADD = "M19,13h-6v6h-2v-6H5v-2h6V5h2v6h6v2z";
    static final String MORE = "M12,8c1.1,0 2,-0.9 2,-2s-0.9,-2 -2,-2 -2,0.9 -2,2 0.9,2 2,2zM12,10c-1.1,0 -2,0.9 -2,2s0.9,2 2,2 2,-0.9 2,-2 -0.9,-2 -2,-2zM12,16c-1.1,0 -2,0.9 -2,2s0.9,2 2,2 2,-0.9 2,-2 -0.9,-2 -2,-2z";
    static final String SEARCH = "M15.5,14h-0.79l-0.28,-0.27C15.41,12.59 16,11.11 16,9.5 16,5.91 13.09,3 9.5,3S3,5.91 3,9.5 5.91,16 9.5,16c1.61,0 3.09,-0.59 4.23,-1.57l0.27,0.28v0.79l5,4.99L20.49,19l-4.99,-5zM9.5,14C7.01,14 5,11.99 5,9.5S7.01,5 9.5,5 14,7.01 14,9.5 11.99,14 9.5,14z";

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG), bg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private Path icon;
    int penTool = -1;       // 펜 견본
    int penColor = 0xFFFFFFFF;
    int kind;               // 0 그림, 1 펜, 2 지우개, 3 올가미, 4 색 동그라미
    int swatch;
    boolean active;
    private final float d;

    IconView(Context c) {
        super(c);
        d = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 1, c.getResources().getDisplayMetrics());
        fill.setColor(0xFFE8EAF2);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeCap(Paint.Cap.ROUND);
        line.setStrokeJoin(Paint.Join.ROUND);
        bg.setColor(0xFF2E3450);
        setClickable(true);
    }

    static IconView path(Context c, String data, String label) {
        IconView v = new IconView(c);
        v.icon = PathParser.createPathFromPathData(data);
        v.setContentDescription(label);
        return v;
    }

    static IconView pen(Context c, int tool, String label) {
        IconView v = new IconView(c);
        v.kind = 1;
        v.penTool = tool;
        v.setContentDescription(label);
        return v;
    }

    static IconView simple(Context c, int kind, String label) {
        IconView v = new IconView(c);
        v.kind = kind;
        v.setContentDescription(label);
        return v;
    }

    void setActive(boolean on) { active = on; invalidate(); }

    void setEnabledLook(boolean on) { setAlpha(on ? 1f : 0.35f); setEnabled(on); }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        if (active) c.drawRoundRect(new RectF(d * 3, d * 3, w - d * 3, h - d * 3), d * 10, d * 10, bg);
        float cx = w / 2, cy = h / 2, s = Math.min(w, h);
        switch (kind) {
            case 0: {
                Matrix m = new Matrix();
                float k = s * 0.5f / 24f;
                m.setScale(k, k);
                m.postTranslate(cx - 12 * k, cy - 12 * k);
                Path p = new Path(icon);
                p.transform(m);
                fill.setColor(isEnabled() ? 0xFFE8EAF2 : 0xFF8A90A6);
                c.drawPath(p, fill);
                break;
            }
            case 1: {
                // 그 펜으로 그은 물결 선
                float[] pts = new float[24 * Stroke.STRIDE];
                for (int i = 0; i < 24; i++) {
                    float f = i / 23f;
                    pts[i * Stroke.STRIDE] = -0.32f * s + f * 0.64f * s;
                    pts[i * Stroke.STRIDE + 1] = (float) Math.sin(f * Math.PI * 2) * s * 0.12f;
                    pts[i * Stroke.STRIDE + 2] = 0.25f + 0.75f * (float) Math.sin(f * Math.PI);
                    pts[i * Stroke.STRIDE + 3] = penTool == Stroke.PENCIL ? 0.25f : 0;
                }
                float width;
                switch (penTool) {
                    case Stroke.HIGHLIGHTER: width = s * 0.2f; break;
                    case Stroke.MARKER: width = s * 0.1f; break;
                    case Stroke.FOUNTAIN: width = s * 0.09f; break;
                    default: width = s * 0.06f;
                }
                // 어두운 도구 줄에서도 보이게: 어두운 색(검정 등)은 밝은 회색으로, 형광펜은 불투명하게
                int rgb = penColor;
                float lum = (0.299f * ((rgb >> 16) & 255) + 0.587f * ((rgb >> 8) & 255) + 0.114f * (rgb & 255)) / 255f;
                int col = penTool == Stroke.HIGHLIGHTER ? (penColor | 0xFF000000) : lum < 0.3f ? 0xFFE8EAF2 : penColor;
                c.save();
                c.translate(cx, cy);
                Renderer.draw(c, new Stroke(penTool, col, width, pts, 24));
                c.restore();
                break;
            }
            case 2: {
                // 지우개
                c.save();
                c.rotate(-35, cx, cy);
                RectF r = new RectF(cx - s * 0.26f, cy - s * 0.12f, cx + s * 0.26f, cy + s * 0.12f);
                fill.setColor(0xFFE8EAF2);
                c.drawRoundRect(r, d * 3, d * 3, fill);
                fill.setColor(0xFFFF8FA3);
                c.drawRoundRect(new RectF(r.left, r.top, r.left + r.width() * 0.4f, r.bottom), d * 3, d * 3, fill);
                c.restore();
                break;
            }
            case 3: {
                // 올가미: 점선 고리
                line.setColor(0xFFE8EAF2);
                line.setStrokeWidth(d * 2);
                line.setPathEffect(new DashPathEffect(new float[]{d * 4, d * 3}, 0));
                c.drawOval(new RectF(cx - s * 0.28f, cy - s * 0.2f, cx + s * 0.28f, cy + s * 0.16f), line);
                line.setPathEffect(null);
                c.drawLine(cx - s * 0.1f, cy + s * 0.16f, cx - s * 0.16f, cy + s * 0.3f, line);
                break;
            }
            case 4: {
                fill.setColor(swatch);
                float r = s * 0.24f;
                c.drawCircle(cx, cy, r, fill);
                line.setStrokeWidth(d * (active ? 3 : 1.2f));
                line.setColor(active ? 0xFFFFFFFF : 0x66FFFFFF);
                line.setPathEffect(null);
                c.drawCircle(cx, cy, r + d * (active ? 3 : 0.5f), line);
                break;
            }
            default:
        }
    }
}

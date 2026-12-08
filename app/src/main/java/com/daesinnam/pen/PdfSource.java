package com.daesinnam.pen;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.pdf.PdfRenderer;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.util.Log;
import android.util.LruCache;

import java.io.File;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * PDF 페이지 그림. 화면에 보이는 페이지를 뒤에서(다른 스레드) 그려 두고 꺼내 씀.
 * PdfRenderer는 한 번에 한 페이지만 열 수 있어 모든 그리기를 이 객체 잠금 안에서 함.
 */
final class PdfSource {
    static final String TAG = "PenPdf";

    private final ParcelFileDescriptor fd;
    private final PdfRenderer renderer;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Set<Integer> pending = new HashSet<>();
    private volatile boolean closed;
    // 페이지 번호 → 그림 (메모리 약 96MB까지)
    private final LruCache<Integer, Bitmap> cache = new LruCache<Integer, Bitmap>(96 * 1024 * 1024) {
        @Override protected int sizeOf(Integer k, Bitmap b) { return b.getByteCount(); }
    };

    PdfSource(File pdf) throws Exception {
        fd = ParcelFileDescriptor.open(pdf, ParcelFileDescriptor.MODE_READ_ONLY);
        renderer = new PdfRenderer(fd);
    }

    int pageCount() { return renderer.getPageCount(); }

    /** 그려 둔 그림 (없으면 null) */
    Bitmap cached(int index) { return cache.get(index); }

    /** 가로 widthPx 이상으로 그려 두기. 다 되면 done을 화면 스레드에서 부름 */
    void request(int index, int widthPx, Runnable done) {
        Bitmap have = cache.get(index);
        if (have != null && have.getWidth() >= widthPx * 0.9f) return;
        synchronized (pending) {
            if (!pending.add(index)) return;
        }
        worker.execute(() -> {
            try {
                if (closed) return;
                Bitmap b = render(index, widthPx);
                if (b != null) cache.put(index, b);
                main.post(done);
            } catch (Throwable t) {
                Log.w(TAG, "render " + index + " " + t);
            } finally {
                synchronized (pending) { pending.remove(index); }
            }
        });
    }

    /** 페이지 전체를 가로 widthPx로 (흰 바탕) */
    Bitmap render(int index, int widthPx) {
        synchronized (this) {
            if (closed) return null;
            try (PdfRenderer.Page p = renderer.openPage(index)) {
                int w = Math.max(16, Math.min(widthPx, 4096));
                int h = Math.max(16, Math.round((float) w * p.getHeight() / Math.max(1, p.getWidth())));
                Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                b.eraseColor(Color.WHITE);
                p.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                return b;
            }
        }
    }

    /**
     * 페이지의 일부(페이지 단위 l,t ~ r,b; 가로 1000 기준)를 out 그림에 맞춰 그림.
     * out은 미리 흰색으로 채워 둠. 동그라미 검색 · 확대한 부분처럼 선명하게 필요할 때.
     */
    void renderRegion(int index, float l, float t, float scale, Bitmap out, boolean forPrint) {
        synchronized (this) {
            if (closed) return;
            try (PdfRenderer.Page p = renderer.openPage(index)) {
                float unitsPerPt = 1000f / Math.max(1, p.getWidth());
                Matrix m = new Matrix();
                m.setScale(unitsPerPt * scale, unitsPerPt * scale);
                m.postTranslate(-l * scale, -t * scale);
                p.render(out, null, m, forPrint ? PdfRenderer.Page.RENDER_MODE_FOR_PRINT : PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
            }
        }
    }

    void close() {
        closed = true;
        worker.shutdownNow();
        synchronized (this) {
            try { renderer.close(); } catch (Exception ignored) { }
            try { fd.close(); } catch (Exception ignored) { }
        }
        cache.evictAll();
    }
}

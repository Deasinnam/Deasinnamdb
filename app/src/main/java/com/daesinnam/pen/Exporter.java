package com.daesinnam.pen;

import android.app.Activity;
import android.content.ClipData;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.pdf.PdfDocument;
import android.net.Uri;
import android.util.Log;

import androidx.core.content.FileProvider;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.util.List;

/** 내보내기: 필기를 넣은 PDF, 페이지 · 부분 그림, 구글 렌즈로 검색 */
final class Exporter {
    static final String TAG = "PenExport";
    private Exporter() { }

    /** 페이지 일부(페이지 단위 사각형)를 그림으로 — 종이/PDF 바탕 + 획 */
    static Bitmap renderRegion(Notebook nb, PdfSource pdf, int page, List<Stroke> strokes, RectF r, int maxPx) {
        float w = Math.max(1, r.width()), h = Math.max(1, r.height());
        float scale = Math.min(4f, Math.min(maxPx / w, maxPx / h));
        int bw = Math.max(1, Math.round(w * scale)), bh = Math.max(1, Math.round(h * scale));
        Bitmap out = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
        out.eraseColor(Color.WHITE);
        int pdfIndex = nb.pdfIndex(page);
        if (pdfIndex >= 0 && pdf != null) pdf.renderRegion(pdfIndex, r.left, r.top, scale, out, false);
        Canvas c = new Canvas(out);
        c.scale(scale, scale);
        c.translate(-r.left, -r.top);
        c.clipRect(0, 0, nb.pageW(page), nb.pageH(page));
        if (pdfIndex < 0) Renderer.drawPaper(c, nb.paper(), nb.paperColor(), nb.pageW(page), nb.pageH(page), r);
        Renderer.drawPageInk(c, strokes, r, null);
        return out;
    }

    /** 노트 전체를 필기 포함 PDF로. 원래 PDF 페이지는 고화질 그림으로 넣음 */
    static int writePdf(Notebook nb, PdfSource pdf, List<List<Stroke>> pages, OutputStream out) throws Exception {
        PdfDocument doc = new PdfDocument();
        Paint bmpPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
        try {
            for (int i = 0; i < nb.pageCount(); i++) {
                float w = nb.pageW(i), h = nb.pageH(i);
                int pdfIndex = nb.pdfIndex(i);
                // 크기(포인트): PDF 페이지는 원본 그대로, 노트 페이지는 A4(595pt 너비)
                float ptW = pdfIndex >= 0 ? (float) nb.page(i).optDouble("ptW", 595) : 595f;
                float k = ptW / w;
                int pw = Math.round(w * k), ph = Math.round(h * k);
                PdfDocument.Page p = doc.startPage(new PdfDocument.PageInfo.Builder(pw, ph, i + 1).create());
                Canvas c = p.getCanvas();
                c.scale(k, k);
                if (pdfIndex >= 0 && pdf != null) {
                    Bitmap b = pdf.render(pdfIndex, Math.min(2400, Math.round(pw * 2.5f)));
                    if (b != null) { c.drawBitmap(b, null, new RectF(0, 0, w, h), bmpPaint); b.recycle(); }
                } else {
                    Renderer.drawPaper(c, nb.paper(), nb.paperColor(), w, h, null);
                }
                Renderer.drawPageInk(c, pages.get(i), null, null);
                doc.finishPage(p);
            }
            doc.writeTo(out);
            return nb.pageCount();
        } finally {
            doc.close();
        }
    }

    static File savePng(Context c, Bitmap b, String name) throws Exception {
        File dir = new File(c.getCacheDir(), "share");
        dir.mkdirs();
        File f = new File(dir, name);
        try (OutputStream o = new FileOutputStream(f)) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
        return f;
    }

    static Uri uriFor(Context c, File f) {
        return FileProvider.getUriForFile(c, c.getPackageName() + ".files", f);
    }

    /** 동그라미 검색: 구글 렌즈가 있으면 바로, 없으면 이미지를 받을 앱 고르기. 무엇으로 열었는지 돌려줌 */
    static String searchWithLens(Activity a, File png) {
        Uri uri = uriFor(a, png);
        Intent base = new Intent(Intent.ACTION_SEND)
                .setType("image/png")
                .putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        base.setClipData(ClipData.newRawUri("search", uri));
        String target = lensTarget(a);
        try {
            if (target != null) {
                Intent i = new Intent(base);
                if (target.contains("/")) i.setComponent(ComponentName.unflattenFromString(target));
                else i.setPackage(target);
                a.startActivity(i);
                return target;
            }
            a.startActivity(Intent.createChooser(base, "이미지로 검색할 앱"));
            return "chooser";
        } catch (Exception e) {
            Log.w(TAG, "lens " + e);
            a.startActivity(Intent.createChooser(base, "이미지로 검색할 앱"));
            return "chooser";
        }
    }

    /** 이미지를 받아 렌즈로 검색하는 앱 (구글 앱 → 렌즈 앱 순). 없으면 null */
    static String lensTarget(Context c) {
        PackageManager pm = c.getPackageManager();
        Intent probe = new Intent(Intent.ACTION_SEND).setType("image/png");
        // 구글 앱 안의 "렌즈로 검색" 받기 화면 (이름에 lens가 든 것)
        for (String pkg : new String[]{"com.google.android.googlequicksearchbox", "com.google.ar.lens"}) {
            Intent i = new Intent(probe).setPackage(pkg);
            List<android.content.pm.ResolveInfo> list = pm.queryIntentActivities(i, 0);
            for (android.content.pm.ResolveInfo ri : list) {
                String name = ri.activityInfo.name;
                if (name != null && name.toLowerCase().contains("lens")) return pkg + "/" + name;
            }
            if (!list.isEmpty() && pkg.equals("com.google.ar.lens")) return pkg;
        }
        return null;
    }

    static void share(Activity a, File f, String mime, String title) {
        Uri uri = uriFor(a, f);
        Intent i = new Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        i.setClipData(ClipData.newRawUri(title, uri));
        a.startActivity(Intent.createChooser(i, title));
    }
}

package com.daesinnam.pen;

import android.content.Context;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * 노트 하나 = 앱 저장소의 폴더 하나 (인터넷 · 다른 앱 접근 없음).
 *   notes/<id>/meta.json   제목 · 종류(note/pdf) · 종이 · 페이지 목록
 *   notes/<id>/<page id>.ink   페이지의 획
 *   notes/<id>/source.pdf  불러온 PDF (pdf 노트)
 *   notes/<id>/thumb.png   목록 미리보기
 * 페이지 크기는 가로 1000 단위 (A4 노트는 1000 × 1414, PDF는 원본 비율).
 */
final class Notebook {
    static final String TAG = "PenNotebook";
    static final float A4_H = 1414f;

    final File dir;
    final JSONObject meta;

    private Notebook(File dir, JSONObject meta) {
        this.dir = dir;
        this.meta = meta;
    }

    static File root(Context c) {
        File r = new File(c.getFilesDir(), "notes");
        if (!r.exists()) r.mkdirs();
        return r;
    }

    // ---------- 목록 · 만들기 ----------

    static List<Notebook> list(Context c) {
        List<Notebook> out = new ArrayList<>();
        File[] dirs = root(c).listFiles();
        if (dirs != null) for (File d : dirs) {
            Notebook nb = load(d);
            if (nb != null) out.add(nb);
        }
        Collections.sort(out, (a, b) -> Long.compare(b.modified(), a.modified()));
        return out;
    }

    static Notebook open(Context c, String id) {
        if (id == null || id.contains("/") || id.contains("..")) return null;
        return load(new File(root(c), id));
    }

    private static Notebook load(File d) {
        try {
            File m = new File(d, "meta.json");
            if (!m.isFile()) return null;
            return new Notebook(d, new JSONObject(readText(m)));
        } catch (Exception e) {
            Log.w(TAG, "load " + d + " " + e);
            return null;
        }
    }

    static Notebook create(Context c, String title, String paper, String color) throws Exception {
        String id = newId();
        File d = new File(root(c), id);
        d.mkdirs();
        JSONObject m = new JSONObject()
                .put("id", id).put("title", title == null || title.trim().isEmpty() ? "새 노트" : title.trim())
                .put("kind", "note").put("paper", paper == null ? "lined" : paper).put("paperColor", color == null ? "white" : color)
                .put("created", System.currentTimeMillis()).put("modified", System.currentTimeMillis())
                .put("pages", new JSONArray().put(newPage(1000, A4_H, -1)));
        Notebook nb = new Notebook(d, m);
        nb.saveMeta();
        return nb;
    }

    /** PDF를 노트로 가져오기 (파일을 앱 안으로 복사) */
    static Notebook importPdf(Context c, Uri uri, String title) throws Exception {
        String id = newId();
        File d = new File(root(c), id);
        d.mkdirs();
        File pdf = new File(d, "source.pdf");
        try (InputStream in = c.getContentResolver().openInputStream(uri); OutputStream out = new FileOutputStream(pdf)) {
            if (in == null) throw new IllegalStateException("PDF를 열 수 없음");
            copy(in, out);
        }
        return fromPdfFile(c, d, pdf, title);
    }

    static Notebook importPdfFile(Context c, File src, String title) throws Exception {
        String id = newId();
        File d = new File(root(c), id);
        d.mkdirs();
        File pdf = new File(d, "source.pdf");
        try (InputStream in = new FileInputStream(src); OutputStream out = new FileOutputStream(pdf)) { copy(in, out); }
        return fromPdfFile(c, d, pdf, title);
    }

    private static Notebook fromPdfFile(Context c, File d, File pdf, String title) throws Exception {
        JSONArray pages = new JSONArray();
        try (ParcelFileDescriptor fd = ParcelFileDescriptor.open(pdf, ParcelFileDescriptor.MODE_READ_ONLY);
             PdfRenderer r = new PdfRenderer(fd)) {
            for (int i = 0; i < r.getPageCount(); i++) {
                try (PdfRenderer.Page p = r.openPage(i)) {
                    float h = 1000f * p.getHeight() / Math.max(1, p.getWidth());
                    pages.put(newPage(1000, h, i).put("ptW", p.getWidth()).put("ptH", p.getHeight()));
                }
            }
        }
        if (pages.length() == 0) throw new IllegalStateException("빈 PDF");
        JSONObject m = new JSONObject()
                .put("id", d.getName()).put("title", title == null || title.isEmpty() ? "PDF" : title)
                .put("kind", "pdf").put("paper", "blank").put("paperColor", "white")
                .put("created", System.currentTimeMillis()).put("modified", System.currentTimeMillis())
                .put("pages", pages);
        Notebook nb = new Notebook(d, m);
        nb.saveMeta();
        return nb;
    }

    static JSONObject newPage(float w, float h, int pdfIndex) throws Exception {
        return new JSONObject().put("id", newId().substring(0, 12)).put("w", w).put("h", h).put("pdf", pdfIndex);
    }

    static String newId() { return UUID.randomUUID().toString().replace("-", ""); }

    // ---------- 정보 ----------

    String id() { return meta.optString("id", dir.getName()); }
    String title() { return meta.optString("title", "노트"); }
    String kind() { return meta.optString("kind", "note"); }
    String paper() { return meta.optString("paper", "lined"); }
    String paperColor() { return meta.optString("paperColor", "white"); }
    long modified() { return meta.optLong("modified", 0); }
    int pageCount() { return pages().length(); }
    JSONArray pages() { return meta.optJSONArray("pages") == null ? new JSONArray() : meta.optJSONArray("pages"); }
    JSONObject page(int i) { return pages().optJSONObject(i); }
    float pageW(int i) { return (float) page(i).optDouble("w", 1000); }
    float pageH(int i) { return (float) page(i).optDouble("h", A4_H); }
    int pdfIndex(int i) { return page(i).optInt("pdf", -1); }
    File pdfFile() { return new File(dir, "source.pdf"); }
    File thumbFile() { return new File(dir, "thumb.png"); }

    void setTitle(String t) throws Exception { meta.put("title", t); saveMeta(); }
    void setPaper(String paper, String color) throws Exception { meta.put("paper", paper).put("paperColor", color); saveMeta(); }

    /** index 뒤에 빈 페이지 추가 (A4, 노트 종이) — 새 페이지 번호 */
    int addPage(int after) throws Exception {
        JSONArray old = pages(), nw = new JSONArray();
        int at = Math.max(-1, Math.min(after, old.length() - 1)) + 1;
        for (int i = 0; i < old.length(); i++) {
            if (i == at) nw.put(newPage(1000, A4_H, -1));
            nw.put(old.get(i));
        }
        if (at >= old.length()) nw.put(newPage(1000, A4_H, -1));
        meta.put("pages", nw);
        saveMeta();
        return at;
    }

    void removePage(int index) throws Exception {
        JSONArray old = pages(), nw = new JSONArray();
        if (old.length() <= 1) return;
        for (int i = 0; i < old.length(); i++) {
            if (i == index) new File(dir, old.getJSONObject(i).optString("id") + ".ink").delete();
            else nw.put(old.get(i));
        }
        meta.put("pages", nw);
        saveMeta();
    }

    void saveMeta() throws Exception {
        meta.put("modified", System.currentTimeMillis());
        writeAtomic(new File(dir, "meta.json"), meta.toString(1).getBytes("UTF-8"));
    }

    // ---------- 획 ----------

    List<Stroke> loadStrokes(int page) {
        File f = new File(dir, page(page).optString("id") + ".ink");
        if (!f.isFile()) return new ArrayList<>();
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(f)))) {
            return Stroke.readPage(in);
        } catch (Exception e) {
            Log.w(TAG, "read " + f + " " + e);
            return new ArrayList<>();
        }
    }

    void saveStrokes(int page, List<Stroke> strokes) throws Exception {
        File f = new File(dir, page(page).optString("id") + ".ink");
        File tmp = new File(dir, f.getName() + ".tmp");
        try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(tmp)))) {
            Stroke.writePage(out, strokes);
        }
        if (!tmp.renameTo(f)) throw new IllegalStateException("저장 실패");
    }

    void delete() {
        File[] fs = dir.listFiles();
        if (fs != null) for (File f : fs) f.delete();
        dir.delete();
    }

    // ---------- 파일 도움 ----------

    static void copy(InputStream in, OutputStream out) throws Exception {
        byte[] b = new byte[64 * 1024];
        int r;
        while ((r = in.read(b)) > 0) out.write(b, 0, r);
    }

    static String readText(File f) throws Exception {
        try (InputStream in = new FileInputStream(f)) {
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            copy(in, bo);
            return bo.toString("UTF-8");
        }
    }

    static void writeAtomic(File f, byte[] data) throws Exception {
        File tmp = new File(f.getParentFile(), f.getName() + ".tmp");
        try (OutputStream out = new FileOutputStream(tmp)) { out.write(data); }
        if (!tmp.renameTo(f)) throw new IllegalStateException("저장 실패 " + f);
    }
}

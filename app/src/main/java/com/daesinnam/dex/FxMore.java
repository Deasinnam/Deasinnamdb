package com.daesinnam.dex;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.ThumbnailUtils;
import android.os.Build;
import android.os.Environment;
import android.os.StatFs;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;
import android.util.Size;
import android.webkit.WebResourceResponse;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 내 컴퓨터 (0.9.0): 장치와 드라이브(내장 · SD 카드 · USB), 하위 폴더까지 찾기, 최근 파일, 사진 · 동영상 미리 보기.
 * 폴더 읽기 · 복사 · 옮기기는 Win(파일 탐색기)이 그대로 맡습니다.
 */
final class FxMore {
    private FxMore() { }

    /** 장치와 드라이브: {이름, 폴더, 꺼낼 수 있음} */
    static List<Object[]> drives(Context c) {
        List<Object[]> out = new ArrayList<>();
        StorageManager sm = c.getSystemService(StorageManager.class);
        List<StorageVolume> vols = sm != null ? sm.getStorageVolumes() : new ArrayList<>();
        for (StorageVolume v : vols) {
            String st = v.getState();
            if (!Environment.MEDIA_MOUNTED.equals(st) && !Environment.MEDIA_MOUNTED_READ_ONLY.equals(st)) continue;
            File dir = null;
            if (Build.VERSION.SDK_INT >= 30) dir = v.getDirectory();
            else { try { dir = (File) StorageVolume.class.getMethod("getPathFile").invoke(v); } catch (Throwable ignored) { } }
            if (dir == null) continue;
            String name;
            if (v.isPrimary()) name = "내장 저장공간";
            else {
                String d = v.getDescription(c);
                name = d != null && d.toLowerCase(Locale.ROOT).contains("usb") ? "USB 저장장치" : (d == null || d.isEmpty() ? "SD 카드" : d);
            }
            out.add(new Object[]{name, dir, v.isRemovable()});
        }
        if (out.isEmpty()) out.add(new Object[]{"내장 저장공간", Win.root(), false});
        return out;
    }

    static JSONArray drivesJson(Context c) throws JSONException {
        JSONArray a = new JSONArray();
        for (Object[] d : drives(c)) {
            File dir = (File) d[1];
            long total = 0, free = 0;
            try { StatFs s = new StatFs(dir.getPath()); total = s.getTotalBytes(); free = s.getAvailableBytes(); } catch (Exception ignored) { }
            a.put(new JSONObject().put("name", d[0]).put("path", dir.getPath()).put("total", total).put("free", free).put("removable", d[2]));
        }
        return a;
    }

    /** 첫 화면 폴더: 바탕화면 · 다운로드 · 문서 · 사진 · 카메라 · 음악 · 동영상 */
    static JSONArray places() throws JSONException {
        File r = Win.root();
        String[][] w = {{"바탕화면", "Desktop", "desk"}, {"다운로드", Environment.DIRECTORY_DOWNLOADS, "down"}, {"문서", Environment.DIRECTORY_DOCUMENTS, "doc"},
                {"사진", Environment.DIRECTORY_PICTURES, "pic"}, {"카메라", Environment.DIRECTORY_DCIM, "cam"}, {"음악", Environment.DIRECTORY_MUSIC, "music"},
                {"동영상", Environment.DIRECTORY_MOVIES, "vid"}};
        JSONArray a = new JSONArray();
        for (String[] x : w) {
            File f = new File(r, x[1]);
            if (!f.isDirectory() && !"down".equals(x[2])) continue;
            a.put(new JSONObject().put("name", x[0]).put("path", f.getPath()).put("icon", x[2]));
        }
        return a;
    }

    static JSONObject item(File f) throws JSONException {
        JSONObject o = new JSONObject().put("name", f.getName()).put("path", f.getPath()).put("dir", f.isDirectory())
                .put("size", f.isDirectory() ? -1 : f.length()).put("time", f.lastModified()).put("hidden", f.getName().startsWith("."));
        if (f.isDirectory()) { String[] k = f.list(); o.put("count", k == null ? 0 : k.length); }
        return o;
    }

    /** 폴더 안(하위 폴더까지)에서 이름으로 찾기 — 8초 · 500개까지 */
    static JSONObject search(String path, String q) throws Exception {
        if (!Win.allFiles()) return new JSONObject().put("ok", false).put("need", "files");
        File base = Win.safe(path);
        String needle = q == null ? "" : q.trim().toLowerCase(Locale.ROOT);
        JSONArray items = new JSONArray();
        if (needle.isEmpty()) return new JSONObject().put("ok", true).put("items", items);
        long until = System.currentTimeMillis() + 6000;
        ArrayDeque<File> queue = new ArrayDeque<>();
        queue.add(base);
        boolean cut = false;
        while (!queue.isEmpty()) {
            if (System.currentTimeMillis() > until || items.length() >= 500) { cut = true; break; }
            File d = queue.poll();
            File[] kids = d.listFiles();
            if (kids == null) continue;
            for (File k : kids) {
                String n = k.getName();
                if (n.toLowerCase(Locale.ROOT).contains(needle)) items.put(item(k));
                boolean androidPriv = "Android".equals(d.getName()) && (n.equals("data") || n.equals("obb"));
                if (k.isDirectory() && !n.startsWith(".") && !androidPriv) queue.add(k);
            }
        }
        return new JSONObject().put("ok", true).put("items", items).put("cut", cut).put("path", base.getPath());
    }

    /** 최근 파일: 다운로드 · 문서 · 사진 · 카메라 · 동영상 · 음악에서 최근에 바뀐 파일 */
    static JSONObject recent(int limit) throws Exception {
        if (!Win.allFiles()) return new JSONObject().put("ok", false).put("need", "files");
        File r = Win.root();
        List<File> found = new ArrayList<>();
        long until = System.currentTimeMillis() + 4000;
        for (String s : new String[]{Environment.DIRECTORY_DOWNLOADS, Environment.DIRECTORY_DOCUMENTS, Environment.DIRECTORY_PICTURES,
                Environment.DIRECTORY_DCIM, Environment.DIRECTORY_MOVIES, Environment.DIRECTORY_MUSIC, "Desktop"}) collect(new File(r, s), found, 3, until);
        Collections.sort(found, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        JSONArray items = new JSONArray();
        for (int i = 0; i < Math.min(limit, found.size()); i++) items.put(item(found.get(i)));
        return new JSONObject().put("ok", true).put("items", items);
    }

    private static void collect(File d, List<File> out, int depth, long until) {
        if (depth < 0 || System.currentTimeMillis() > until || out.size() > 4000) return;
        File[] kids = d.listFiles();
        if (kids == null) return;
        for (File k : kids) {
            if (k.getName().startsWith(".")) continue;
            if (k.isDirectory()) collect(k, out, depth - 1, until);
            else out.add(k);
        }
    }

    // ---------- 미리 보기 (https://dex.local/thumb?p=경로) ----------
    private static final Map<String, byte[]> cache = Collections.synchronizedMap(new LinkedHashMap<String, byte[]>(64, .75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, byte[]> e) { return size() > 160; }
    });

    static WebResourceResponse thumb(String path) {
        try {
            File f = Win.safe(path);
            if (!f.isFile()) return null;
            String key = f.getPath() + ":" + f.lastModified();
            byte[] jpg = cache.get(key);
            if (jpg == null) {
                String m = Win.mime(f);
                Bitmap b = null;
                if (m.startsWith("image/")) {
                    BitmapFactory.Options o = new BitmapFactory.Options();
                    o.inJustDecodeBounds = true;
                    BitmapFactory.decodeFile(f.getPath(), o);
                    int s = 1;
                    while (o.outWidth / (s * 2) >= 192 && o.outHeight / (s * 2) >= 192) s *= 2;
                    o = new BitmapFactory.Options();
                    o.inSampleSize = s;
                    b = BitmapFactory.decodeFile(f.getPath(), o);
                } else if (m.startsWith("video/") && Build.VERSION.SDK_INT >= 29) {
                    b = ThumbnailUtils.createVideoThumbnail(f, new Size(256, 256), null);
                }
                if (b == null) return null;
                Bitmap sc = ThumbnailUtils.extractThumbnail(b, 192, 192);
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                sc.compress(Bitmap.CompressFormat.JPEG, 82, bo);
                jpg = bo.toByteArray();
                cache.put(key, jpg);
            }
            Map<String, String> h = new HashMap<>();
            h.put("Cache-Control", "max-age=600");
            return new WebResourceResponse("image/jpeg", null, 200, "OK", h, new ByteArrayInputStream(jpg));
        } catch (Throwable e) {
            return null;
        }
    }
}

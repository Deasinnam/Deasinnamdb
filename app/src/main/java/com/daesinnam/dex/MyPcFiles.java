package com.daesinnam.dex;

import android.Manifest;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaScannerConnection;
import android.media.ThumbnailUtils;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.StatFs;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;
import android.provider.Settings;
import android.util.Size;
import android.webkit.MimeTypeMap;
import android.webkit.WebResourceResponse;

import androidx.annotation.NonNull;
import androidx.core.content.FileProvider;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 내 컴퓨터(파일 탐색기): 기기 저장공간의 폴더·파일을 읽고, 열고, 옮깁니다 (1.7.0).
 *
 * 화면(pc.js)이 fs* 요청으로 부릅니다. 덜누름 데스크(Files.java, 1.7.0)와 같은 내용이니 고칠 때 함께 고칩니다. 모든 경로는 /storage/ 아래(내장 저장공간 · SD 카드 · USB)로 묶어 둡니다.
 * 안드로이드 11 이상은 "모든 파일 접근 허용"(MANAGE_EXTERNAL_STORAGE), 8~10은 저장공간 권한이 있어야 다른 앱이 만든 파일까지 보입니다.
 */
final class MyPcFiles {
    private MyPcFiles() { }

    static final String AUTHORITY_SUFFIX = ".files";
    private static final int MAX_LIST = 5000;

    // ---------- 권한 ----------
    static boolean granted(Context c) {
        if (Build.VERSION.SDK_INT >= 30) return Environment.isExternalStorageManager();
        return c.checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
                && c.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
    }

    static JSONObject access(Context c) throws JSONException {
        return new JSONObject().put("granted", granted(c)).put("kind", Build.VERSION.SDK_INT >= 30 ? "all" : "storage").put("sdk", Build.VERSION.SDK_INT);
    }

    /** 안드로이드 11 이상: "모든 파일 접근 허용" 설정 화면을 엶. (8~10은 MainActivity가 권한 창을 띄움) */
    static boolean openAllFilesSetting(Context c) {
        try {
            c.startActivity(new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:" + c.getPackageName()))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception e) {
            c.startActivity(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        }
        return true;
    }

    // ---------- 경로 ----------
    /** 화면이 보낸 경로를 확인: /storage/ 아래만 */
    static File safe(String path) throws IOException {
        if (path == null || path.isEmpty()) throw new IOException("경로가 없습니다");
        File f = new File(path).getCanonicalFile();
        String p = f.getPath();
        if (!(p.equals("/storage") || p.startsWith("/storage/"))) throw new IOException("저장공간 밖의 경로입니다");
        return f;
    }

    static File primary() {
        return Environment.getExternalStorageDirectory();
    }

    /** 장치와 드라이브: 내장 저장공간, SD 카드, USB 저장장치 */
    static List<Object[]> drives(Context c) {
        List<Object[]> out = new ArrayList<>(); // {이름, 폴더, 꺼낼 수 있음}
        StorageManager sm = c.getSystemService(StorageManager.class);
        List<StorageVolume> vols = sm != null ? sm.getStorageVolumes() : new ArrayList<>();
        for (StorageVolume v : vols) {
            if (!Environment.MEDIA_MOUNTED.equals(v.getState()) && !Environment.MEDIA_MOUNTED_READ_ONLY.equals(v.getState())) continue;
            File dir = null;
            if (Build.VERSION.SDK_INT >= 30) dir = v.getDirectory();
            else {
                try { dir = (File) StorageVolume.class.getMethod("getPathFile").invoke(v); } catch (Throwable ignored) { }
            }
            if (dir == null) continue;
            String name;
            if (v.isPrimary()) name = "내장 저장공간";
            else {
                String d = v.getDescription(c);
                String lower = d == null ? "" : d.toLowerCase(Locale.ROOT);
                name = lower.contains("usb") ? "USB 저장장치" : (d == null || d.isEmpty() ? "SD 카드" : d);
            }
            out.add(new Object[]{name, dir, v.isRemovable()});
        }
        if (out.isEmpty()) out.add(new Object[]{"내장 저장공간", primary(), false});
        return out;
    }

    static JSONObject roots(Context c) throws JSONException {
        File p = primary();
        JSONArray places = new JSONArray();
        String[][] wanted = {
                {"바탕화면", "Desktop", "desk"},
                {"다운로드", Environment.DIRECTORY_DOWNLOADS, "down"},
                {"문서", Environment.DIRECTORY_DOCUMENTS, "doc"},
                {"사진", Environment.DIRECTORY_PICTURES, "pic"},
                {"카메라", Environment.DIRECTORY_DCIM, "cam"},
                {"음악", Environment.DIRECTORY_MUSIC, "music"},
                {"동영상", Environment.DIRECTORY_MOVIES, "video"},
        };
        for (String[] w : wanted) {
            File f = new File(p, w[1]);
            if (!f.isDirectory() && !"down".equals(w[2])) continue; // 다운로드는 늘 보여 줌
            places.put(new JSONObject().put("name", w[0]).put("path", f.getPath()).put("kind", w[2]));
        }
        JSONArray drives = new JSONArray();
        for (Object[] d : drives(c)) {
            File dir = (File) d[1];
            long total = 0, free = 0;
            try {
                StatFs st = new StatFs(dir.getPath());
                total = st.getTotalBytes();
                free = st.getAvailableBytes();
            } catch (Exception ignored) { }
            drives.put(new JSONObject().put("name", d[0]).put("path", dir.getPath()).put("total", total).put("free", free).put("removable", d[2]));
        }
        return new JSONObject().put("places", places).put("drives", drives).put("access", access(c)).put("home", p.getPath());
    }

    private static JSONObject item(File f) throws JSONException {
        boolean dir = f.isDirectory();
        JSONObject o = new JSONObject().put("n", f.getName()).put("p", f.getPath()).put("d", dir).put("m", f.lastModified());
        if (!dir) o.put("s", f.length());
        else {
            String[] kids = f.list();
            o.put("c", kids == null ? -1 : kids.length);
        }
        if (f.isHidden()) o.put("h", true);
        return o;
    }

    static JSONObject list(Context c, String path) throws Exception {
        File d = safe(path);
        if (!d.exists()) return new JSONObject().put("error", "폴더가 없습니다. 지워졌거나 옮겨졌을 수 있습니다.");
        if (!d.isDirectory()) return new JSONObject().put("error", "폴더가 아닙니다");
        File[] kids = d.listFiles();
        JSONArray items = new JSONArray();
        boolean cut = false;
        if (kids != null) {
            for (File k : kids) {
                if (items.length() >= MAX_LIST) { cut = true; break; }
                items.put(item(k));
            }
        }
        return new JSONObject().put("path", d.getPath()).put("items", items).put("denied", kids == null).put("cut", cut)
                .put("canWrite", d.canWrite()).put("access", granted(c));
    }

    /** 폴더 안(하위 폴더까지)에서 이름으로 찾기. 오래 걸리지 않게 개수·시간을 제한 */
    static JSONObject search(String path, String q, int limit) throws Exception {
        File base = safe(path);
        String needle = q.trim().toLowerCase(Locale.ROOT);
        JSONArray items = new JSONArray();
        if (needle.isEmpty()) return new JSONObject().put("items", items);
        long until = System.currentTimeMillis() + 8000;
        ArrayDeque<File> queue = new ArrayDeque<>();
        queue.add(base);
        boolean cut = false;
        int scanned = 0;
        while (!queue.isEmpty()) {
            if (System.currentTimeMillis() > until || items.length() >= limit) { cut = true; break; }
            File d = queue.poll();
            File[] kids = d.listFiles();
            if (kids == null) continue;
            for (File k : kids) {
                scanned++;
                String n = k.getName();
                if (n.toLowerCase(Locale.ROOT).contains(needle)) items.put(item(k));
                if (k.isDirectory() && !n.startsWith(".") && !(n.equals("data") && "Android".equals(d.getName()))
                        && !(n.equals("obb") && "Android".equals(d.getName()))) queue.add(k);
            }
        }
        return new JSONObject().put("items", items).put("cut", cut).put("scanned", scanned);
    }

    /** 최근 파일: 다운로드·사진·문서 등에서 최근에 바뀐 파일 */
    static JSONObject recent(int limit) throws JSONException {
        File p = primary();
        List<File> found = new ArrayList<>();
        String[] dirs = {Environment.DIRECTORY_DOWNLOADS, Environment.DIRECTORY_DOCUMENTS, Environment.DIRECTORY_PICTURES,
                Environment.DIRECTORY_DCIM, Environment.DIRECTORY_MOVIES, Environment.DIRECTORY_MUSIC, "Desktop"};
        long until = System.currentTimeMillis() + 4000;
        for (String s : dirs) collect(new File(p, s), found, 3, until);
        found.sort((a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        JSONArray items = new JSONArray();
        for (int i = 0; i < Math.min(limit, found.size()); i++) items.put(item(found.get(i)));
        return new JSONObject().put("items", items);
    }

    // ---------- 빠른 찾기 (0.8.7): 구글 파일 앱처럼 종류별 · 자주 쓰는 곳 ----------
    /** 종류별 묶음: 키, 이름 */
    static final String[][] CATS = {
            {"image", "이미지"}, {"video", "동영상"}, {"audio", "오디오"}, {"doc", "문서"}, {"apk", "앱 설치 파일"}, {"zip", "압축 파일"},
    };
    /** 자주 쓰는 곳: 키, 이름, 기본 저장공간 안의 폴더들(있는 것만) */
    static final String[][] SPOTS = {
            {"camera", "카메라", "DCIM/Camera"},
            {"shot", "스크린샷", "DCIM/Screenshots|Pictures/Screenshots"},
            {"down", "다운로드", "Download"},
            {"kakao", "카카오톡 받은 파일", "Download/KakaoTalk|KakaoTalkDownload|Pictures/KakaoTalk|Movies/KakaoTalk|Documents/KakaoTalk|Android/media/com.kakao.talk"},
            {"rec", "화면 녹화", "DCIM/Screen recordings|Movies/Screen recordings|Movies/ScreenRecords|DCIM/ScreenRecorder"},
            {"messenger", "메신저 받은 파일", "Pictures/Telegram|Download/Telegram|Telegram|Pictures/Instagram|Pictures/LINE|Pictures/Messenger|Android/media/com.whatsapp/WhatsApp/Media"},
    };
    private static final String[] DOC_EXT = {"pdf", "doc", "docx", "hwp", "hwpx", "odt", "rtf", "xls", "xlsx", "csv", "ods", "cell", "ppt", "pptx", "odp", "show", "txt", "md"};
    private static final String[] ZIP_EXT = {"zip", "rar", "7z", "tar", "gz", "alz", "egg"};
    private static final String[] APK_EXT = {"apk", "apks", "xapk"};

    private static List<File> spotDirs(String paths) {
        File p = primary();
        List<File> out = new ArrayList<>();
        for (String s : paths.split("\\|")) { File f = new File(p, s); if (f.isDirectory()) out.add(f); }
        return out;
    }

    /** 내 컴퓨터 첫 화면 맨 위에 보일 빠른 찾기 목록 (개수 포함) */
    static JSONObject quick(Context c) throws JSONException {
        JSONArray cats = new JSONArray();
        for (String[] k : CATS) {
            int n = -1;
            try (android.database.Cursor cur = catCursor(c, k[0], new String[]{android.provider.MediaStore.Files.FileColumns._ID})) {
                if (cur != null) n = cur.getCount();
            } catch (Exception ignored) { }
            cats.put(new JSONObject().put("key", k[0]).put("name", k[1]).put("count", n));
        }
        JSONArray spots = new JSONArray();
        long until = System.currentTimeMillis() + 2500;
        for (String[] k : SPOTS) {
            List<File> dirs = spotDirs(k[2]);
            if (dirs.isEmpty() && !"down".equals(k[0])) continue; // 없는 곳은 숨김(다운로드는 늘 보여 줌)
            JSONObject o = new JSONObject().put("key", k[0]).put("name", k[1]);
            if (dirs.size() == 1) o.put("path", dirs.get(0).getPath());
            else if (dirs.isEmpty()) o.put("path", new File(primary(), "Download").getPath());
            List<File> found = new ArrayList<>();
            for (File d : dirs) collect(d, found, 2, until);
            long newest = 0;
            for (File f : found) newest = Math.max(newest, f.lastModified());
            o.put("count", found.size()).put("m", newest);
            spots.put(o);
        }
        return new JSONObject().put("cats", cats).put("spots", spots).put("access", granted(c));
    }

    private static String extSel(String[] exts, List<String> args) {
        StringBuilder sb = new StringBuilder("(");
        for (int i = 0; i < exts.length; i++) {
            if (i > 0) sb.append(" OR ");
            sb.append(android.provider.MediaStore.Files.FileColumns.DATA).append(" LIKE ?");
            args.add("%." + exts[i]);
        }
        return sb.append(")").toString();
    }

    private static android.database.Cursor catCursor(Context c, String key, String[] cols) {
        String col = android.provider.MediaStore.Files.FileColumns.MEDIA_TYPE, data = android.provider.MediaStore.Files.FileColumns.DATA;
        List<String> args = new ArrayList<>();
        String sel;
        switch (key) {
            case "image": sel = col + "=" + android.provider.MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE; break;
            case "video": sel = col + "=" + android.provider.MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO; break;
            case "audio": sel = col + "=" + android.provider.MediaStore.Files.FileColumns.MEDIA_TYPE_AUDIO; break;
            case "doc": sel = extSel(DOC_EXT, args); break;
            case "apk": sel = extSel(APK_EXT, args); break;
            case "zip": sel = extSel(ZIP_EXT, args); break;
            default: return null;
        }
        // 앱 내부 · 숨김 폴더 · 휴지통은 빼기
        sel += " AND " + data + " NOT LIKE ? AND " + data + " NOT LIKE ? AND " + android.provider.MediaStore.Files.FileColumns.SIZE + ">0";
        args.add("%/Android/data/%");
        args.add("%/.%");
        return c.getContentResolver().query(android.provider.MediaStore.Files.getContentUri("external"), cols, sel,
                args.toArray(new String[0]), android.provider.MediaStore.Files.FileColumns.DATE_MODIFIED + " DESC");
    }

    /** 종류별(이미지 · 동영상 …) 또는 자주 쓰는 곳(카메라 · 카카오톡 …)의 파일을 최신순으로 */
    static JSONObject category(Context c, String key, int limit) throws JSONException {
        JSONArray items = new JSONArray();
        boolean cut = false;
        for (String[] k : SPOTS) {
            if (!k[0].equals(key)) continue;
            List<File> found = new ArrayList<>();
            long until = System.currentTimeMillis() + 5000;
            for (File d : spotDirs(k[2])) collect(d, found, 3, until);
            found.sort((a, b) -> Long.compare(b.lastModified(), a.lastModified()));
            for (File f : found) { if (items.length() >= limit) { cut = true; break; } items.put(item(f)); }
            return new JSONObject().put("items", items).put("cut", cut);
        }
        try (android.database.Cursor cur = catCursor(c, key, new String[]{android.provider.MediaStore.Files.FileColumns.DATA})) {
            if (cur == null) return new JSONObject().put("error", "알 수 없는 종류입니다");
            while (cur.moveToNext()) {
                if (items.length() >= limit) { cut = true; break; }
                String path = cur.getString(0);
                if (path == null) continue;
                File f = new File(path);
                if (f.isFile()) items.put(item(f));
            }
        }
        return new JSONObject().put("items", items).put("cut", cut);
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

    // ---------- 열기 · 공유 ----------
    static String mime(File f) {
        String n = f.getName();
        int dot = n.lastIndexOf('.');
        String ext = dot >= 0 ? n.substring(dot + 1).toLowerCase(Locale.ROOT) : "";
        String m = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
        if (m == null && ext.equals("apk")) m = "application/vnd.android.package-archive";
        return m == null ? "*/*" : m;
    }

    static Uri uri(Context c, File f) {
        return FileProvider.getUriForFile(c, c.getPackageName() + AUTHORITY_SUFFIX, f);
    }

    static Object open(Context c, String path, boolean choose) throws Exception {
        File f = safe(path);
        if (!f.isFile()) return new JSONObject().put("error", "파일이 없습니다");
        Uri u = uri(c, f);
        Intent i = new Intent(Intent.ACTION_VIEW).setDataAndType(u, mime(f))
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            if (choose) c.startActivity(Intent.createChooser(i, "연결 프로그램").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            else c.startActivity(i);
        } catch (ActivityNotFoundException e) {
            if (!"*/*".equals(mime(f))) {
                try {
                    c.startActivity(Intent.createChooser(new Intent(Intent.ACTION_VIEW).setDataAndType(u, "*/*")
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "연결 프로그램").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    return true;
                } catch (ActivityNotFoundException ignored) { }
            }
            return new JSONObject().put("error", "이 파일을 열 수 있는 앱이 없습니다");
        }
        return true;
    }

    static Object share(Context c, JSONArray paths) throws Exception {
        ArrayList<Uri> uris = new ArrayList<>();
        String type = null;
        for (int i = 0; i < paths.length(); i++) {
            File f = safe(paths.getString(i));
            if (!f.isFile()) continue;
            uris.add(uri(c, f));
            String m = mime(f);
            type = type == null ? m : type.equals(m) ? type : type.split("/")[0].equals(m.split("/")[0]) ? type.split("/")[0] + "/*" : "*/*";
        }
        if (uris.isEmpty()) return new JSONObject().put("error", "공유할 파일을 골라 주세요 (폴더는 공유할 수 없습니다)");
        Intent i;
        if (uris.size() == 1) i = new Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris.get(0));
        else i = new Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris);
        i.setType(type == null ? "*/*" : type);
        ClipData clip = ClipData.newRawUri("", uris.get(0));
        for (int k = 1; k < uris.size(); k++) clip.addItem(new ClipData.Item(uris.get(k)));
        i.setClipData(clip);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        c.startActivity(Intent.createChooser(i, "공유").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION));
        return true;
    }

    // ---------- 만들기 · 이름 바꾸기 · 지우기 · 복사 · 옮기기 ----------
    private static String checkName(String name) throws IOException {
        String n = name == null ? "" : name.trim();
        if (n.isEmpty() || n.equals(".") || n.equals("..") || n.contains("/") || n.contains("\0"))
            throw new IOException("쓸 수 없는 이름입니다");
        if (n.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 255) throw new IOException("이름이 너무 깁니다");
        return n;
    }

    static Object mkdir(Context c, String dir, String name) throws Exception {
        File parent = safe(dir);
        File f = unique(new File(parent, checkName(name)));
        if (!f.mkdir()) return new JSONObject().put("error", "폴더를 만들지 못했습니다. 이 위치에 쓸 수 있는지 확인해 주세요.");
        return new JSONObject().put("path", f.getPath()).put("name", f.getName());
    }

    static Object rename(Context c, String path, String name) throws Exception {
        File f = safe(path);
        String n = checkName(name);
        File to = new File(f.getParentFile(), n);
        if (to.getPath().equals(f.getPath())) return new JSONObject().put("path", f.getPath());
        if (to.exists() && !to.getName().equalsIgnoreCase(f.getName())) return new JSONObject().put("error", "같은 이름이 이미 있습니다");
        if (!f.renameTo(to)) return new JSONObject().put("error", "이름을 바꾸지 못했습니다");
        scan(c, f, to);
        return new JSONObject().put("path", to.getPath());
    }

    static Object delete(Context c, JSONArray paths) throws Exception {
        int ok = 0, fail = 0;
        List<File> gone = new ArrayList<>();
        for (int i = 0; i < paths.length(); i++) {
            File f = safe(paths.getString(i));
            if (isDriveRoot(c, f)) { fail++; continue; }
            if (deleteTree(f)) { ok++; gone.add(f); } else fail++;
        }
        scan(c, gone.toArray(new File[0]));
        return new JSONObject().put("ok", ok).put("fail", fail);
    }

    private static boolean isDriveRoot(Context c, File f) {
        if (f.getPath().equals("/storage") || f.getPath().equals("/storage/emulated")) return true;
        for (Object[] d : drives(c)) if (((File) d[1]).getPath().equals(f.getPath())) return true;
        return false;
    }

    private static boolean deleteTree(File f) {
        if (f.isDirectory() && !isLink(f)) {
            File[] kids = f.listFiles();
            if (kids != null) for (File k : kids) deleteTree(k);
        }
        return f.delete() || !f.exists();
    }

    private static boolean isLink(File f) {
        try {
            return java.nio.file.Files.isSymbolicLink(f.toPath());
        } catch (Throwable t) {
            return false;
        }
    }

    /** 같은 이름이 있으면 "이름 (2).확장자"처럼 */
    static File unique(File f) {
        if (!f.exists()) return f;
        String n = f.getName();
        int dot = f.isDirectory() ? -1 : n.lastIndexOf('.');
        if (dot <= 0) dot = -1;
        String base = dot > 0 ? n.substring(0, dot) : n, ext = dot > 0 ? n.substring(dot) : "";
        for (int i = 2; i < 10000; i++) {
            File t = new File(f.getParentFile(), base + " (" + i + ")" + ext);
            if (!t.exists()) return t;
        }
        return new File(f.getParentFile(), base + " (" + System.currentTimeMillis() + ")" + ext);
    }

    static Object paste(Context c, JSONArray paths, String dest, boolean move) throws Exception {
        File to = safe(dest);
        if (!to.isDirectory()) return new JSONObject().put("error", "붙여 넣을 폴더가 없습니다");
        int ok = 0, fail = 0;
        String err = null;
        List<File> changed = new ArrayList<>();
        for (int i = 0; i < paths.length(); i++) {
            File src = safe(paths.getString(i));
            if (!src.exists()) { fail++; continue; }
            if (to.getPath().equals(src.getPath()) || to.getPath().startsWith(src.getPath() + "/")) { fail++; err = "폴더를 자기 안으로 옮길 수 없습니다"; continue; }
            boolean sameDir = to.getPath().equals(src.getParent());
            if (move && sameDir) { ok++; continue; }
            File target = unique(new File(to, src.getName()));
            try {
                if (move && src.renameTo(target)) { ok++; changed.add(src); changed.add(target); continue; }
                copyTree(src, target);
                if (move) deleteTree(src);
                ok++;
                changed.add(target);
                if (move) changed.add(src);
            } catch (IOException e) {
                fail++;
                err = e.getMessage();
            }
        }
        scan(c, changed.toArray(new File[0]));
        JSONObject r = new JSONObject().put("ok", ok).put("fail", fail);
        if (err != null) r.put("reason", err);
        return r;
    }

    private static void copyTree(File src, File dst) throws IOException {
        if (src.isDirectory()) {
            if (!dst.mkdirs() && !dst.isDirectory()) throw new IOException("폴더를 만들지 못했습니다: " + dst.getName());
            File[] kids = src.listFiles();
            if (kids != null) for (File k : kids) copyTree(k, new File(dst, k.getName()));
        } else {
            try (InputStream in = new FileInputStream(src); OutputStream out = new FileOutputStream(dst)) {
                byte[] buf = new byte[256 * 1024];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            }
            //noinspection ResultOfMethodCallIgnored
            dst.setLastModified(src.lastModified());
        }
    }

    // ---------- 압축 (ZIP) ----------
    /** 고른 파일 · 폴더를 ZIP 하나로. 이름은 한글 그대로(UTF-8 표시를 붙여 윈도우에서도 안 깨짐) */
    static Object zip(Context c, JSONArray paths, String destDir, String name) throws Exception {
        if (paths.length() == 0) return new JSONObject().put("error", "압축할 항목을 골라 주세요");
        File dir = safe(destDir);
        if (!dir.isDirectory()) return new JSONObject().put("error", "저장할 폴더가 없습니다");
        List<File> src = new ArrayList<>();
        for (int i = 0; i < paths.length(); i++) {
            File f = safe(paths.getString(i));
            if (!f.exists()) continue;
            if (isDriveRoot(c, f)) return new JSONObject().put("error", "드라이브 전체는 압축할 수 없습니다");
            src.add(f);
        }
        if (src.isEmpty()) return new JSONObject().put("error", "압축할 항목이 없습니다");
        String base = name == null || name.trim().isEmpty() ? (src.size() == 1 ? stem(src.get(0)) : "압축") : name.trim();
        if (base.toLowerCase(java.util.Locale.ROOT).endsWith(".zip")) base = base.substring(0, base.length() - 4);
        File out = unique(new File(dir, checkName(base + ".zip")));
        int[] count = {0};
        long[] bytes = {0};
        try (java.util.zip.ZipOutputStream zo = new java.util.zip.ZipOutputStream(new java.io.BufferedOutputStream(new FileOutputStream(out), 256 * 1024), java.nio.charset.StandardCharsets.UTF_8)) {
            for (File f : src) addZip(zo, f, f.getName(), out, count, bytes);
        } catch (Exception e) {
            //noinspection ResultOfMethodCallIgnored
            out.delete();
            return new JSONObject().put("error", "압축하지 못했습니다: " + e.getMessage());
        }
        scan(c, out);
        return new JSONObject().put("ok", true).put("path", out.getPath()).put("name", out.getName()).put("count", count[0]).put("size", out.length()).put("raw", bytes[0]);
    }

    private static String stem(File f) {
        String n = f.getName();
        int d = f.isDirectory() ? -1 : n.lastIndexOf('.');
        return d > 0 ? n.substring(0, d) : n;
    }

    private static void addZip(java.util.zip.ZipOutputStream zo, File f, String entry, File out, int[] count, long[] bytes) throws IOException {
        if (f.equals(out) || isLink(f)) return;
        if (f.isDirectory()) {
            File[] kids = f.listFiles();
            java.util.zip.ZipEntry e = new java.util.zip.ZipEntry(entry + "/");
            e.setTime(f.lastModified());
            zo.putNextEntry(e);
            zo.closeEntry();
            if (kids != null) for (File k : kids) addZip(zo, k, entry + "/" + k.getName(), out, count, bytes);
            return;
        }
        java.util.zip.ZipEntry e = new java.util.zip.ZipEntry(entry);
        e.setTime(f.lastModified());
        zo.putNextEntry(e);
        try (InputStream in = new FileInputStream(f)) {
            byte[] buf = new byte[256 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) { zo.write(buf, 0, n); bytes[0] += n; }
        }
        zo.closeEntry();
        count[0]++;
    }

    /** 윈도우에서 만든 ZIP은 이름이 CP949(한글 윈도우)인 경우가 많아: UTF-8로 먼저 읽고, 안 되면 CP949로 */
    private static java.util.zip.ZipFile openZip(File f) throws IOException {
        // 안드로이드 14부터는 ../ 같은 이름이 하나라도 있으면 ZIP 전체를 못 열게 막음 → 그 항목만 건너뛰도록 직접 검사(unzip)하고 기기 검사는 끔
        if (Build.VERSION.SDK_INT >= 34) try { dalvik.system.ZipPathValidator.clearCallback(); } catch (Throwable ignored) { }
        String[] tries = {"UTF-8", "MS949", "x-windows-949", "windows-949", "EUC-KR"};
        IOException last = null;
        for (String cs : tries) {
            if (!java.nio.charset.Charset.isSupported(cs)) continue;
            java.util.zip.ZipFile z = null;
            try {
                z = new java.util.zip.ZipFile(f, java.nio.charset.Charset.forName(cs));
                java.util.Enumeration<? extends java.util.zip.ZipEntry> en = z.entries();
                while (en.hasMoreElements()) en.nextElement().getName(); // 이름이 깨지면 여기서 오류
                return z;
            } catch (Exception e) { // 이름이 이 글자 체계로 안 읽힘 → 다음 것으로
                if (z != null) try { z.close(); } catch (IOException ignored) { }
                last = new IOException(e.getMessage());
            }
        }
        throw last != null ? last : new IOException("ZIP 파일을 읽지 못했습니다");
    }

    /** ZIP 풀기: here=true면 같은 폴더에, 아니면 "압축 파일 이름" 폴더를 만들어 그 안에. 폴더 밖으로 나가는 이름(../)은 막음 */
    static Object unzip(Context c, String path, String destDir, boolean here) throws Exception {
        File zf = safe(path);
        if (!zf.isFile()) return new JSONObject().put("error", "압축 파일이 없습니다");
        File dir = safe(destDir == null || destDir.isEmpty() ? zf.getParent() : destDir);
        File to = here ? dir : unique(new File(dir, stem(zf)));
        if (!to.isDirectory() && !to.mkdirs()) return new JSONObject().put("error", "풀 폴더를 만들지 못했습니다. 이 위치에 쓸 수 있는지 확인해 주세요.");
        String root = to.getCanonicalPath() + "/";
        int count = 0, skipped = 0;
        List<File> made = new ArrayList<>();
        try (java.util.zip.ZipFile z = openZip(zf)) {
            java.util.Enumeration<? extends java.util.zip.ZipEntry> en = z.entries();
            while (en.hasMoreElements()) {
                java.util.zip.ZipEntry e = en.nextElement();
                String n = e.getName().replace('\\', '/');
                if (n.startsWith("__MACOSX/") || n.endsWith("/.DS_Store") || n.equals(".DS_Store")) continue;
                File t = new File(to, n).getCanonicalFile();
                if (!(t.getPath() + (e.isDirectory() ? "/" : "")).startsWith(root) && !t.getPath().equals(to.getCanonicalPath())) { skipped++; continue; }
                if (e.isDirectory()) { //noinspection ResultOfMethodCallIgnored
                    t.mkdirs(); continue; }
                File p = t.getParentFile();
                if (p != null && !p.isDirectory() && !p.mkdirs()) { skipped++; continue; }
                if (here && t.exists()) t = unique(t);
                try (InputStream in = z.getInputStream(e); OutputStream o = new java.io.BufferedOutputStream(new FileOutputStream(t), 256 * 1024)) {
                    byte[] buf = new byte[256 * 1024];
                    int r;
                    while ((r = in.read(buf)) > 0) o.write(buf, 0, r);
                }
                if (e.getTime() > 0) //noinspection ResultOfMethodCallIgnored
                    t.setLastModified(e.getTime());
                count++;
                if (made.size() < 200) made.add(t);
            }
        } catch (IOException e) {
            String m = String.valueOf(e.getMessage());
            if (m.toLowerCase(java.util.Locale.ROOT).contains("encrypt")) m = "암호가 걸린 ZIP은 아직 풀 수 없습니다";
            return new JSONObject().put("error", "압축을 풀지 못했습니다: " + m);
        }
        made.add(to);
        scan(c, made.toArray(new File[0]));
        JSONObject r = new JSONObject().put("ok", true).put("path", to.getPath()).put("count", count);
        if (skipped > 0) r.put("skipped", skipped);
        return r;
    }

    /** 폴더 크기·개수 (속성) */
    static JSONObject props(String path) throws Exception {
        File f = safe(path);
        long[] acc = new long[3]; // 크기, 파일 수, 폴더 수
        long until = System.currentTimeMillis() + 6000;
        boolean cut = measure(f, acc, until);
        return new JSONObject().put("path", f.getPath()).put("name", f.getName()).put("dir", f.isDirectory()).put("size", acc[0])
                .put("files", acc[1]).put("folders", Math.max(0, acc[2] - (f.isDirectory() ? 1 : 0))).put("m", f.lastModified())
                .put("mime", f.isFile() ? mime(f) : "").put("cut", cut).put("canWrite", f.canWrite());
    }

    private static boolean measure(File f, long[] acc, long until) {
        if (System.currentTimeMillis() > until) return true;
        if (f.isDirectory()) {
            acc[2]++;
            if (isLink(f)) return false;
            File[] kids = f.listFiles();
            boolean cut = false;
            if (kids != null) for (File k : kids) cut |= measure(k, acc, until);
            return cut;
        }
        acc[0] += f.length();
        acc[1]++;
        return false;
    }

    /** 사진첩·음악 앱이 바뀐 파일을 바로 알도록 */
    private static void scan(Context c, File... files) {
        List<String> p = new ArrayList<>();
        for (File f : files) if (f != null) p.add(f.getPath());
        if (p.isEmpty()) return;
        try { MediaScannerConnection.scanFile(c, p.toArray(new String[0]), null, null); } catch (Exception ignored) { }
    }

    // ---------- 미리 보기 그림 (/thumb/<경로>) ----------
    private static final Map<String, byte[]> thumbCache = java.util.Collections.synchronizedMap(new LinkedHashMap<String, byte[]>(64, .75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, byte[]> e) {
            return size() > 160;
        }
    });

    static WebResourceResponse thumb(@NonNull String rawPath) {
        try {
            String path = "/" + rawPath; // WebViewAssetLoader가 이미 %xx를 풀어서 넘겨줌
            File f = safe(path);
            if (!f.isFile()) return null;
            String key = f.getPath() + ":" + f.lastModified();
            byte[] jpg = thumbCache.get(key);
            if (jpg == null) {
                String m = mime(f);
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
                thumbCache.put(key, jpg);
            }
            Map<String, String> h = new HashMap<>();
            h.put("Cache-Control", "max-age=600");
            return new WebResourceResponse("image/jpeg", null, 200, "OK", h, new ByteArrayInputStream(jpg));
        } catch (Throwable e) {
            return null;
        }
    }

    // ---------- 자동 점검 전용 ----------
    static JSONObject testSeed() throws Exception {
        File d = new File(primary(), Environment.DIRECTORY_DOWNLOADS);
        //noinspection ResultOfMethodCallIgnored
        d.mkdirs();
        File f = new File(d, "덜누름점검-받은파일.txt");
        try (OutputStream o = new FileOutputStream(f)) { o.write("덜누름 내 컴퓨터 점검".getBytes(java.nio.charset.StandardCharsets.UTF_8)); }
        File sub = new File(d, "덜누름점검폴더/안쪽");
        //noinspection ResultOfMethodCallIgnored
        sub.mkdirs();
        try (OutputStream o = new FileOutputStream(new File(sub, "깊은파일.txt"))) { o.write(new byte[]{1, 2, 3}); }
        // 한글 윈도우에서 만든 것 같은 ZIP(이름이 CP949, UTF-8 표시 없음)과 폴더 밖으로 나가려는 ZIP
        File cp = new File(d, "덜누름점검-윈도우.zip"), evil = new File(d, "덜누름점검-위험.zip");
        String cs = java.nio.charset.Charset.isSupported("MS949") ? "MS949" : "EUC-KR";
        try (java.util.zip.ZipOutputStream z = new java.util.zip.ZipOutputStream(new FileOutputStream(cp), java.nio.charset.Charset.forName(cs))) {
            z.putNextEntry(new java.util.zip.ZipEntry("한글폴더/문서.txt")); z.write("윈도우".getBytes(java.nio.charset.StandardCharsets.UTF_8)); z.closeEntry();
        }
        try (java.util.zip.ZipOutputStream z = new java.util.zip.ZipOutputStream(new FileOutputStream(evil))) {
            z.putNextEntry(new java.util.zip.ZipEntry("../../밖으로.txt")); z.write(1); z.closeEntry();
            z.putNextEntry(new java.util.zip.ZipEntry("괜찮음.txt")); z.write(2); z.closeEntry();
        }
        return new JSONObject().put("file", f.getPath()).put("ok", f.exists()).put("cp949", cp.getPath()).put("evil", evil.getPath()).put("list", Arrays.toString(d.list()));
    }
}

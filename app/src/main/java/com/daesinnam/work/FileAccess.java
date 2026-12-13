package com.daesinnam.work;

import android.Manifest;
import android.app.Activity;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.DocumentsContract;
import android.provider.MediaStore;
import android.provider.Settings;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * 1.0.18: "파일 접근 권한이 없어 다운로드·NAS 파일을 편집하지 못함" 해결.
 *
 * 다른 앱(내 파일·다운로드·NAS 앱)이 파일을 "읽기 전용"으로만 넘겨주면 원래 위치에 저장할 수 없습니다.
 * 이때 순서대로 시도합니다.
 *   1) 넘겨받은 주소(content://)에 그대로 쓰기 — 원래 방식
 *   2) "모든 파일 접근"을 허용받았다면, 그 주소가 가리키는 실제 파일 경로를 찾아 직접 쓰기
 *   3) 둘 다 안 되면 화면에서 "다른 곳에 저장"을 고르게 함 (OfficeActivity)
 */
final class FileAccess {
    private FileAccess() {
    }

    /** 다운로드·내장 메모리·SD카드의 파일을 직접 고칠 수 있는지 */
    static boolean hasAllFiles(Context c) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) return Environment.isExternalStorageManager();
        return c.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
    }

    /** "모든 파일 접근" 설정 화면을 열거나(안드로이드 11+), 저장소 권한을 물음(8~10) */
    static void request(Activity a, int requestCode) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                a.startActivity(new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                        Uri.parse("package:" + a.getPackageName())));
            } catch (Exception e) {
                a.startActivity(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));
            }
        } else {
            a.requestPermissions(new String[]{
                    Manifest.permission.READ_EXTERNAL_STORAGE,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE}, requestCode);
        }
    }

    /** 원래 주소에 쓰기를 시도하고, 안 되면 실제 경로로 직접 씁니다. 둘 다 안 되면 IOException */
    static void writeAll(Context c, Uri uri, InputStream in) throws IOException {
        byte[] data = readAll(in);
        IOException first = null;
        try {
            writeUri(c, uri, data);
            return;
        } catch (SecurityException e) {
            first = new IOException("이 파일에는 쓸 권한이 없습니다");
        } catch (Exception e) {
            first = new IOException(e.getMessage() == null ? "파일을 쓸 수 없습니다" : e.getMessage());
        }
        File f = realFile(c, uri);
        if (f != null && hasAllFiles(c)) {
            try (OutputStream out = new FileOutputStream(f, false)) {
                out.write(data);
                return;
            } catch (Exception e) {
                throw new IOException("원래 위치에 쓸 수 없습니다 (" + e.getMessage() + ")");
            }
        }
        throw new NoWriteAccess(first.getMessage(), f != null && !hasAllFiles(c));
    }

    /** 쓰기 권한이 없음을 알리는 오류. canFixWithPermission이면 "모든 파일 접근"을 허용하면 해결됨 */
    static final class NoWriteAccess extends IOException {
        final boolean canFixWithPermission;

        NoWriteAccess(String msg, boolean canFixWithPermission) {
            super(msg);
            this.canFixWithPermission = canFixWithPermission;
        }
    }

    private static void writeUri(Context c, Uri uri, byte[] data) throws IOException {
        if ("file".equals(uri.getScheme()) && uri.getPath() != null) {
            try (OutputStream out = new FileOutputStream(uri.getPath(), false)) {
                out.write(data);
            }
            return;
        }
        ContentResolver cr = c.getContentResolver();
        OutputStream out;
        try {
            out = cr.openOutputStream(uri, "wt");
        } catch (IllegalArgumentException | UnsupportedOperationException e) {
            out = cr.openOutputStream(uri, "w"); // 일부 저장소는 "wt"를 모름
        }
        if (out == null) throw new IOException("파일을 쓸 수 없습니다");
        try (OutputStream o = out) {
            o.write(data);
            o.flush();
        }
    }

    private static byte[] readAll(InputStream in) throws IOException {
        java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[1 << 16];
        int n;
        while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
        return b.toByteArray();
    }

    /**
     * content:// 주소 → 실제 파일. 기기 저장소(다운로드·내장 메모리·SD카드)에 있는 파일만 찾을 수 있고,
     * NAS·클라우드 앱이 넘겨준 주소는 null (그런 앱은 그 앱이 쓰기 권한을 줘야 함).
     */
    static File realFile(Context c, Uri uri) {
        try {
            if ("file".equals(uri.getScheme())) return existing(uri.getPath());
            if (!"content".equals(uri.getScheme())) return null;
            String auth = uri.getAuthority() == null ? "" : uri.getAuthority();

            if (DocumentsContract.isDocumentUri(c, uri)) {
                String docId = DocumentsContract.getDocumentId(uri);
                if ("com.android.externalstorage.documents".equals(auth)) {
                    int colon = docId.indexOf(':');
                    if (colon < 0) return null;
                    String vol = docId.substring(0, colon), rel = docId.substring(colon + 1);
                    String base = "primary".equalsIgnoreCase(vol)
                            ? Environment.getExternalStorageDirectory().getPath()
                            : "/storage/" + vol;
                    return existing(base + "/" + rel);
                }
                if ("com.android.providers.downloads.documents".equals(auth)) {
                    if (docId.startsWith("raw:")) return existing(docId.substring(4));
                    File f = dataColumn(c, uri);
                    if (f != null) return f;
                    String num = docId.startsWith("msf:") ? docId.substring(4) : docId;
                    if (num.matches("\\d+")) {
                        f = dataColumn(c, MediaStore.Files.getContentUri("external").buildUpon()
                                .appendPath(num).build());
                        if (f != null) return f;
                    }
                    return null;
                }
                if ("com.android.providers.media.documents".equals(auth)) {
                    int colon = docId.indexOf(':');
                    if (colon < 0) return null;
                    String id = docId.substring(colon + 1);
                    return dataColumn(c, MediaStore.Files.getContentUri("external").buildUpon()
                            .appendPath(id).build());
                }
            }
            // 내 파일(삼성)·MediaStore·여러 파일 관리자: _data 열에 실제 경로를 줌
            File f = dataColumn(c, uri);
            if (f != null) return f;
            // FileProvider 주소 중 경로가 그대로 붙은 경우 (/root/storage/emulated/0/...)
            String p = uri.getPath();
            if (p != null) {
                int i = p.indexOf("/storage/");
                if (i >= 0) return existing(p.substring(i));
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    @SuppressWarnings("deprecation")
    private static File dataColumn(Context c, Uri uri) {
        try (Cursor cur = c.getContentResolver().query(uri,
                new String[]{MediaStore.MediaColumns.DATA}, null, null, null)) {
            if (cur != null && cur.moveToFirst()) {
                int col = cur.getColumnIndex(MediaStore.MediaColumns.DATA);
                if (col >= 0) return existing(cur.getString(col));
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private static File existing(String path) {
        if (path == null || path.isEmpty()) return null;
        File f = new File(path);
        return f.isFile() ? f : null;
    }
}
